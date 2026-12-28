#include <android/log.h>
#include <jni.h>

#include <cstdlib>
#include <mutex>
#include <string>
#include <vector>

#include "fiber_ffi.h"

#define LOG_TAG "FiberBridge"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
std::mutex fiber_mutex;
FiberHandle *fiber_handle = nullptr;
JavaVM *java_vm = nullptr;
jclass fiber_native_class = nullptr;

std::string last_error_message() {
    size_t required = fiber_last_error_message(nullptr, 0);
    if (required == 0) {
        return "";
    }

    std::vector<char> buffer(required + 1);
    size_t written = fiber_last_error_message(buffer.data(), buffer.size());
    if (written == 0) {
        return "";
    }
    return std::string(buffer.data());
}

std::string result_message(const char *action, FiberFfiStatus status) {
    if (status == FIBER_FFI_STATUS_OK) {
        return std::string("Fiber ") + action;
    }

    std::string message = std::string("Fiber ") + action + " failed (" + std::to_string(status) + ")";
    std::string error = last_error_message();
    if (!error.empty()) {
        message += ": ";
        message += error;
    }
    LOGE("%s", message.c_str());
    return message;
}

jstring to_java_string(JNIEnv *env, const std::string &value) {
    return env->NewStringUTF(value.c_str());
}

std::string prefixed_result(FiberFfiStatus status, const std::string &value, const char *action) {
    if (status == FIBER_FFI_STATUS_OK) {
        return "OK\n" + value;
    }
    return "ERROR\n" + result_message(action, status);
}

class JniUtfString {
public:
    JniUtfString(JNIEnv *env, jstring value)
            : env_(env), value_(value), chars_(nullptr) {
        if (env_ != nullptr && value_ != nullptr) {
            chars_ = env_->GetStringUTFChars(value_, nullptr);
        }
    }

    ~JniUtfString() {
        if (env_ != nullptr && value_ != nullptr && chars_ != nullptr) {
            env_->ReleaseStringUTFChars(value_, chars_);
        }
    }

    JniUtfString(const JniUtfString &) = delete;
    JniUtfString &operator=(const JniUtfString &) = delete;

    const char *c_str() const {
        return chars_;
    }

    bool valid_or_null() const {
        return value_ == nullptr || chars_ != nullptr;
    }

    bool is_present() const {
        return value_ != nullptr && chars_ != nullptr;
    }

private:
    JNIEnv *env_;
    jstring value_;
    const char *chars_;
};

const char *optional_non_empty(const JniUtfString &value) {
    return (value.is_present() && value.c_str()[0] != '\0') ? value.c_str() : nullptr;
}

bool clear_pending_exception(JNIEnv *env) {
    if (env != nullptr && env->ExceptionCheck()) {
        env->ExceptionDescribe();
        env->ExceptionClear();
        return true;
    }
    return false;
}

bool parse_fiber_u128_hex(const char *text, FiberU128 *out) {
    if (text == nullptr || out == nullptr) {
        return false;
    }

    const char *cursor = text;
    if (cursor[0] == '0' && (cursor[1] == 'x' || cursor[1] == 'X')) {
        cursor += 2;
    }
    if (*cursor == '\0') {
        return false;
    }

    uint64_t high = 0;
    uint64_t low = 0;
    for (; *cursor != '\0'; ++cursor) {
        unsigned int digit;
        if (*cursor >= '0' && *cursor <= '9') {
            digit = static_cast<unsigned int>(*cursor - '0');
        } else if (*cursor >= 'a' && *cursor <= 'f') {
            digit = static_cast<unsigned int>(*cursor - 'a' + 10);
        } else if (*cursor >= 'A' && *cursor <= 'F') {
            digit = static_cast<unsigned int>(*cursor - 'A' + 10);
        } else {
            return false;
        }

        if ((high >> 60U) != 0) {
            return false;
        }
        high = (high << 4U) | (low >> 60U);
        low = (low << 4U) | digit;
    }

    out->low = low;
    out->high = high;
    return true;
}

