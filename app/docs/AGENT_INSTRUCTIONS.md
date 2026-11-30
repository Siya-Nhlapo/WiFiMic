# WiFiMic — Android Studio AI Agent Instructions

## 1. Mission and scope

You are responsible exclusively for developing the Android sender application (`com.example.wifimic`).

The Android application captures microphone audio from the Android device and transmits it over local Wi-Fi using UDP to a Windows receiver.

**You must NOT build, modify, generate, or implement the Windows receiver.**

The Windows receiver will be developed separately in VS Code using Python.

## 2. Documentation authority

Read the following documents before planning or modifying code:

1. `ARCHITECTURE.md` — authoritative shared system architecture and network protocol.
2. `ANDROID_SPEC.md` — authoritative Android implementation requirements.
3. `AGENT_INSTRUCTIONS.md` — your implementation rules and development workflow.
4. `WINDOWS_RECEIVER_SPEC.md` — reference-only documentation.

### Important distinction

`WINDOWS_RECEIVER_SPEC.md` exists exclusively to communicate the expected receiver behaviour and maintain interoperability between the two applications.

You may consult it to understand:
- Expected UDP packet structure.
- Audio format compatibility.
- Network destination requirements.
- Receiver expectations and error handling.

You must NOT:
- Create Python files.
- Implement the Windows receiver.
- Modify Windows receiver code.
- Install or configure Python dependencies.
- Implement VB-CABLE integration.
- Generate Windows firewall scripts.
- Attempt to build the Windows application.

## 3. Non-negotiable ownership boundary

Your deliverable is the Android sender application only.

Your implementation must produce UDP packets that comply exactly with `ARCHITECTURE.md`, allowing a separately developed Python receiver to consume them.

Do not expand the project scope beyond Android sender functionality without explicit authorization from the user.

## 4. Responsibility boundaries

Adapt to existing conventions; a suitable structure is:

``` text
app/src/main/java/com/example/wifimic/
  MainActivity.kt
  ui/
    WiFiMicScreen.kt
    WiFiMicViewModel.kt
    WiFiMicUiState.kt
  audio/
    AudioStreamingService.kt
    AudioCaptureEngine.kt
  network/
    WiFiMicProtocol.kt
    UdpAudioSender.kt
  validation/
    Ipv4Validator.kt
```

Responsibilities: - `WiFiMicProtocol`: constants, header encoding, PCM
serialization, packet invariants. - `Ipv4Validator`: strict
dotted-decimal IPv4 validation. - `AudioCaptureEngine`: AudioRecord
creation, capture reads, sample accumulation. - `UdpAudioSender`: socket
ownership and datagram sending. - `AudioStreamingService`: foreground
lifecycle and deterministic cleanup. - `WiFiMicViewModel`: configuration
and observable UI state. - `WiFiMicScreen`: rendering and user actions
only.

Do not create empty abstraction layers just to match this tree.

## 5. Service lifecycle checklist

-   [ ] Request `RECORD_AUDIO` at runtime.
-   [ ] Start microphone foreground service only from visible Activity
    after permission grant and explicit Start tap.
-   [ ] Declare microphone foreground type and permissions appropriate
    to target SDK.
-   [ ] Create persistent notification with Stop action.
-   [ ] Service is independent of Activity/Compose lifecycle.
-   [ ] Stop works from UI and notification.
-   [ ] Cleanup is idempotent on cancellation, exception, service
    destruction and Stop.
-   [ ] Stop/release AudioRecord and close socket; release optional
    locks.
-   [ ] Never start microphone capture from boot receiver or arbitrary
    background context.

## 6. Protocol implementation checklist

Implement and unit-test packet construction before audio integration.

-   [ ] Magic `WFM1`.
-   [ ] Version 1; flags 0.
-   [ ] Header length 24.
-   [ ] Sequence unsigned 32-bit big-endian.
-   [ ] Sample rate 44,100.
-   [ ] Channels 1; bits/sample 16.
-   [ ] Samples/packet 512; reserved 0.
-   [ ] PCM = 512 signed little-endian int16 samples.
-   [ ] Datagram total = 1,048 bytes.
-   [ ] Sequence increments once per packet and wraps modulo 2\^32.

Test known header bytes and positive/negative sample serialization. Do
not proceed until tests pass.

## 7. Audio and concurrency checklist

-   [ ] Check `AudioRecord.getMinBufferSize()` error values.
-   [ ] Check recorder initialization state.
-   [ ] Accumulate partial reads until exactly 512 samples.
-   [ ] Reuse buffers; avoid allocations in hot loop.
-   [ ] Capture/send work off main thread.
-   [ ] Coroutine scope owned by service.
-   [ ] Do not swallow `CancellationException`.
-   [ ] Unblock blocking read during Stop.
-   [ ] Coordinate socket close and AudioRecord stop.
-   [ ] Avoid concurrent double-release.
-   [ ] Send errors do not cause tight retry loops.

## 8. UI checklist

-   [ ] Windows IPv4 input.
-   [ ] Port defaults to 50005.
-   [ ] Start and Stop.
-   [ ] Permission-denied explanation.
-   [ ] Truthful statuses: Idle, Starting, Streaming, Interrupted,
    Stopping, Error.
-   [ ] Visible active-microphone transmission indicator.
-   [ ] Target and basic packet diagnostics.
-   [ ] Invalid IP prevents Start.
-   [ ] UI state survives configuration changes appropriately.
-   [ ] Service state, not button state, determines actual streaming
    status.

## 9. Device edge cases

Test on OPPO CPH2629: - Screen off and app backgrounded. - ColorOS
battery optimization / auto-start. - Wi-Fi power-saving stalls. - Wi-Fi
loss/reconnection. - Incoming call / microphone contention. - Permission
revoked or denied. - Notification Stop action. - Repeated Start/Stop. -
Battery saver / low battery.

Do not promise that a foreground service defeats all OEM battery
restrictions. Provide troubleshooting guidance and report observed
failures.

## 10. Development sequence

1.  Inspect project and report baseline.
2.  Add protocol constants and pure packet encoder.
3.  Add unit tests for header bytes, payload bytes, packet length and
    sequence wrap.
4.  Add strict IPv4 validation and tests.
5.  Add local AudioRecord capture without networking.
6.  Add UDP sender and verify packet bytes/length.
7.  Add microphone foreground service and notification Stop.
8.  Connect Compose UI to service state.
9.  Add diagnostics and robust error handling.
10. Test end-to-end with Windows receiver.

After each stage: - Summarize files changed. - Explain important
decisions. - Run available tests/build checks. - Report exact failures;
never claim tests passed unless run. - Avoid dumping entire files into
chat unless requested.

## 11. Completion criteria

Implementation is not complete until: - Android app builds. - Protocol
unit tests pass. - Phone sends valid 1,048-byte packets to configured
Windows IP:50005. - Microphone service survives screen-off testing on
target OPPO device. - Stop releases microphone and network resources. -
Windows receiver decodes packets and plays through VB-CABLE. - Error
states are visible and actionable.

**Final instruction:** correctness and lifecycle reliability come before
visual polish. Preserve the protocol contract. If a requirement is
ambiguous, ask the user instead of guessing.
