import { useEffect, useMemo, useRef, useState } from "react"
import {
  CHANNEL_OPEN_FEE_BUFFER_CKB,
  CHANNEL_RESERVE_CKB,
  requiredWalletCkbForOpen,
} from "../../lib/fnn/format"
import {
  CKB_ASSET_ID,
  defaultAsset,
  findAssetById,
} from "../../lib/fnn/assets"
import type {
  AssetBalanceView,
  AssetView,
  OpenChannelPayload,
  SavedPeerEntry,
} from "../../lib/fnn/types"
import { pubkeysEqual } from "../../lib/fnn/relay"
import {
  liquidityForNetwork,
  type LiquidityProvider,
} from "../../lib/liquidity"
import {
  FIBER_MIN_CHANNEL_FUNDING_CKB,
  truncatePubkey,
} from "../../lib/public-relays"
import { Badge } from "../ui/badge"
import { Button } from "../ui/button"
import { CopyButton } from "../ui/copy-button"
import {
  Dialog,
  DialogActions,
  DialogBody,
  DialogDescription,
  DialogTitle,
} from "../ui/dialog"
import { Description, Field, FieldGroup, Label } from "../ui/fieldset"
import { Input } from "../ui/input"
import { PageErrorBanner } from "../ui/page-error-banner"
import { Select } from "../ui/select"
import { Text } from "../ui/text"

type OpenChannelDialogProps = {
  open: boolean
  onClose: () => void
  network: string | null
  savedPeers: SavedPeerEntry[]
  assets: AssetView[]
  onChainBalances: AssetBalanceView[]
  minFundingCkb: number
  availableWalletCkb: number | null
  onChainWalletError: string | null
  supportsChannelV2: boolean
  isActing: boolean
  actionError: string | null
  actionWarning?: string | null
  onOpenChannel: (payload: OpenChannelPayload) => Promise<string | null>
  onClearError: () => void
}

function peerChannelLabel(peer: SavedPeerEntry): string {
  if (peer.channelCount === 0) return ""
  return peer.channelCount === 1
    ? " (1 channel)"
    : ` (${peer.channelCount} channels)`
}

function peerCompatLabel(peer: SavedPeerEntry): string {
  if (peer.supportsChannelV2 === false) return " · older Fiber"
  return ""
}

function describeFunding({
  noSavedPeers,
  noConnectedPeers,
  provider,
  connectedToProvider,
  symbol,
}: {
  noSavedPeers: boolean
  noConnectedPeers: boolean
  provider: LiquidityProvider | null
  connectedToProvider: boolean
  symbol: string
}): string {
  if (noSavedPeers) {
    return "Connect to a public hub on the Network page first, then add funds."
  }
  if (noConnectedPeers) {
    return "None of your peers are connected. Connect a peer on the Network page first, then add funds."
  }
  if (provider !== null && provider.mode === "lsp") {
    return `Fiber connects to ${provider.label} automatically. This moves ${symbol} from your wallet so you can send. ${provider.label} funds a channel when you receive.`
  }
  if (provider !== null && connectedToProvider) {
    return `Move ${symbol} from your wallet into Fiber. About ${CHANNEL_RESERVE_CKB} CKB stays on chain as the cell reserve, plus a small fee.`
  }
  return `Move ${symbol} into Fiber through a public hub. About ${CHANNEL_RESERVE_CKB} CKB stays on chain as the cell reserve, plus a small fee.`
}

function peerSupportsChannelV2(
  peer: SavedPeerEntry | null,
): boolean | null {
  if (!peer) return null
  if (peer.supportsChannelV2 === true) return true
  if (peer.supportsChannelV2 === false) return false
  return null
}

