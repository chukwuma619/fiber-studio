package com.ebube.fiberstudio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import org.json.JSONException
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class FiberNodeService : Service() {
    fun interface ActionListener {
        fun onActionResult(action: String, result: FiberRuntime.NativeResult)
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val cancelExecutor = Executors.newSingleThreadExecutor()
    private val autoStartOnReady = AtomicBoolean(false)

    private val prepareListener = FiberNative.CkbPrepareListener { status, resultJson ->
        val parsedStatus = try {
            JSONObject(resultJson).optString("status", "")
        } catch (_: JSONException) {
            ""
        }

        val isReady = parsedStatus == "ready" || (parsedStatus.isEmpty() && status == 0)
        val isFailed = parsedStatus == "failed" || (parsedStatus.isEmpty() && status != 0)

        if (isReady && autoStartOnReady.compareAndSet(true, false)) {
            executor.execute {
                val snap = FiberRuntime.currentState()
                if (snap.running || snap.cancelling || !snap.ckbReady) {
                    return@execute
                }
                updateNotification(getString(R.string.fiber_service_text))
                val result = FiberRuntime.start(this)
                notifyActionResult("start", result)
                if (result.success) {
                    connectDefaultStudioLsp()
                } else if (!FiberRuntime.currentState().running) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        } else if (isFailed) {
            autoStartOnReady.set(false)
            executor.execute {
                val snap = FiberRuntime.currentState()
                if (!snap.running && !snap.preparing) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Ensure FiberRuntime registers its CkbPrepareListener before ours so state is updated first.
        FiberRuntime.currentState()
        FiberNative.addCkbPrepareListener(prepareListener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        if (action == ACTION_CANCEL_PREPARE) {
            autoStartOnReady.set(false)
            cancelExecutor.execute {
                val result = FiberRuntime.cancelPrepareCkb()
                notifyActionResult("cancelPrepareCkb", result)
                if (!FiberRuntime.currentState().running) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
            return START_NOT_STICKY
        }
        if (action == ACTION_STOP) {
            autoStartOnReady.set(false)
            executor.execute {
                val result = FiberRuntime.stop()
                notifyActionResult("stop", result)
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return START_NOT_STICKY
        }

        val initialText = when (action) {
            ACTION_PREPARE -> "Preparing CKB light client"
            ACTION_PREPARE_AND_START -> {
                if (FiberRuntime.currentState().ckbReady) {
                    getString(R.string.fiber_service_text)
                } else {
                    "Syncing CKB light client…"
                }
            }
            else -> getString(R.string.fiber_service_text)
        }
        val notification = buildNotification(initialText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        executor.execute {
            when (action) {
                ACTION_PREPARE -> {
                    autoStartOnReady.set(false)
                    val result = FiberRuntime.prepareCkb(this)
                    notifyActionResult("prepareCkb", result)
                }
                ACTION_PREPARE_AND_START -> {
                    val snap = FiberRuntime.currentState()
                    if (snap.running) {
                        notifyActionResult("start", FiberRuntime.NativeResult.ok("Fiber already running"))
                    } else if (snap.ckbReady) {
                        autoStartOnReady.set(false)
                        updateNotification(getString(R.string.fiber_service_text))
                        val result = FiberRuntime.start(this)
                        notifyActionResult("start", result)
                        if (result.success) {
                            connectDefaultStudioLsp()
                        } else if (!FiberRuntime.currentState().running) {
                            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                            stopSelf()
                        }
                    } else {
                        autoStartOnReady.set(true)
                        val result = FiberRuntime.prepareCkb(this)
                        notifyActionResult("prepareCkb", result)
                        if (!result.success) {
                            autoStartOnReady.set(false)
                            if (!FiberRuntime.currentState().running) {
                                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                                stopSelf()
                            }
                        }
                    }
                }
                ACTION_START -> {
                    autoStartOnReady.set(false)
                    val result = FiberRuntime.start(this)
                    notifyActionResult("start", result)
                    if (result.success) {
                        connectDefaultStudioLsp()
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        autoStartOnReady.set(false)
        FiberNative.removeCkbPrepareListener(prepareListener)
        executor.shutdownNow()
        cancelExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun connectDefaultStudioLsp() {
        val result = FiberRuntime.connectPeer(
            RuntimeConfigStore.STUDIO_LSP_TESTNET_MULTIADDR,
            save = true,
        )
        notifyActionResult("connectStudioLsp", result)
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(text: String): Notification {
        ensureNotificationChannel()
        val launchIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.fiber_service_title))
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) {
            return
        }
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.fiber_service_channel),
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val ACTION_PREPARE = "com.ebube.fiberstudio.action.PREPARE_CKB"
        private const val ACTION_PREPARE_AND_START = "com.ebube.fiberstudio.action.PREPARE_AND_START"
        private const val ACTION_CANCEL_PREPARE = "com.ebube.fiberstudio.action.CANCEL_PREPARE_CKB"
        private const val ACTION_START = "com.ebube.fiberstudio.action.START_FIBER_SERVICE"
        private const val ACTION_STOP = "com.ebube.fiberstudio.action.STOP_FIBER_SERVICE"
        private const val CHANNEL_ID = "fiber_node"
        private const val NOTIFICATION_ID = 1

        private val actionListeners = CopyOnWriteArrayList<ActionListener>()

        fun addActionListener(listener: ActionListener) {
            actionListeners.add(listener)
        }

        fun removeActionListener(listener: ActionListener) {
            actionListeners.remove(listener)
        }

        private fun notifyActionResult(action: String, result: FiberRuntime.NativeResult) {
            for (listener in actionListeners) {
                listener.onActionResult(action, result)
            }
        }

        fun startWithSync(context: Context) {
            dispatchForegroundAction(context, ACTION_PREPARE_AND_START)
        }

        fun prepareCkb(context: Context) {
            dispatchForegroundAction(context, ACTION_PREPARE)
        }

        fun cancelPrepareCkb(context: Context) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, FiberNodeService::class.java).setAction(ACTION_CANCEL_PREPARE)
            appContext.startService(intent)
        }

        fun startNode(context: Context) {
            dispatchForegroundAction(context, ACTION_START)
        }

        fun stopNode(context: Context) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, FiberNodeService::class.java).setAction(ACTION_STOP)
            appContext.startService(intent)
        }

        private fun dispatchForegroundAction(context: Context, action: String) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, FiberNodeService::class.java).setAction(action)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appContext.startForegroundService(intent)
            } else {
                appContext.startService(intent)
            }
        }
    }
}
