# WiFiMic --- Android Sender Specification

**Package:** `com.example.wifimic` · **Device:** OPPO CPH2629 / ColorOS\
**Language:** Kotlin · **UI:** Jetpack Compose + Material 3\
**Audio:** `AudioRecord` · **Transport:** `DatagramSocket` / UDP\
**Protocol:** `ARCHITECTURE.md`, version 1

## 1. Objective

Implement a reliable Android sender that captures microphone audio and
streams it to a configured Windows IPv4 address over local Wi-Fi. The
user can configure the target, start/stop transmission, and observe
truthful status.

`ARCHITECTURE.md` is authoritative for wire-format constants and packet
bytes. Do not invent another protocol.

## 2. Manifest permissions and service declaration

At minimum:

``` xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.RECORD_AUDIO" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />

<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MICROPHONE" />

<!-- Only if the implementation deliberately acquires a Wi-Fi lock. -->
<uses-permission android:name="android.permission.WAKE_LOCK" />
```

Service declaration:

``` xml
<service
    android:name=".audio.AudioStreamingService"
    android:exported="false"
    android:foregroundServiceType="microphone" />
```

Notes: - `INTERNET` is a normal install-time permission; do not request
it at runtime. - `RECORD_AUDIO` is dangerous and must be requested at
runtime before capture. - Foreground-service permissions are manifest
declarations, not runtime dialogs. - Do not request location, Bluetooth,
contacts, storage, or broad file permissions for this feature. -
`WAKE_LOCK` is optional and should be included only if a concrete lock
feature is implemented.

## 3. Foreground service and background execution

Microphone capture must be owned by an Android `Service`, not by a
Compose screen, Activity, or `LaunchedEffect`. The UI may be
destroyed/recreated while the service continues.

When the user presses Start while the Activity is visible and
`RECORD_AUDIO` is granted: 1. Validate target IPv4 and port. 2. Start
the microphone foreground service from the visible Activity. 3. Create
the notification channel. 4. Call `startForeground()` promptly with a
persistent notification and microphone service type. 5. Create/start
`AudioRecord`, create UDP socket, and begin streaming. 6. Include a Stop
action in the notification.

For Android 14+ (API 34+) targets, declare
`FOREGROUND_SERVICE_MICROPHONE`, set
`android:foregroundServiceType="microphone"`, and pass
`ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE` to `startForeground()`
using API-compatible code. `RECORD_AUDIO` must already be granted.

**Platform restriction:** microphone permission is while-in-use. Do not
start a microphone foreground service from an arbitrary background
state. Start it from a visible Activity after an explicit user tap. Do
not use boot receivers or background workers to start microphone
capture.

### Screen-off and app switching

A microphone foreground service with a visible notification is the
correct architecture for continued capture when the screen turns off or
the user switches apps. It is not a guarantee against OEM process
killing, microphone contention, or network suspension. Test on the
actual OPPO device.

Do not keep the Activity alive merely to preserve capture. Do not use a
permanent screen wake lock as the default solution.

### OPPO / ColorOS battery management

ColorOS may apply aggressive background and battery management. Add
troubleshooting guidance explaining that the user may need to: - Set
WiFiMic battery use to unrestricted / allow background activity (menu
names vary by ColorOS version). - Allow auto-start if the device exposes
that setting. - Avoid force-stopping the app during streaming. - Use a
stable Wi-Fi access point. - Test screen-off operation for at least
10--15 minutes.

Do not instruct the user to disable all battery protections silently.
Explain the battery trade-off and keep troubleshooting optional.

## 4. Audio capture configuration

Use `AudioRecord`, not `MediaRecorder`.

Required initial configuration:

``` kotlin
val sampleRate = 44_100
val channelConfig = AudioFormat.CHANNEL_IN_MONO
val audioFormat = AudioFormat.ENCODING_PCM_16BIT
val audioSource = MediaRecorder.AudioSource.VOICE_COMMUNICATION
```

`VOICE_COMMUNICATION` is tuned for VoIP-style capture and may use echo
cancellation or automatic gain control if available. Processing varies
by device. If future settings expose `MIC` or `VOICE_RECOGNITION`, make
the choice explicit and test it; do not silently switch sources.

Use `AudioRecord.getMinBufferSize()` and verify the result is positive.
Allocate a reusable recording buffer at least as large as the platform
minimum and suitable for continuous capture. The network packet remains
fixed at 512 samples; accumulate samples from partial
`AudioRecord.read()` calls until exactly 512 are available.