export function OpenChannelDialog({
  open,
  onClose,
  network,
  savedPeers,
  assets,
  onChainBalances,
  minFundingCkb,
  availableWalletCkb,
  onChainWalletError,
  supportsChannelV2,
  isActing,
  actionError,
  actionWarning = null,
  onOpenChannel,
  onClearError,
}: OpenChannelDialogProps) {
  const catalog = assets.length > 0 ? assets : [defaultAsset([])]
  const [selectedAssetId, setSelectedAssetId] = useState(CKB_ASSET_ID)
  const [selectedPubkey, setSelectedPubkey] = useState("")
  const [capacity, setCapacity] = useState("")
  const [validationError, setValidationError] = useState<string | null>(null)
  const [chooseOtherHub, setChooseOtherHub] = useState(false)
  const provider = liquidityForNetwork(network)

  const selectedAsset =
    findAssetById(catalog, selectedAssetId) ?? defaultAsset(catalog)
  const isCkbChannel = selectedAsset.id === CKB_ASSET_ID

  const connectedPeers = useMemo(
    () => savedPeers.filter((peer) => peer.connected),
    [savedPeers],
  )

  const selectedPeer = useMemo(
    () =>
      connectedPeers.find((peer) => peer.pubkey === selectedPubkey) ?? null,
    [connectedPeers, selectedPubkey],
  )

  const selectedPeerV2 = peerSupportsChannelV2(selectedPeer)
  /** Graph hint only — Fiber decides from the live Init/session features. */
  const peerGraphLacksV2 = supportsChannelV2 && selectedPeerV2 === false

  const assetBalanceDisplay = useMemo(() => {
    const match = onChainBalances.find(
      (balance) => balance.assetId === selectedAsset.id,
    )
    return match?.amountDisplay ?? "0"
  }, [onChainBalances, selectedAsset.id])

  const parsedCapacity = useMemo(() => {
    const trimmed = capacity.trim()
    if (!trimmed) return null
    const parsed = Number(trimmed)
    if (!Number.isFinite(parsed) || parsed <= 0) return null
    if (isCkbChannel && !Number.isInteger(parsed)) return null
    return parsed
  }, [capacity, isCkbChannel])

  const requiredWalletCkb =
    isCkbChannel && parsedCapacity !== null
      ? requiredWalletCkbForOpen(parsedCapacity)
      : null

  const insufficientWalletBalance =
    isCkbChannel &&
    availableWalletCkb !== null &&
    requiredWalletCkb !== null &&
    availableWalletCkb < requiredWalletCkb

  const walletBalanceUnavailable = onChainWalletError !== null
  const noSavedPeers = savedPeers.length === 0
  const noConnectedPeers = connectedPeers.length === 0
  const activeProvider = chooseOtherHub ? null : provider
  const lspMode = activeProvider?.mode === "lsp"
  const providerPeer = activeProvider
    ? (connectedPeers.find((peer) =>
        pubkeysEqual(peer.pubkey, activeProvider.pubkey),
      ) ?? null)
    : null
  const effectiveMinFundingCkb =
    lspMode && isCkbChannel ? FIBER_MIN_CHANNEL_FUNDING_CKB : minFundingCkb
  const belowMinimum =
    isCkbChannel &&
    parsedCapacity !== null &&
    parsedCapacity < effectiveMinFundingCkb

  const submitDisabled =
    isActing ||
    !selectedPubkey ||
    (!lspMode && (noConnectedPeers || noSavedPeers)) ||
    walletBalanceUnavailable ||
    belowMinimum === true ||
    insufficientWalletBalance === true

  const wasOpen = useRef(false)
  useEffect(() => {
    const justOpened = open && !wasOpen.current
    wasOpen.current = open
    if (!justOpened) return

    setValidationError(null)
    onClearError()
    setSelectedAssetId(CKB_ASSET_ID)
    setChooseOtherHub(false)
    const defaultPeer =
      provider?.mode === "lsp"
        ? provider.pubkey
        : (providerPeer?.pubkey ?? connectedPeers[0]?.pubkey ?? "")
    setSelectedPubkey(defaultPeer)
    setCapacity(
      defaultPeer
        ? String(
            provider?.mode === "lsp" && isCkbChannel
              ? FIBER_MIN_CHANNEL_FUNDING_CKB
              : minFundingCkb,
          )
        : "",
    )
  }, [
    connectedPeers,
    isCkbChannel,
    minFundingCkb,
    onClearError,
    open,
    provider,
    providerPeer,
  ])

  useEffect(() => {
    if (!open) return
    if (lspMode && activeProvider) {
      if (selectedPubkey !== activeProvider.pubkey) {
        setSelectedPubkey(activeProvider.pubkey)
      }
      return
    }
    if (
      selectedPubkey &&
      connectedPeers.some((peer) => peer.pubkey === selectedPubkey)
    ) {
      return
    }
    setSelectedPubkey(providerPeer?.pubkey ?? connectedPeers[0]?.pubkey ?? "")
  }, [
    activeProvider,
    connectedPeers,
    lspMode,
    open,
    providerPeer,
    selectedPubkey,
  ])

  useEffect(() => {
    if (!open || isCkbChannel) return
    setCapacity("")
  }, [isCkbChannel, open, selectedAssetId])

  async function handleSubmit() {
    if (!selectedPubkey) {
      setValidationError("Select a connected peer to open a channel with.")
      return
    }

    if (walletBalanceUnavailable) {
      setValidationError(
        "Could not read on-chain wallet balance. Refresh the page and try again.",
      )
      return
    }

    if (parsedCapacity === null) {
      setValidationError(
        isCkbChannel
          ? `Enter a whole number of at least ${effectiveMinFundingCkb} CKB.`
          : `Enter a valid ${selectedAsset.symbol} amount greater than zero.`,
      )
      return
    }

    if (isCkbChannel) {
      if (
        availableWalletCkb !== null &&
        availableWalletCkb < requiredWalletCkbForOpen(parsedCapacity)
      ) {
        const required = requiredWalletCkbForOpen(parsedCapacity)
        setValidationError(
          `Insufficient on-chain CKB. Need at least ${required} CKB (${parsedCapacity} funding + ${CHANNEL_RESERVE_CKB} reserve + ${CHANNEL_OPEN_FEE_BUFFER_CKB} fee buffer) but wallet has ${availableWalletCkb} CKB.`,
        )
        return
      }
    }

    if (
      availableWalletCkb !== null &&
      availableWalletCkb <
        CHANNEL_RESERVE_CKB + CHANNEL_OPEN_FEE_BUFFER_CKB
    ) {
      setValidationError(
        `Insufficient on-chain CKB for reserve and fees. Need at least ${CHANNEL_RESERVE_CKB + CHANNEL_OPEN_FEE_BUFFER_CKB} CKB.`,
      )
      return
    }

    setValidationError(null)

    try {
      const warning = await onOpenChannel({
        pubkey: selectedPubkey,
        fundingAmount: parsedCapacity,
        udtTypeScript: selectedAsset.udtTypeScript ?? undefined,
      })
      if (!warning) {
        onClose()
      }
    } catch {
      // actionError is set by the hook
    }
  }

  const usingProvider = lspMode || (activeProvider !== null && providerPeer !== null)
  const capacityLabel = !isCkbChannel
    ? `Channel capacity (${selectedAsset.symbol})`
    : usingProvider
      ? "Amount (CKB)"
      : "Channel capacity (CKB)"
  const fundingDescription = describeFunding({
    noSavedPeers,
    noConnectedPeers,
    provider: activeProvider,
    connectedToProvider: providerPeer !== null,
    symbol: selectedAsset.symbol,
  })

  return (
    <Dialog
      open={open}
      onClose={isActing ? () => {} : onClose}
      size="lg"
    >
      <DialogTitle>Add funds</DialogTitle>
      <DialogDescription>{fundingDescription}</DialogDescription>

      <DialogBody>
        <FieldGroup>
          <Field>
            <Label>Funding asset</Label>
            <Select
              value={selectedAssetId}
              onChange={(event) => setSelectedAssetId(event.target.value)}
              disabled={isActing}
            >
              {catalog.map((asset) => (
                <option key={asset.id} value={asset.id}>
                  {asset.name}
                </option>
              ))}
            </Select>
            <Description>
              Available for funding: {assetBalanceDisplay}
              {availableWalletCkb !== null
                ? ` · Spendable CKB: ${availableWalletCkb}`
                : null}
            </Description>
          </Field>

          <Field>
            <Label>{usingProvider ? "Connection" : "Connected peer"}</Label>
            {lspMode && activeProvider ? (
              <div className="space-y-2">
                <Text className="text-sm text-zinc-950 dark:text-white">
                  {activeProvider.label}
                </Text>
                <Description>
                  Fiber keeps this connection up.
                </Description>
                {connectedPeers.some(
                  (peer) => !pubkeysEqual(peer.pubkey, activeProvider.pubkey),
                ) ? (
                  <button
                    type="button"
                    className="text-xs font-medium text-zinc-600 underline decoration-zinc-400 underline-offset-2 hover:text-zinc-950 dark:text-zinc-300 dark:hover:text-white"
                    onClick={() => setChooseOtherHub(true)}
                    disabled={isActing}
                  >
                    Open with another connected peer
                  </button>
                ) : null}
              </div>
            ) : activeProvider && providerPeer ? (
              <div className="space-y-2">
                <Text className="text-sm text-zinc-950 dark:text-white">
                  {activeProvider.label}
                </Text>
                {connectedPeers.some(
                  (peer) => !pubkeysEqual(peer.pubkey, providerPeer.pubkey),
                ) ? (
                  <button
                    type="button"
                    className="text-xs font-medium text-zinc-600 underline decoration-zinc-400 underline-offset-2 hover:text-zinc-950 dark:text-zinc-300 dark:hover:text-white"
                    onClick={() => setChooseOtherHub(true)}
                    disabled={isActing}
                  >
                    Open with another connected peer
                  </button>
                ) : null}
              </div>
            ) : noSavedPeers ? (
              <Text className="text-sm text-zinc-500 dark:text-zinc-400">
                No peers available. Connect a peer on the Network page first.
              </Text>
            ) : noConnectedPeers ? (
              <Text className="text-sm text-zinc-500 dark:text-zinc-400">
                No connected peers. Connect a peer on the Network page, then
                try again.
              </Text>
            ) : (
              <Select
                value={selectedPubkey}
                onChange={(event) => setSelectedPubkey(event.target.value)}
                disabled={isActing}
              >
                {connectedPeers.map((peer) => (
                  <option key={peer.pubkey} value={peer.pubkey}>
                    {truncatePubkey(peer.pubkey)}
                    {peerChannelLabel(peer)}
                    {supportsChannelV2 ? peerCompatLabel(peer) : ""}
                  </option>
                ))}
              </Select>
            )}
            {selectedPubkey && !usingProvider ? (
              <div className="mt-2 flex items-center gap-2">
                <span
                  className="min-w-0 flex-1 font-mono text-xs break-all text-zinc-600 dark:text-zinc-300"
                  title={selectedPubkey}
                >
                  {selectedPubkey}
                </span>
                <CopyButton value={selectedPubkey} label="Copy peer pubkey" />
              </div>
            ) : null}
          </Field>

          {selectedPeer ? (
            <Field>
              <Label>Peer connection</Label>
              <div className="flex flex-wrap items-center gap-2">
                <Badge color="green">Connected</Badge>
                {selectedPeer.channelCount > 0 ? (
                  <Badge color="blue">
                    {selectedPeer.channelCount === 1
                      ? "1 channel"
                      : `${selectedPeer.channelCount} channels`}
                  </Badge>
                ) : null}
                {supportsChannelV2 && selectedPeerV2 === false ? (
                  <Badge color="amber">Older Fiber</Badge>
                ) : null}
              </div>
              {peerGraphLacksV2 ? (
                <Description className="text-amber-700 dark:text-amber-400">
                  Their gossip announcement does not advertise Channel V2. Fiber
                  still decides from the live session — the open may work if they
                  already upgraded, otherwise Fiber will reject it.
                </Description>
              ) : null}
              {supportsChannelV2 && selectedPeerV2 === null ? (
                <Description>
                  Not found in the network graph yet. Private or newly announced
                  peers may still work; Fiber will reject the open if they lack
                  Channel V2.
                </Description>
              ) : null}
            </Field>
          ) : null}

          <Field>
            <Label>{capacityLabel}</Label>
            <Input
              value={capacity}
              onChange={(event) => setCapacity(event.target.value)}
              inputMode={isCkbChannel ? "numeric" : "decimal"}
              placeholder={isCkbChannel ? String(effectiveMinFundingCkb) : "0.00"}
              disabled={!selectedPubkey}
            />
            {isCkbChannel ? (
              <Description>
                Minimum {effectiveMinFundingCkb} CKB, including about {CHANNEL_RESERVE_CKB} CKB
                for the on-chain cell reserve.
              </Description>
            ) : (
              <Description>
                Enter the {selectedAsset.symbol} amount to fund this channel.
              </Description>
            )}
          </Field>
        </FieldGroup>

        {walletBalanceUnavailable ? (
          <Text className="mt-4 text-sm text-amber-700 dark:text-amber-300">
            Could not read on-chain wallet balance. Check your network connection
            and refresh before opening a channel.
          </Text>
        ) : null}
        {insufficientWalletBalance && requiredWalletCkb !== null ? (
          <Text className="mt-4 text-sm text-amber-700 dark:text-amber-300">
            On-chain wallet has {availableWalletCkb} CKB but this open needs at
            least {requiredWalletCkb} CKB. Check your on-chain wallet balance.
          </Text>
        ) : null}
        {belowMinimum ? (
          <Text className="mt-4 text-sm text-amber-700 dark:text-amber-300">
            {effectiveMinFundingCkb} CKB is the minimum channel capacity.
          </Text>
        ) : null}
        {validationError ? (
          <Text className="mt-4 text-sm text-red-600 dark:text-red-400">
            {validationError}
          </Text>
        ) : null}
        {actionError ? (
          <PageErrorBanner
            className="mt-4"
            message={actionError}
            onDismiss={onClearError}
          />
        ) : null}
        {actionWarning && !actionError ? (
          <Text className="mt-4 text-sm text-amber-700 dark:text-amber-300">
            {actionWarning}
          </Text>
        ) : null}
      </DialogBody>

      <DialogActions>
        <Button plain onClick={onClose} disabled={isActing}>
          {actionWarning ? "Close" : "Cancel"}
        </Button>
        {actionWarning ? null : (
          <Button
            onClick={() => void handleSubmit()}
            disabled={submitDisabled}
          >
            {isActing ? "Adding funds…" : "Add funds"}
          </Button>
        )}
      </DialogActions>
    </Dialog>
  )
}