void emit_native_event(const char *event_json, void *) {
    if (java_vm == nullptr || fiber_native_class == nullptr || event_json == nullptr) {
        return;
    }

    JNIEnv *env = nullptr;
    bool attached = false;
    jint env_result = java_vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6);
    if (env_result == JNI_EDETACHED) {
        if (java_vm->AttachCurrentThread(&env, nullptr) != JNI_OK) {
            return;
        }
        attached = true;
    } else if (env_result != JNI_OK) {
        return;
    }

    jmethodID method = env->GetStaticMethodID(
            fiber_native_class,
            "onNativeEvent",
            "(Ljava/lang/String;)V"
    );
    if (!clear_pending_exception(env) && method != nullptr) {
        jstring event = env->NewStringUTF(event_json);
        if (!clear_pending_exception(env) && event != nullptr) {
            env->CallStaticVoidMethod(fiber_native_class, method, event);
            clear_pending_exception(env);
        }
        if (event != nullptr) {
            env->DeleteLocalRef(event);
        }
    }

    if (attached) {
        java_vm->DetachCurrentThread();
    }
}

void emit_ckb_prepare_callback(FiberFfiStatus status, const char *result_json, void *) {
    if (java_vm == nullptr || fiber_native_class == nullptr || result_json == nullptr) {
        return;
    }

    JNIEnv *env = nullptr;
    bool attached = false;
    jint env_result = java_vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6);
    if (env_result == JNI_EDETACHED) {
        if (java_vm->AttachCurrentThread(&env, nullptr) != JNI_OK) {
            return;
        }
        attached = true;
    } else if (env_result != JNI_OK) {
        return;
    }

    jmethodID method = env->GetStaticMethodID(
            fiber_native_class,
            "onCkbPrepareUpdate",
            "(ILjava/lang/String;)V"
    );
    if (!clear_pending_exception(env) && method != nullptr) {
        jstring result = env->NewStringUTF(result_json);
        if (!clear_pending_exception(env) && result != nullptr) {
            env->CallStaticVoidMethod(fiber_native_class, method, static_cast<jint>(status), result);
            clear_pending_exception(env);
        }
        if (result != nullptr) {
            env->DeleteLocalRef(result);
        }
    }

    if (attached) {
        java_vm->DetachCurrentThread();
    }
}
}  // namespace

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *) {
    java_vm = vm;
    // TODO: Release builds must use a password stored in the Android Keystore instead of a hardcoded string.
    setenv("FIBER_SECRET_KEY_PASSWORD", "fiber-studio-debug-secret-key-password", 0);

    JNIEnv *env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) {
        return JNI_ERR;
    }

    jclass local_class = env->FindClass("com/ebube/fiberstudio/FiberNative");
    if (clear_pending_exception(env) || local_class == nullptr) {
        return JNI_ERR;
    }
    fiber_native_class = reinterpret_cast<jclass>(env->NewGlobalRef(local_class));
    env->DeleteLocalRef(local_class);
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeVersion(JNIEnv *env, jclass) {
    const char *version = fiber_version();
    return env->NewStringUTF(version != nullptr ? version : "unknown");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeFundingAddress(
        JNIEnv *env,
        jclass,
        jstring config_path,
        jstring database_prefix) {
    JniUtfString config_path_chars(env, config_path);
    JniUtfString database_prefix_chars(env, database_prefix);
    if (!config_path_chars.is_present() || !database_prefix_chars.valid_or_null()) {
        return to_java_string(env, "ERROR\nFiber fundingAddress failed: invalid string argument");
    }

    FiberStartOptions options = {};
    options.config_path = config_path_chars.c_str();
    options.database_prefix = database_prefix_chars.c_str();

    char *address = nullptr;
    FiberFfiStatus result = fiber_ckb_funding_address(&options, &address);
    std::string value;
    if (result == FIBER_FFI_STATUS_OK && address != nullptr) {
        value = address;
        fiber_string_free(address);
    }
    return to_java_string(env, prefixed_result(result, value, "fundingAddress"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativePrepareCkb(
        JNIEnv *env,
        jclass,
        jstring config_path,
        jstring database_prefix,
        jstring log_level) {
    JniUtfString config_path_chars(env, config_path);
    JniUtfString database_prefix_chars(env, database_prefix);
    JniUtfString log_level_chars(env, log_level);
    if (!config_path_chars.is_present() || !database_prefix_chars.valid_or_null() ||
        !log_level_chars.valid_or_null()) {
        return to_java_string(env, "ERROR\nFiber prepareCkb failed: invalid string argument");
    }

    FiberStartOptions options = {};
    options.config_path = config_path_chars.c_str();
    options.database_prefix = database_prefix_chars.c_str();
    options.log_level = log_level_chars.c_str();

    FiberFfiStatus result = fiber_prepare_ckb(
            &options,
            emit_ckb_prepare_callback,
            nullptr
    );
    return to_java_string(env, prefixed_result(result, "CKB preparation accepted", "prepareCkb"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeCancelPrepareCkb(JNIEnv *env, jclass) {
    FiberFfiStatus result = fiber_cancel_prepare_ckb();
    return to_java_string(env, prefixed_result(result, "CKB preparation cancelled", "cancelPrepareCkb"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeStart(
        JNIEnv *env,
        jclass,
        jstring config_path,
        jstring database_prefix,
        jstring log_level) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle != nullptr) {
        return to_java_string(env, "OK\nFiber already running");
    }

    JniUtfString config_path_chars(env, config_path);
    JniUtfString database_prefix_chars(env, database_prefix);
    JniUtfString log_level_chars(env, log_level);
    if (!config_path_chars.is_present() || !database_prefix_chars.valid_or_null() ||
        !log_level_chars.valid_or_null()) {
        return to_java_string(env, "ERROR\nFiber start failed: invalid string argument");
    }

    FiberStartOptions options = {};
    options.config_path = config_path_chars.c_str();
    options.database_prefix = database_prefix_chars.c_str();
    options.log_level = log_level_chars.c_str();
    options.event_callback = emit_native_event;
    options.event_callback_user_data = nullptr;

    FiberHandle *started_handle = nullptr;
    FiberFfiStatus result = fiber_start(&options, &started_handle);
    if (result == FIBER_FFI_STATUS_OK) {
        fiber_handle = started_handle;
    }

    return to_java_string(env, prefixed_result(result, "Fiber started", "start"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeStop(JNIEnv *env, jclass) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle == nullptr) {
        return to_java_string(env, "OK\nFiber already stopped");
    }

    FiberHandle *handle_to_stop = fiber_handle;
    fiber_handle = nullptr;

    FiberFfiStatus result = fiber_stop(handle_to_stop);
    return to_java_string(env, prefixed_result(result, "Fiber stopped", "stop"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeNodeInfo(JNIEnv *env, jclass) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle == nullptr) {
        return to_java_string(env, "ERROR\nFiber nodeInfo failed: node is not running");
    }

    char *json = nullptr;
    FiberFfiStatus result = fiber_node_info(fiber_handle, &json);
    std::string value;
    if (result == FIBER_FFI_STATUS_OK && json != nullptr) {
        value = json;
        fiber_string_free(json);
    }
    return to_java_string(env, prefixed_result(result, value, "nodeInfo"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeCkbReadiness(JNIEnv *env, jclass) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle == nullptr) {
        return to_java_string(env, "ERROR\nFiber ckbReadiness failed: node is not running");
    }

    char *json = nullptr;
    FiberFfiStatus result = fiber_ckb_readiness(fiber_handle, &json);
    std::string value;
    if (result == FIBER_FFI_STATUS_OK && json != nullptr) {
        value = json;
        fiber_string_free(json);
    }
    return to_java_string(env, prefixed_result(result, value, "ckbReadiness"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeCkbBalance(JNIEnv *env, jclass) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle == nullptr) {
        return to_java_string(env, "ERROR\nFiber ckbBalance failed: node is not running");
    }

    char *json = nullptr;
    FiberFfiStatus result = fiber_ckb_balance(fiber_handle, &json);
    std::string value;
    if (result == FIBER_FFI_STATUS_OK && json != nullptr) {
        value = json;
        fiber_string_free(json);
    }
    return to_java_string(env, prefixed_result(result, value, "ckbBalance"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeListChannels(
        JNIEnv *env,
        jclass,
        jboolean include_closed) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle == nullptr) {
        return to_java_string(env, "ERROR\nFiber listChannels failed: node is not running");
    }

    FiberListChannelsOptions options = FIBER_LIST_CHANNELS_OPTIONS_INIT;
    options.has_include_closed = 1;
    options.include_closed = include_closed ? 1 : 0;
    char *json = nullptr;
    FiberFfiStatus result = fiber_list_channels(fiber_handle, &options, &json);
    std::string value;
    if (result == FIBER_FFI_STATUS_OK && json != nullptr) {
        value = json;
        fiber_string_free(json);
    }
    return to_java_string(env, prefixed_result(result, value, "listChannels"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeOpenChannel(
        JNIEnv *env,
        jclass,
        jstring pubkey,
        jstring funding_amount_hex,
        jboolean is_public,
        jboolean one_way) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle == nullptr) {
        return to_java_string(env, "ERROR\nFiber openChannel failed: node is not running");
    }

    JniUtfString pubkey_chars(env, pubkey);
    JniUtfString amount_chars(env, funding_amount_hex);
    if (!pubkey_chars.is_present() || pubkey_chars.c_str()[0] == '\0' ||
        !amount_chars.is_present() || amount_chars.c_str()[0] == '\0') {
        return to_java_string(env, "ERROR\nFiber openChannel failed: invalid string argument");
    }

    FiberOpenChannelOptions options = FIBER_OPEN_CHANNEL_OPTIONS_INIT;
    options.pubkey = pubkey_chars.c_str();
    if (!parse_fiber_u128_hex(amount_chars.c_str(), &options.funding_amount)) {
        return to_java_string(env, "ERROR\nFiber openChannel failed: invalid funding_amount");
    }
    options.has_public = 1;
    options.public_ = is_public ? 1 : 0;
    options.has_one_way = 1;
    options.one_way = one_way ? 1 : 0;

    char *temp_channel_id = nullptr;
    FiberFfiStatus result = fiber_open_channel(fiber_handle, &options, &temp_channel_id);
    std::string value;
    if (result == FIBER_FFI_STATUS_OK && temp_channel_id != nullptr) {
        value = temp_channel_id;
        fiber_string_free(temp_channel_id);
    }
    return to_java_string(env, prefixed_result(result, value, "openChannel"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeNewInvoice(
        JNIEnv *env,
        jclass,
        jstring amount_hex,
        jstring description,
        jint allow_trampoline_mode) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle == nullptr) {
        return to_java_string(env, "ERROR\nFiber newInvoice failed: node is not running");
    }

    JniUtfString amount_chars(env, amount_hex);
    JniUtfString description_chars(env, description);
    if (!amount_chars.is_present() || !description_chars.valid_or_null()) {
        return to_java_string(env, "ERROR\nFiber newInvoice failed: invalid string argument");
    }

    FiberNewInvoiceOptions options = FIBER_NEW_INVOICE_OPTIONS_INIT;
    if (!parse_fiber_u128_hex(amount_chars.c_str(), &options.amount)) {
        return to_java_string(env, "ERROR\nFiber newInvoice failed: invalid amount");
    }
    options.description = description_chars.c_str();
    options.currency = FIBER_INVOICE_CURRENCY_DEFAULT;
    if (allow_trampoline_mode >= 0) {
        options.has_allow_trampoline_routing = 1;
        options.allow_trampoline_routing = allow_trampoline_mode != 0 ? 1 : 0;
    }

    char *invoice_address = nullptr;
    FiberFfiStatus result = fiber_new_invoice(fiber_handle, &options, &invoice_address);
    std::string value;
    if (result == FIBER_FFI_STATUS_OK && invoice_address != nullptr) {
        value = invoice_address;
        fiber_string_free(invoice_address);
    }
    return to_java_string(env, prefixed_result(result, value, "newInvoice"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeConnectPeer(
        JNIEnv *env,
        jclass,
        jstring address,
        jboolean save) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle == nullptr) {
        return to_java_string(env, "ERROR\nFiber connectPeer failed: node is not running");
    }

    JniUtfString address_chars(env, address);
    if (!address_chars.is_present() || address_chars.c_str()[0] == '\0') {
        return to_java_string(env, "ERROR\nFiber connectPeer failed: invalid address argument");
    }

    FiberConnectPeerOptions options = {};
    options.address = address_chars.c_str();
    options.save = save ? 1 : 0;

    FiberFfiStatus result = fiber_connect_peer(fiber_handle, &options);
    return to_java_string(env, prefixed_result(result, "Peer connected", "connectPeer"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeListPeers(JNIEnv *env, jclass) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle == nullptr) {
        return to_java_string(env, "ERROR\nFiber listPeers failed: node is not running");
    }

    char *json = nullptr;
    FiberFfiStatus result = fiber_list_peers(fiber_handle, &json);
    std::string value;
    if (result == FIBER_FFI_STATUS_OK && json != nullptr) {
        value = json;
        fiber_string_free(json);
    }
    return to_java_string(env, prefixed_result(result, value, "listPeers"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeSendPayment(
        JNIEnv *env,
        jclass,
        jstring invoice,
        jstring target_pubkey,
        jstring amount_hex,
        jstring max_fee_amount_hex,
        jstring trampoline_hops_json,
        jboolean dry_run) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle == nullptr) {
        return to_java_string(env, "ERROR\nFiber sendPayment failed: node is not running");
    }

    JniUtfString invoice_chars(env, invoice);
    JniUtfString target_pubkey_chars(env, target_pubkey);
    JniUtfString amount_chars(env, amount_hex);
    JniUtfString max_fee_chars(env, max_fee_amount_hex);
    JniUtfString trampoline_hops_chars(env, trampoline_hops_json);
    if (!invoice_chars.valid_or_null() || !target_pubkey_chars.valid_or_null() ||
        !amount_chars.valid_or_null() || !max_fee_chars.valid_or_null() ||
        !trampoline_hops_chars.valid_or_null()) {
        return to_java_string(env, "ERROR\nFiber sendPayment failed: invalid string argument");
    }

    FiberSendPaymentOptions options = FIBER_SEND_PAYMENT_OPTIONS_INIT;
    options.invoice = optional_non_empty(invoice_chars);
    options.target_pubkey = optional_non_empty(target_pubkey_chars);
    options.trampoline_hops_json = optional_non_empty(trampoline_hops_chars);

    if (const char *amt = optional_non_empty(amount_chars)) {
        if (!parse_fiber_u128_hex(amt, &options.amount)) {
            return to_java_string(env, "ERROR\nFiber sendPayment failed: invalid amount");
        }
        options.has_amount = 1;
    }

    if (const char *fee = optional_non_empty(max_fee_chars)) {
        if (!parse_fiber_u128_hex(fee, &options.max_fee_amount)) {
            return to_java_string(env, "ERROR\nFiber sendPayment failed: invalid max_fee_amount");
        }
        options.has_max_fee_amount = 1;
    }

    if (dry_run) {
        options.has_dry_run = 1;
        options.dry_run = 1;
    }

    char *json = nullptr;
    FiberFfiStatus result = fiber_send_payment(fiber_handle, &options, &json);
    std::string value;
    if (result == FIBER_FFI_STATUS_OK && json != nullptr) {
        value = json;
        fiber_string_free(json);
    }
    return to_java_string(env, prefixed_result(result, value, "sendPayment"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeBuildRouter(
        JNIEnv *env,
        jclass,
        jstring hops_info_json,
        jstring amount_hex) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle == nullptr) {
        return to_java_string(env, "ERROR\nFiber buildRouter failed: node is not running");
    }

    JniUtfString hops_chars(env, hops_info_json);
    JniUtfString amount_chars(env, amount_hex);
    if (!hops_chars.is_present() || hops_chars.c_str()[0] == '\0' || !amount_chars.valid_or_null()) {
        return to_java_string(env, "ERROR\nFiber buildRouter failed: invalid string argument");
    }

    FiberBuildRouterOptions options = FIBER_BUILD_ROUTER_OPTIONS_INIT;
    options.hops_info_json = hops_chars.c_str();
    if (const char *amt = optional_non_empty(amount_chars)) {
        if (!parse_fiber_u128_hex(amt, &options.amount)) {
            return to_java_string(env, "ERROR\nFiber buildRouter failed: invalid amount");
        }
        options.has_amount = 1;
    }

    char *json = nullptr;
    FiberFfiStatus result = fiber_build_router(fiber_handle, &options, &json);
    std::string value;
    if (result == FIBER_FFI_STATUS_OK && json != nullptr) {
        value = json;
        fiber_string_free(json);
    }
    return to_java_string(env, prefixed_result(result, value, "buildRouter"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeSendPaymentWithRouter(
        JNIEnv *env,
        jclass,
        jstring router_json,
        jstring invoice,
        jstring payment_hash,
        jboolean dry_run) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle == nullptr) {
        return to_java_string(env, "ERROR\nFiber sendPaymentWithRouter failed: node is not running");
    }

    JniUtfString router_chars(env, router_json);
    JniUtfString invoice_chars(env, invoice);
    JniUtfString payment_hash_chars(env, payment_hash);
    if (!router_chars.is_present() || router_chars.c_str()[0] == '\0' ||
        !invoice_chars.valid_or_null() || !payment_hash_chars.valid_or_null()) {
        return to_java_string(env, "ERROR\nFiber sendPaymentWithRouter failed: invalid string argument");
    }

    FiberSendPaymentWithRouterOptions options = FIBER_SEND_PAYMENT_WITH_ROUTER_OPTIONS_INIT;
    options.router_json = router_chars.c_str();
    options.invoice = optional_non_empty(invoice_chars);
    options.payment_hash = optional_non_empty(payment_hash_chars);
    if (dry_run) {
        options.has_dry_run = 1;
        options.dry_run = 1;
    }

    char *json = nullptr;
    FiberFfiStatus result = fiber_send_payment_with_router(fiber_handle, &options, &json);
    std::string value;
    if (result == FIBER_FFI_STATUS_OK && json != nullptr) {
        value = json;
        fiber_string_free(json);
    }
    return to_java_string(env, prefixed_result(result, value, "sendPaymentWithRouter"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeGetPayment(
        JNIEnv *env,
        jclass,
        jstring payment_hash) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle == nullptr) {
        return to_java_string(env, "ERROR\nFiber getPayment failed: node is not running");
    }

    JniUtfString hash_chars(env, payment_hash);
    if (!hash_chars.is_present() || hash_chars.c_str()[0] == '\0') {
        return to_java_string(env, "ERROR\nFiber getPayment failed: invalid payment_hash argument");
    }

    char *json = nullptr;
    FiberFfiStatus result = fiber_get_payment(fiber_handle, hash_chars.c_str(), &json);
    std::string value;
    if (result == FIBER_FFI_STATUS_OK && json != nullptr) {
        value = json;
        fiber_string_free(json);
    }
    return to_java_string(env, prefixed_result(result, value, "getPayment"));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeListPayments(
        JNIEnv *env,
        jclass,
        jlong limit) {
    std::lock_guard<std::mutex> lock(fiber_mutex);
    if (fiber_handle == nullptr) {
        return to_java_string(env, "ERROR\nFiber listPayments failed: node is not running");
    }

    FiberListPaymentsOptions options = FIBER_LIST_PAYMENTS_OPTIONS_INIT;
    options.status = FIBER_PAYMENT_STATUS_FILTER_ALL;
    if (limit > 0) {
        options.has_limit = 1;
        options.limit = static_cast<uint64_t>(limit);
    }

    char *json = nullptr;
    FiberFfiStatus result = fiber_list_payments(fiber_handle, &options, &json);
    std::string value;
    if (result == FIBER_FFI_STATUS_OK && json != nullptr) {
        value = json;
        fiber_string_free(json);
    }
    return to_java_string(env, prefixed_result(result, value, "listPayments"));
}