Recommended initial buffer: at least 4 packets (2,048 samples / 4,096
bytes), or a safe multiple of `getMinBufferSize()`. Avoid allocating
arrays on every loop iteration.

Check `AudioRecord.state == STATE_INITIALIZED`. Handle
`ERROR_BAD_VALUE`, `ERROR_INVALID_OPERATION`, `ERROR_DEAD_OBJECT`, and
negative reads. On dead object, stop the session, release resources,
show an actionable error, and optionally offer a controlled restart.

### Audio routing and competing apps

-   Android may change microphone routing when wired/Bluetooth headsets
    connect or another app takes microphone access.
-   Calls or other apps may interrupt capture.
-   Register `AudioRecordingCallback` where supported to observe
    silencing/configuration changes.
-   Do not assume the built-in microphone is always active.
-   This version captures microphone input only; it does not capture
    audio from other Android apps.

## 5. PCM serialization and packetization

Follow `ARCHITECTURE.md` exactly.

-   Read signed 16-bit samples into a reusable `ShortArray`.
-   Accumulate exactly 512 samples for each packet, even when reads are
    partial.
-   Serialize each sample explicitly as little-endian:
    -   byte 0 = `sample.toInt() and 0xFF`
    -   byte 1 = `(sample.toInt() shr 8) and 0xFF`
-   Build a 24-byte big-endian header.
-   Header: magic `WFM1`, version 1, flags 0, header length 24,
    sequence, sample rate 44100, channels 1, bits 16, samples 512,
    reserved 0.
-   Increment sequence once per complete packet, modulo 2\^32.
-   Send exactly 1,048 bytes to configured IPv4 address and UDP port
    50005.
-   Never send partial, empty, or oversized audio packets.
-   Do not add WAV headers, JSON, timestamps or compression.

Use reusable packet buffers where practical. Never block the main/UI
thread with capture or network sends.

## 6. Coroutine and threading architecture

Recommended separation:

``` text
Compose UI
   |
   | user actions / observes StateFlow
   v
ViewModel (configuration + UI state)
   |
   | explicit start/stop
   v
AudioStreamingService (lifecycle owner)
   |
   +--> capture/send worker (IO or dedicated dispatcher)
   +--> AudioRecord
   +--> DatagramSocket
   +--> optional Wi-Fi lock
```

A service-scoped `CoroutineScope(SupervisorJob() + Dispatchers.IO)` may
own the streaming job. Do not use `GlobalScope`. The capture loop must
not run on `Dispatchers.Main`.

Deterministic cleanup: 1. Set stopping flag / cancel streaming job. 2.
Stop `AudioRecord` if recording. 3. Close `DatagramSocket` to unblock
network operations. 4. Release `AudioRecord`. 5. Release any acquired
`WifiLock`. 6. Clear session references and update observable state. 7.
Remove notification and stop service as appropriate.

Use `try/finally`. Cleanup must be idempotent. Centralize ownership to
avoid concurrent double-release. Do not swallow `CancellationException`;
rethrow after cleanup.

A blocking `AudioRecord.read()` is not automatically cancellable. Stop
must call `AudioRecord.stop()` (guard invalid state) to unblock capture,
then safely join/cancel worker and release recorder. Avoid `runBlocking`
on the main thread.

## 7. UDP socket behaviour

-   Use `DatagramSocket`; set send buffer only if required.
-   Resolve/validate IPv4 before starting. Version 1 UI accepts IPv4
    literals only; no DNS.
-   Default port is 50005. If editable, validate range 1--65535.
-   Send to configured Windows IP and port.
-   Catch `SocketException`, `IOException`, and network errors.
-   Do not retry endlessly in a tight loop. On network loss, stop or
    enter bounded retry with backoff.
-   Successful UDP send does not prove receiver is running. Say
    "Sending" or "Streaming", not "Connected", unless a future handshake
    exists.
-   Handle Wi-Fi changes and network loss.
    `ConnectivityManager.NetworkCallback` may observe changes; do not
    bind socket to a network without a clear requirement.

## 8. Wi-Fi power saving and latency

Wi-Fi power management can cause bursty packet arrival, especially
screen-off or low-power. Do not assume a packet arrives every 11.61 ms.

