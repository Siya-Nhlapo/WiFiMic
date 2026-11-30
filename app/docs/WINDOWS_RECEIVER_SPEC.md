# WiFiMic --- Windows 11 Python Receiver Specification

**Platform:** Windows 11 · **Runtime:** Python 3\
**Libraries:** `sounddevice`, `numpy` · **Transport:** UDP/IPv4\
**Bind:** `0.0.0.0:50005` · **Output:** VB-CABLE `CABLE Input`\
**Protocol:** `ARCHITECTURE.md`, version 1

## 1. Objective

Receive WiFiMic UDP packets, validate and reorder them, absorb short
network jitter and packet loss, and continuously write mono 44.1 kHz
signed PCM16 audio to VB-CABLE.

UDP packets are not guaranteed to arrive once, in order, or at fixed
intervals.

## 2. Dependencies

``` powershell
py -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
python -m pip install sounddevice numpy
```

Inspect devices:

``` powershell
python -c "import sounddevice as sd; print(sd.query_devices())"
```

Do not require administrator rights to run Python. Administrator rights
may be required to install VB-CABLE or create firewall rules.

## 3. VB-CABLE setup

1.  Download VB-CABLE from the official VB-Audio website.
2.  Extract the package.
3.  Run the setup executable as Administrator.
4.  Reboot if requested.
5.  Confirm playback/output endpoint **CABLE Input** is enabled.
6.  Confirm recording/input endpoint **CABLE Output** is enabled.
7.  Select **CABLE Input** as Python's `sounddevice` output device.
8.  Select **CABLE Output** as the microphone in Zoom, Discord, OBS,
    etc.

Python writes to `CABLE Input`; applications read from `CABLE Output`.

Enumerate audio devices and show a clear error if the endpoint cannot be
found. Do not hardcode a device index because indexes can change. Prefer
exact-name matching and resolve the current index at runtime. If
multiple matches exist, ask the user to select one.

## 4. Protocol constants and parsing

Implement exactly:

``` python
import struct

UDP_HOST = "0.0.0.0"
UDP_PORT = 50005
SAMPLE_RATE = 44100
CHANNELS = 1
BITS_PER_SAMPLE = 16
SAMPLES_PER_PACKET = 512
PCM_PAYLOAD_BYTES = 1024
HEADER_BYTES = 24
DATAGRAM_BYTES = 1048
MAGIC = b"WFM1"
VERSION = 1

HEADER_STRUCT = struct.Struct(">4sBBHIIHHHHH")
assert HEADER_STRUCT.size == 24
```

Fields:
`magic, version, flags, header_length, sequence, sample_rate, channels, bits_per_sample, samples_per_packet, reserved`.

Reject incorrect datagram size or any invalid field before decoding PCM.
Count malformed packets; malformed input must not crash the process.

Decode PCM as:

``` python
samples = np.frombuffer(payload, dtype="<i2")
```

This is signed 16-bit little-endian PCM. Do not use native-endian
`int16` without explicitly specifying byte order. The output callback
may need a two-dimensional `(frames, 1)` array for mono.

## 5. UDP receive loop

-   Bind an IPv4 UDP socket to `0.0.0.0:50005`.
-   Set finite timeout (e.g. 100--250 ms) so shutdown and diagnostics
    can be checked.
-   Use a receive buffer larger than the expected datagram (e.g. 2,048
    bytes).
-   Treat every datagram as untrusted.
-   Record source IP/port.
-   Optionally lock to the first valid sender until user reset; reject
    other senders while locked.
-   Do not assume `recvfrom` means a packet is valid.
-   Avoid expensive processing or console output per packet.
-   Catch `OSError`, distinguishing normal shutdown from unexpected
    socket errors.

UDP has no connection handshake. A listening receiver cannot prove the
Android app is receiving audio.

## 6. Sequence tracking, loss, duplicates and reordering

Sequence is unsigned 32-bit. Use wrap-aware serial arithmetic:

``` python
def seq_delta(a: int, b: int) -> int:
    # Return a-b interpreted as signed 32-bit serial arithmetic.
    return ((a - b + 2**31) & 0xFFFFFFFF) - 2**31
```

Maintain a bounded reorder/jitter buffer keyed by sequence number.

Required behaviour: - First valid packet establishes initial expected
sequence. - Buffer packets arriving ahead of expected sequence within
the reorder window. - Drop duplicates already played or already
buffered. - Allow a short reorder deadline before declaring a missing
packet lost. - When expected packet arrives, release it and any
now-contiguous buffered packets. - If deadline expires and expected data
is missing, emit 512 zero samples, increment loss counter, and advance
expected sequence. - Drop packets arriving after their sequence has
already played. - Bound buffer size and latency. - Handle sender
restart/sequence reset with deliberate resynchronization
(e.g. inactivity timeout or explicit reset). Do not confuse normal
32-bit wrap with restart.

Initial values: - Jitter target: 4 packets (\~46 ms). - Reorder window:
8 packets. - Startup prebuffer: 4 contiguous packets. - Maximum queued
audio: 20 packets (\~232 ms).

Packet deadlines use local monotonic receive time. Do not compare
sequence values to wall-clock time; version 1 contains no sender
timestamp.

## 7. Jitter buffer and playback architecture

Separate network reception from playback. Never perform blocking socket
operations in the `sounddevice` callback.

``` text
UDP socket thread
    |
    v
validate + sequence tracking
    |
    v
bounded reorder/jitter buffer
    |
    v
bounded PCM frame FIFO
    |
    v
sounddevice OutputStream callback
    |
    v
CABLE Input
```

