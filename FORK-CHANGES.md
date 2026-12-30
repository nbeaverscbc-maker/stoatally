# Fork Changes — Home Lab Edition

A detailed changelog of every modification made to this fork for our home
lab, newest work first. Baseline: the `tribixbite/stoatally` fork of
`stoatchat/for-android` (AGPL; upstream dormant since 2026-02-28).
Current version: **1.26** (versionCode 1003418), branch `dev`.

Companion to the upstream
[fork-changes page](https://tribixbite.github.io/stoatally/reference/fork-changes/)
— that list covers the original fork author's additions; this document
covers **our** changes on top.

---

## 1. Voice & Calls

### 1.1 Voice permission loop fix (2026-12-20, verified on device)
Fresh installs were stuck in an endless "grant permission" sheet and never
saw the system mic dialog. Root cause: `VoicePermissionSwitch.kt` required
RECORD_AUDIO + CAMERA jointly and treated *never-asked* as *permanently
denied* (`denied && !shouldShowRationale` is also the never-requested
state), routing new users to app settings instead of the system dialog.
This is upstream issue `tribixbite/stoatally#2`.

- Mic-only gate; `hasAsked` (rememberSaveable) distinguishes never-asked
  (launch the system dialog) from permanently-denied (offer Open settings).
- Retry CTA. New strings: `voice_join_permission_rationale_cta_retry` /
  `_cta_settings`.
- The only voice permission gate in the app is `MainActivity.kt` (~line
  1006, wraps VoiceSheet); `ChatRouterScreen:930` is POST_NOTIFICATIONS.
- Upstream `for-android` has the same joint gate — candidate upstream PR.

### 1.2 Mic tile always rendered muted (2026-12-20, dev4)
livekit-android 2.21.0: `RoomScope(audio=true)` auto-captures and publishes
the mic but leaves `Participant.isMicrophoneEnabled` false, so every tile
drew the slashed-mic icon even though audio flowed.

- `VoiceSheet.kt`: on join, `room.localParticipant.setMicrophoneEnabled(true)`
  inside `LaunchedEffect(room, room.state)` guarded by
  `room.state == CONNECTED && !viewModel.isMuted` (guard stops a reconnect
  from unmute-ing a deliberately-muted user).
- Tile state observed via `it::isMicrophoneEnabled.flow`
  (`io.livekit.android.util.flow`) + `collectAsState`.

### 1.3 Hang-up → rejoin failure: stale LiveKit token (2026-12-21, dev8, verified)
After hanging up, rejoining failed until the app was force-closed.
`VoiceSheetViewModel` is activity-scoped and cached the voice token in
SavedStateHandle; `RoomScope(connect = true)` connected immediately with
the STALE token before a fresh fetch, colliding with the fresh-token
reconnect (duplicate-identity churn).

- `getVoiceToken()` returns `String?` and clears cached creds at the START.
- `RoomScope` gated by `connect = connectedToken != null && viewModel.voiceToken == connectedToken`
  with a per-composition `remember{}` set only after a successful fresh
  fetch: exactly one connect per join, always with a fresh token.

### 1.4 DM / Group direct calls (2026-12-20, dev5)
The fork hid the call button for DMs/groups: the gate in `ChannelScreen.kt`
only checked `channel.voice != null`, but DM/Group channels have no `voice`
object (web treats them as voice-capable via vc2). Everything downstream
(permissions, join flow keyed by channel id) already supported it.

- Gate widened to
  `(channelType == ChannelType.DirectMessage || channelType == ChannelType.Group || channel.voice != null)`.

### 1.5 call_started system message + voice join sound (2026-12-20, dev6)
- "Message cannot be displayed (call_started)" red error: the fork's
  `SystemMessageType` enum had no `call_started` case. Added `CALL_STARTED`
  and wired it through all five exhaustive `when` sites in
  `SystemMessage.kt` (render dispatch, icon, shape, background colour,
  content colour). Icon: `icn_call_24dp__fill`. String:
  `system_message_call_started` = "**%1$s** started a call".
- Voice join sound on first CONNECTED via the device default notification
  tone, once per session (`joinSoundPlayed` guard).

### 1.6 Minimized floating call card (2026-12-20, dev7)
Tapping outside or pressing back used to dispose `RoomScope` (it lived
inside `AnimatedVisibility`), hanging up the call.

- `VoiceSheet` gained `minimized` / `onExpand` params; minimized draws a
  private `FloatingCallCard` (tap-to-expand, mic toggle, status, hang-up).
- `MainActivity`: call UI always composed while `voiceChannelId != null`;
  tap-outside/back now only MINIMIZE. Only the red button ends the call.
- Mirrors the web app's floating call card (top-right anchor).

### 1.7 Web-parity control bar, real camera / screen share / deafen, sounds (2026-12-21, dev9)
- Action bar: one pill with mic / deafen / camera / screen-share icon
  buttons + separate error-colored end-call button (web
  `VoiceCallCardActions.tsx` parity).
- CAMERA is real: `setCameraEnabled` via `toggleCamera()`, state from
  `localParticipant::isCameraEnabled.flow`.
- SCREEN SHARE is real: `MediaProjectionManager.createScreenCaptureIntent()`
  → `setScreenShareEnabled(true, ScreenCaptureParams(data))`. The SDK's own
  `ScreenCaptureService` FGS merges from the AAR manifest — no fork manifest
  edit needed at targetSdk 36.
- DEAFEN: volume 0.0 on every remote audio track + local mic off; re-applies
  to newly subscribed tracks while deafened.
- New `composables/voice/VoiceSoundPlayer.kt` (SoundPool, max 4 streams,
  QUEUE_UNTIL_LOADED) + 8 `sfx_*` assets copied verbatim from upstream.
  Triggers: participant join/leave, screen-share track published/unpublished.
- Notification sounds: all four notification channels now get a sound
  (Android 8+ channels created without `setSound()` are SILENT — upstream
  has the same bug). One-time migration
  (`sounds_migrated_v1`) deletes + recreates channels because the system
  caches channel definitions.

### 1.8 Call UI parity + top-bar join + foreground service (2026-12-21, dev12)
- Top-bar phone icon in `ChannelScreen.kt` TopAppBar joins voice from any
  channel/DM/group (same gates as the old join card, which was deleted).
- Participant tiles rewritten to the web look: circular 48dp avatar, name
  centered below, mic-off badge, pulsing speaking ring, deafen/camera/
  screenshare badges.
- **Foreground service** `services/OngoingCallService.kt` ported from
  upstream minus Telecom: keeps the call alive across app switches and
  screen-off. CallStyle notification with chronometer, hang-up and
  mute/unmute actions. Manifest: FOREGROUND_SERVICE + PHONE_CALL +
  MICROPHONE perms, `foregroundServiceType="phoneCall|microphone"`.
  Swipe-from-recents hangs up (`onTaskRemoved`).

### 1.9 Off-LAN calls (2026-12-21, server-side)
- LiveKit `rtc.use_external_ip: false` + `rtc.node_ip: <public IP>` so LAN
  phones get a directly-reachable candidate instead of hairpinning through
  the internet (livekit issue #4049 precedence: use_external_ip overrides
  node_ip). UDM forward `LiveKit-Voice 50000-50100/udp`; signaling rides
  443 via NPM. Verified: user at work + server logs showing selected
  candidates on the public IP.

---

## 2. Notifications & Push

### 2.1 Push notifications end-to-end (2026-12-21, verified: phone buzzed)
Self-hosted `stoatcord-bot` relay + own Firebase project (stoat-dcb2d),
pointed at our OWN Stoat instance — not stoat.chat.

- Relay runs as the owner's own account; app self-registers via
  Settings → Notifications → Push Provider → relay URL + API key
  (`POST /api/push/register`).
- Scope (decided 2026-12-21, kept as-is): server channels = @mentions only;
  DMs/groups = all incoming except sender's own.
- Public endpoint via NPM proxy host with LE cert.
- Known limitation: incoming-CALL push is not implemented — the relay only
  pushes chat messages/mentions, so a killed app won't ring for calls.

### 2.2 Notification channel sounds (in 1.7 above)
All channels get device-default notification sound; voice-calls channel
gets ringtone. One-time delete/recreate migration per sound-set version.

---

## 3. UI, Settings & Quality of Life

### 3.1 Sidebar Home button (2026-12-21, dev10)
Home icon in the channel-rail stickyHeader above the avatar (web
`ServerList.tsx` parity) + friend-request dot. Tap → Overview destination
and closes the drawer.

### 3.2 Font picker (2026-12-22, dev13/14)
Extended the existing `UserInterfaceFont` mechanism instead of rebuilding:
15 TTFs added (Ubuntu light→bold+italic converted from @fontsource woff2;
Comic Neue + Poppins statics from google/fonts — all OFL), new
`ui/theme/Fonts.kt` with `Typography.withFamily()`, three typographies,
loose FlowRow of 5 ToggleButtons in Appearance settings (each label rendered
in its own face). **Default font is now Ubuntu.**

### 3.3 Changelogs fully removed (2026-12-22, dev15)
All entry points deleted: SettingsScreen row, ChatRouterScreen auto-popup,
OverviewScreen card, DebugSettingsScreen heading + mark-unread button.
Screen/route files retained but unreachable. (Import-cleanup trap: keep
`extensions.zero` — `WindowInsets.zero` needs it.)

### 3.4 GIF picker (2026-12-22 dev15; retargeted to self-hosted gifbox, verified on device)
- New `api/gifbox/GifboxApi.kt` (ktor+OkHttp; contract ported from for-web
  `gifbox.ts`) + `composables/gif/GifPickerSheet.kt` (ModalBottomSheet,
  debounced search, 2-col grid, tap sends share URL). Wired via a "GIF"
  button next to emoji in the message field.
- Later commit retargets the picker at our SELF-HOSTED gifbox legacy API
  (`<origin>/gifbox`, X-Session-Token auth) because the NAS Stoat stack
  v0.15.5 predates the upstream gifbox oembed fix (v0.16.3).

### 3.5 Voice & Video settings page (2026-12-22, dev15)
New `VoiceVideoSettingsScreen.kt`: noise suppression / echo cancellation /
auto gain switches (KV-persisted), applied via
`room.audioTrackCaptureDefaults = LocalAudioTrackOptions(...)`. LiveKit
Android 2.21 has no device-picker or volume-gain API (OS-managed) — the
page says so instead of faking toggles.

### 3.6 Landing page setting (2026-12-24, dev17, versionName 1.16)
Settings option controlling where the app opens: Use Home (default) or Use
custom → pick a server, then a channel. Lists read LIVE from the API caches
so new servers/channels appear automatically. Replaces the old
restore-last-destination behavior (owner-confirmed tradeoff).

### 3.7 App icon replacement (2026-12-24, dev18, versionName 1.17)
Adaptive icon layers replaced: solid black background XML; foreground +
monochrome PNGs generated at 5 densities (artwork at 88% centered on black
canvas; monochrome = luminance threshold → white-on-transparent for themed
icons). Old vectors backed up outside the repo.

### 3.8 Version scheme (2026-12-22, dev13/14)
`versionName` bumped +1 minor per shipped build, devN suffix deleted. All
three version displays read `BuildConfig.VERSION_NAME` — one edit covers
all. Shipped builds: dev4→dev20 ≈ versionName 1.13→1.19.

### 3.9 Indented code block rendering fix (2026-12-28, dev19, versionName 1.18)
Messages with 4-space-indented code (config / YAML / log snippets) rendered
as an orange "[Unknown block type CODE_BLOCK]" label. Root cause: the Kotlin
fallback markdown renderer (markdown/jbm/JBMRenderer.kt, built on
intellij-markdown 0.7.3) handled fenced code blocks (CODE_FENCE) but had no
branch for indented code blocks (CODE_BLOCK — the element type the parser
emits for 4-space-indented code), so those nodes fell through to the
unknown-block else. Fix: the CODE_FENCE branch now also accepts CODE_BLOCK,
and JBMCodeBlockContent extracts indented-block text from its CODE_LINE
children, stripping the CommonMark 4-space indent per line. Styling matches
fenced blocks; indented blocks carry no fence language, so they render
unhighlighted under the default label.

### 3.10 Copy button on code blocks (2026-12-28, dev20, versionName 1.19)
JBMCodeBlockContent (used for both fenced and indented code blocks) now has
a "Copy" text button in its header row: copies the block's full text to the
clipboard and shows the standard "Copied to clipboard" toast, matching the
message context menu's copy pattern. Text button rather than an icon because
the app ships only material-icons-core (no ContentCopy glyph).

### 3.11 Giphy SDK picker (2026-12-29, dev21, versionName 1.20)
Second GIF source alongside gifbox: official `com.giphy.sdk:ui:2.5.4`
(MPL-2.0, allowlisted in aboutLibraries). `GifPickerSheet.kt` grew a
Gifbox | Giphy FilterChip toggle; the Giphy tab embeds `GiphyDialogView`
in an `AndroidView` and sending works exactly like gifbox (selection
sends the original .gif URL; the server embeds it). At this version the
key was build-time only — see 3.12 for the BYO replacement.

### 3.12 Bring-your-own Giphy API key (2026-12-29, dev22, versionName 1.21)
Personal-use SDK keys must not ship inside the APK (anyone holding the
APK can extract them). Replaced the baked key with a BYO setting:
- New `settings/providers/GiphyKeyStorageProvider.kt`: device-local key
  in the `revolt_kv` DataStore (same pattern as
  AgeGateUnlockedStorageProvider). `getEffectiveKey()` = saved key, else
  build-time fallback (empty in shipped builds).
- `ChatSettingsScreen`: "Giphy API key" field — whitespace-stripped on
  paste, blank removes the key.
- `GifPickerSheet`: resolves the effective key when the sheet opens;
  Giphy tab hidden without a key; the SDK is configured from the key in
  the `AndroidView` factory, so no startup configure is needed.
- `stoatbuild.properties` `giphy.api.key` emptied — no build (store or
  GitHub) carries a key; fresh clones are BYO-only automatically.

### 3.13 "APIs" settings section (2026-12-29, dev23, versionName 1.22)
Moved the Giphy key field out of Chat settings into a dedicated
Settings -> APIs screen (`ApisSettingsScreen.kt`, route `settings/apis`,
new entry in the settings list with an id-card icon and "Bring-your-own
API keys" subtitle). The section is the home for future third-party
keys; storage and picker behavior are unchanged from 3.12. The PWA
mirrors this with its own APIs settings page.

### 3.14 LLM endpoints in the APIs section (2026-12-29, dev24, versionName 1.23)

Added a multi-endpoint LLM configuration list to Settings -> APIs, below
the Giphy key. Each endpoint has a name, a backend preset (Ollama, vLLM,
llama.cpp, Strata, or generic OpenAI-compatible), a base URL, an optional
API key, and an optional model. Endpoints are stored as a JSON list in
revolt_kv (`LlmEndpointsStorageProvider`, pref `llm_endpoints_json_v1`),
device-local only. Nothing calls an endpoint yet - this is the
configuration half of a future chat-AI integration. The PWA mirrors this
with the same list in its APIs page (pref `llm:endpoints`).

### 3.15 Endpoint test button + explicit save (2026-12-29, dev25, versionName 1.24)

- Per-endpoint **Test connection** button (Settings -> APIs) on both
  surfaces: normalises the base URL to `/v1/models`, sends it with the
  Bearer key, and reports model count/names, HTTP status (401/403 flagged
  as "key rejected"), and latency. Android tests the draft values before
  saving.
- The endpoint list now edits a **draft**; **Save endpoints** persists it
  and shows a **Saved ✓** confirmation, with an "Unsaved changes" hint
  while dirty. Giphy key stays auto-saved.
- `network_security_config.xml` gained `<base-config
  cleartextTrafficPermitted="true" />`: BYO LLM endpoints are arbitrary
  LAN hosts over plain http and Android blocks cleartext by default.
  HTTPS certificate verification is unchanged; only plaintext to
  user-configured hosts is allowed.
- PWA caveat: browsers block http endpoints from https pages (mixed
  content) and require CORS headers on the server; the test button
  surfaces this as a clear error. Android has no such limits.

### 3.16 AI Chat screen + Strata auth fix (2026-12-29, dev26, versionName 1.25)

- New **AI Chat** screen (Settings -> AI Chat, route `ai-chat`): chat
  directly with the LLM endpoints configured in Settings > APIs. OpenAI
  messages format with a fixed system prompt, last 40 messages sent per
  request, device-local history (pref `ai_chat_messages_v1`, capped at
  200 messages), clear-chat action, endpoint picker chips when several
  endpoints are saved, and an empty state linking to the APIs settings.
- Requests go to `{base}/v1/chat/completions`; auth tries
  `Authorization: Bearer` first and falls back to `X-API-Key`.
  Discovered 2026-12-29: the Strata server rejects Bearer with 401 and
  accepts X-API-Key, so Strata-preset endpoints try X-API-Key first. The
  endpoints Test button uses the same fallback order.
- Read timeout 180 s for slow local generation; errors surface as ⚠
  bubbles and never include key material.

### 3.17 Channel history Q&A (2026-12-29, dev27, versionName 1.26)

- New **Ask AI about this channel** screen (robot icon in the channel top
  bar, route `ask-ai/{channelId}`): fetches the last 100 messages of the
  open channel with usernames, sends them as `username: message` context
  plus the typed question to the configured LLM endpoint, and shows the
  answer in-app. Nothing is posted to the channel; context capped at ~24k
  characters, oldest-first via ULID sort.
- LLM request code extracted from AiChatScreen into shared
  `screens/aichat/LlmClient.kt` (same Bearer/X-API-Key fallback order,
  Strata-first); AiChatScreen now calls `LlmClient.askChat`.
- Chat search needed no work: the fork already ships server-side message
  search (top-bar search icon -> `search/{channelId}` route,
  `api/routes/channel/Search.kt`).

### 3.18 Sidebar AI Chat entry + model auto-detect (2026-12-30, dev28, versionName 1.27)

- AI Chat button now lives directly below the Home button in the channel
  side drawer (robot icon), mirroring the sparkle entry in the web
  server rail; opens the existing `ai-chat` screen.
- `LlmClient.resolveModel()`: when an endpoint's model field is blank,
  the server's `/models` endpoint is queried and the first listed model
  is used (Strata, Ollama, vLLM and llama.cpp all list theirs there) -
  no more "No model set" errors on correctly configured servers.
  Benefits AI Chat and channel history Q&A alike.

---

## 4. Server-side changes (our Stoat instance, not in this APK)

- **Upload size limit** (2026-12-23): autumn `body_limit_size` was default
  20 MB, making the 500 MB NPM setting unreachable. Appended
  `[features.limits.global] body_limit_size = 524_288_000` to Revolt.toml
  (backup kept), restarted stoat-autumn only. Config is read once at start —
  any Revolt.toml change needs a container restart. Raise NPM
  `client_max_body_size` together with it.
- **LiveKit config** (see 1.9): `use_external_ip: false` + `node_ip`.
- **gifbox legacy API**: self-hosted gifbox v0.15.5 speaks the legacy API
  at `<origin>/gifbox`; the Android picker targets it (see 3.4).

---

## 5. Build & Distribution

### 5.1 Required local files (gitignored — build fails without them)
- `stoatbuild.properties` at repo root (sentry.dsn empty, flavour local,
  app name "Stoatally Dev") — missing it NPEs the debug buildType block.
- `app/google-services.json` — REAL Firebase config for FCM push
  (project stoat-dcb2d, only the `.dev` client). Never commit.

### 5.2 Build quirks patched in the working tree
- `aboutLibraries` strictMode needs "The 3-Clause BSD License" + "Public
  Domain" in allowedLicenses (two LiveKit transitive deps).
- `applicationIdSuffix` changed `.debug` → `.dev` so locally-signed APKs
  coexist with the author's signed debug APK (signature mismatch otherwise
  shows a bare "App not installed" dialog).

### 5.3 Build incantation (tight-RAM box)
```
ANDROID_HOME=~/Android/Sdk ./gradlew assembleDebug --console=plain \
  --max-workers=2 -Dorg.gradle.jvmargs="-Xmx3072m -XX:MaxMetaspaceSize=512m -Dfile.encoding=UTF-8" \
  -Dkotlin.daemon.jvmargs="-Xmx1200m"
```
Run in background; `pkill -f KotlinCompileDaemon` before retrying after an
OOM. JDK 17, android-36 / build-tools 36.0.0.

### 5.4 Delivery
APKs go to `~/stoat/apk/` (local) and the NAS `hermes/apk/` directory served
over HTTP on :8899 for phone sideloading. Store publishes via
`publish-app.sh` (auto-names from versionName).

### 5.5 Discord sounds — personal builds only (licensing)
A personal build swaps the bundled `sfx_*` call sounds for Discord's classic
sounds (10 mp3s). That state is **never pushed** — the sounds are swapped
back to upstream defaults (migration key `sounds_migrated_v3`) before every
GitHub push. The swap-back/restore procedure lives in the build notes.

---

## 6. Repo facts

- Remote: `origin` = `nbeaverscbc-maker/stoatally` (PRIVATE), default branch
  `dev`; `upstream` = `tribixbite/stoatally`.
- History was unshallowed (`git fetch --unshallow upstream`, 1128 commits) —
  shallow clones fail to push with "did not receive expected object".
- Commit identity is repo-local: nbeaverscbc-maker /
  293264121+nbeaverscbc-maker@users.noreply.github.com.
- gh token scopes are limited (no delete_repo, no admin:public_key) — use
  HTTPS pushes.

## Known gaps (phase 2)

- Incoming-CALL push ring (relay watches call_started → high-priority FCM +
  full-screen intent) — not implemented.
- Voice UI still gated behind the `useVoiceChats2p0` experiment flag
  (debug builds auto-unlock).
- LiveKit SDK divergence: 2.21.0 (fork) vs 2.26.1 (upstream).
- Web-parity leftovers: header icons (pin/members/gear), expand/fullscreen
  toggle on the call card, participant grid vs vertical list.