-   Test initially without a Wi-Fi lock.
-   If screen-off stalls are measured, offer an optional streaming Wi-Fi
    lock; acquire only during an active session and release on every
    stop/error path.
-   A Wi-Fi lock increases battery use and is not a universal latency
    fix.
-   Do not acquire a CPU wake lock by default.
-   A microphone foreground service is the primary lifecycle mechanism.
-   Add wake locks only after measuring a reproducible issue.

## 9. Compose UI and state management

Use Jetpack Compose Material 3. Compose renders state and dispatches
actions; it does not own microphone/socket lifecycle.

Recommended UI: - Title: WiFiMic. - Windows IPv4 input (required). - UDP
port (default 50005; optional field). - Start and Stop buttons. -
Status: Idle / Requesting permission / Starting / Streaming /
Interrupted / Error / Stopping. - Target IP:port, packets sent, elapsed
time, last error. - Clear active-transmission indicator. - Permission
explanation when denied.

Use immutable UI state exposed through `StateFlow`; collect with
lifecycle-aware Compose APIs such as `collectAsStateWithLifecycle` when
dependency is available. Keep validation in a testable function/class.

Suggested model:

``` kotlin
enum class StreamStatus {
    IDLE, REQUESTING_PERMISSION, STARTING, STREAMING,
    INTERRUPTED, STOPPING, ERROR
}

data class WiFiMicUiState(
    val targetIp: String = "",
    val targetPort: String = "50005",
    val status: StreamStatus = StreamStatus.IDLE,
    val packetsSent: Long = 0,
    val errorMessage: String? = null
)
```

The service is the source of truth for actual streaming state. Do not
infer streaming merely because Start was tapped.

### Invalid IP handling

Version 1 accepts dotted-decimal IPv4 literals only. Validate all four
octets are numeric and each is 0--255. Reject missing/extra octets,
whitespace-only input, hostnames, IPv6 and malformed values. Do not rely
on a permissive regex alone.

Reject `0.0.0.0` and multicast/broadcast destinations. Loopback
(`127.0.0.1`) is only useful for same-device testing, not phone-to-PC
targeting. Do not guess the laptop's IP.

Trim surrounding whitespace before validation. Show inline error and
disable Start until valid. Never crash or silently substitute a default
IP.

## 10. Permission UX

-   Request `RECORD_AUDIO` when the user initiates Start or after a
    clear feature explanation.
-   If denied, explain why permission is needed and offer retry.
-   If permanently denied, show instructions to open App Settings; do
    not repeatedly trigger dialogs.
-   If permission is revoked while running, handle `SecurityException`
    and stop safely.
-   Never imply transmission has started before permission is granted
    and the service starts.

## 11. Errors and diagnostics

Provide actionable messages for microphone permission denied,
AudioRecord initialization failure, microphone busy, invalid IP/port,
socket failure, Wi-Fi loss, foreground-service restriction/missing
permission, unexpected service stop, and recording silenced/interrupted.

Track packets sent and send errors. Never log raw PCM or microphone
content.

## 12. Testing checklist

### Functional

-   [ ] Valid Windows IPv4 accepted; invalid forms rejected.
-   [ ] Runtime microphone permission flow works.
-   [ ] Start creates microphone foreground notification.
-   [ ] Datagrams are exactly 1,048 bytes and match the protocol.
-   [ ] Stop halts capture and releases socket/recorder.
-   [ ] Repeated Start/Stop does not leak resources.

### Lifecycle / device

-   [ ] Switch apps while streaming.
-   [ ] Screen off for 10--15 minutes.
-   [ ] Lock/unlock repeatedly.
-   [ ] Test low battery and battery saver.
-   [ ] Test ColorOS battery optimization / auto-start.
-   [ ] Test incoming call and competing microphone app.
-   [ ] Test Wi-Fi disconnect/reconnect and AP changes.
-   [ ] Test Bluetooth headset changes if relevant.

### Reliability

-   [ ] No main-thread blocking.
-   [ ] No unbounded coroutine or queue.
-   [ ] Cancellation always reaches cleanup.
-   [ ] Service/network failures leave truthful UI state.
-   [ ] No microphone service started from invalid background state.

## 13. Version 1 non-goals

Do not add compression, TCP fallback, Bluetooth streaming, cloud relay,
login, discovery, audio recording to storage, multi-phone mixing, or
custom DSP unless requested. Focus on correct, observable, stable mono
PCM streaming.