Audio callback rules: - No printing, synchronous logging, socket
operations or disk I/O. - Avoid long blocking locks. - Avoid large
allocations and expensive transforms per callback. - Fill every
requested output frame. - If audio is unavailable, zero-fill and
increment underrun count. - If queued audio exceeds configured maximum,
discard stale audio and resynchronize.

`sounddevice` callback block size may differ from 512 frames. Use a PCM
ring buffer/FIFO that can split packets across callbacks and combine
packets for a callback.

### Startup

Wait until at least 4 contiguous packets are buffered before playback.
Provide a startup timeout and "Waiting for sender" status.

### Underrun

Copy available samples, zero-fill the remainder, increment the underrun
counter, and never block waiting for network input.

### Overrun / excessive latency

If queued audio exceeds 20 packets or configured latency: - Drop oldest
stale samples/packets until occupancy returns near target. - Count
overrun/resynchronization. - Prefer a brief discontinuity over seconds
of accumulating delay.

## 8. Sample-rate drift

Phone capture and Windows playback clocks are independent. Nominal
44,100 Hz does not guarantee identical physical clock rates.

-   Buffer occupancy slowly rising means sender effectively produces
    faster than output consumes.
-   Buffer occupancy slowly falling means sender effectively produces
    slower than output consumes.
-   Persistent mismatch eventually causes overrun or underrun despite a
    healthy network.

Version 1 must track occupancy, underruns and overruns, keep latency
bounded, and report persistent drift. Silence insertion and stale-audio
dropping handle short disturbances. A future version may add
high-quality adaptive resampling controlled by a slow occupancy feedback
loop. Do not silently change sample rate or packet interpretation.

## 9. sounddevice output

Open a mono output stream at 44,100 Hz using signed 16-bit PCM where
supported:

``` python
sd.OutputStream(
    device=selected_output_device,
    samplerate=44100,
    channels=1,
    dtype="int16",
    blocksize=0,
    callback=audio_callback,
)
```

The callback/FIFO must support arbitrary frame counts. If VB-CABLE does
not support 44.1 kHz mono int16 directly, inspect supported settings and
report the issue. Do not claim success or alter network protocol
silently. If necessary, add explicit output conversion/resampling while
keeping network PCM at 44.1 kHz.

Show selected endpoint name. Catch `sounddevice.PortAudioError` and
provide actionable diagnostics.

## 10. Windows 11 Firewall

Windows Defender Firewall may block inbound UDP even on the same Wi-Fi.

Create a narrowly scoped inbound rule for the Python executable or
receiver and UDP local port `50005`. Prefer the Private profile only. Do
not disable Windows Firewall globally.

Example elevated PowerShell; replace the executable path:

``` powershell
New-NetFirewallRule `
  -DisplayName "WiFiMic UDP Receiver" `
  -Direction Inbound `
  -Action Allow `
  -Protocol UDP `
  -LocalPort 50005 `
  -Program "C:\path\to\WiFiMic\.venv\Scripts\python.exe" `
  -Profile Private
```

Remove it when no longer needed:

``` powershell
Remove-NetFirewallRule -DisplayName "WiFiMic UDP Receiver"
```

Verify: - Active Wi-Fi network is classified Private when appropriate
for a trusted lab/home network. - Router/AP client isolation is
disabled. - Phone and laptop are on a reachable subnet/VLAN. - VPN
software is not filtering local traffic. - Receiver is listening on UDP
50005.

Do not expose the port through router forwarding or to the public
Internet.

## 11. Status and diagnostics

Show: - Listening / Waiting for sender / Buffering / Playing / Output
error / Stopped. - Bound address and port. - Sender IP/port. - Selected
VB-CABLE output device. - Valid packets, malformed packets, estimated
loss, duplicates, late packets, reordered packets. - Jitter-buffer
occupancy, playback underruns and overruns. - Last packet receive time.

Rate-limit console updates (e.g. once per second). Never print PCM
payloads.

## 12. Shutdown and recovery

On Ctrl+C or Stop: 1. Signal receiver thread to stop. 2. Close UDP
socket or let finite timeout exit receive loop. 3. Stop and close
`sounddevice` stream. 4. Join worker threads. 5. Release
queues/references. 6. Exit without hanging.

After sender inactivity, transition to "Waiting for sender", output
silence, and discard stale queued audio. If VB-CABLE disappears or
Windows changes devices, stop safely, report error, and allow device
reselection/reopen.

## 13. Test plan

### Protocol

-   [ ] Valid 24-byte header + 1,024-byte payload.
-   [ ] Invalid magic/version/flags/header length rejected.
-   [ ] Invalid audio format fields rejected.
-   [ ] Wrong datagram sizes rejected.
-   [ ] Positive and negative little-endian samples decode correctly.
-   [ ] Sequence wrap `0xFFFFFFFF` -\> `0` works.

### Network simulation

-   [ ] Lost packet produces silence after deadline.
-   [ ] Reordered packets play in order.
-   [ ] Duplicate packet plays once.
-   [ ] Delays do not create unbounded latency.
-   [ ] Malformed datagrams do not crash process.
-   [ ] Sender lock rejects another sender.

### Audio and Windows

-   [ ] Device selected by name, not stale index.
-   [ ] Mono 44.1 kHz playback works.
-   [ ] Callback handles arbitrary frame counts.
-   [ ] Underrun zero-fills without blocking.
-   [ ] Long run does not accumulate unbounded latency.
-   [ ] Windows apps see CABLE Output as microphone.
-   [ ] Firewall rule allows private-LAN UDP.
-   [ ] Ctrl+C exits cleanly.

## 14. Version 1 non-goals

No TCP fallback, cloud relay, Internet exposure, encryption,
multi-sender mixing, compression, GUI settings application, or adaptive
resampling is required for the first version.
