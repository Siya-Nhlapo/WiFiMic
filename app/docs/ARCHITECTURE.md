# WiFiMic --- System Architecture

**Status:** Baseline technical contract\
**Android package:** `com.example.wifimic` · **Device:** OPPO CPH2629\
**PC:** Windows 11 · **Transport:** UDP/IPv4 · **Default port:** `50005`

## 1. Purpose

WiFiMic turns an Android phone into a live microphone source for Windows
applications. Android captures microphone audio, serializes it into a
defined PCM format, packetizes it, and sends it over local Wi-Fi. A
Python receiver validates and reorders packets, buffers short network
variations, and writes audio to the VB-CABLE playback endpoint
(`CABLE Input`). Windows applications select the corresponding recording
endpoint (`CABLE Output`) as their microphone.

Version 1 is a local-network prototype. It does not define encryption,
authentication, multi-client mixing, compression, cloud relay, or
Internet streaming.

## 2. End-to-end data flow

``` text
OPPO CPH2629
  Physical microphone
       |
       v
  Android AudioRecord
  VOICE_COMMUNICATION
  PCM16 mono, 44,100 Hz
       |
       v
  Capture + packetization
  512 samples / packet
       |
       v
  WiFiMic UDP encoder
  24-byte header + 1,024-byte PCM
       |
       v
  DatagramSocket -> local Wi-Fi -> Windows IPv4:50005
       |
       v
Windows Python receiver
  validation -> sequence tracking -> jitter buffer
       |
       v
  PCM frame FIFO -> sounddevice OutputStream
       |
       v
  VB-CABLE CABLE Input
       |
       v
  VB-CABLE CABLE Output
       |
       +--> Zoom / Discord / OBS / other applications
```

**VB-CABLE naming:** Python writes to the playback/output endpoint named
**CABLE Input**. Consumer applications read from the recording/input
endpoint named **CABLE Output**.

## 3. Audio format contract

All values are normative. Android and Windows must use exactly these
values.

  Property                  Required value
  ------------------------- ----------------------------------------
  Sample rate               `44100` samples/second
  Sample representation     Signed integer PCM
  Bit depth                 16 bits / 2 bytes/sample
  Channels                  1 (mono)
  PCM byte order            Little-endian
  Samples per packet        `512`
  PCM payload               `512 * 2 = 1024` bytes
  Packet duration           `512 / 44100` = \~11.61 ms
  Packet rate               `44100 / 512` = \~86.13 packets/second
  Raw audio bitrate         `44100 * 16` = 705,600 bit/s
  PCM throughput            88,200 bytes/second
  Header                    24 bytes
  UDP application payload   1,048 bytes
  UDP port                  `50005`

The 1,048-byte application payload stays below a conservative 1,200-byte
UDP payload target and avoids IP fragmentation on ordinary networks.

Each PCM sample is a signed 16-bit integer in `-32768..32767`. Serialize
the low byte first, then the high byte. Do not send floating-point
samples, WAV headers, or native-endian data without explicit conversion.

For normalized float conversion, if ever required:

``` text
sampleInt16 = clamp(round(sampleFloat * 32767), -32768, 32767)
```

The initial Android path should capture directly into a `ShortArray` and
serialize each `Short` explicitly as little-endian.

## 4. WiFiMic UDP protocol version 1

Each UDP datagram contains exactly one fixed header followed by one PCM
payload.

### 4.1 Header layout

All multibyte header integers are **unsigned big-endian (network byte
order)**. PCM samples are **little-endian**.

    Offset   Size Field            Required value / meaning
  -------- ------ ---------------- ----------------------------------------------
         0      4 Magic            ASCII `WFM1` (`57 46 4D 31` hex)
         4      1 Version          `1`
         5      1 Flags            `0`; other values rejected
         6      2 Header length    `24`
         8      4 Sequence         Unsigned 32-bit packet counter, modulo 2\^32
        12      4 Sample rate      `44100`
        16      2 Channels         `1`
        18      2 Bits/sample      `16`
        20      2 Samples/packet   `512`
        22      2 Reserved         `0`
        24   1024 PCM payload      512 signed little-endian int16 samples

Header size is exactly 24 bytes. Datagram size is exactly 1,048 bytes.
Do not add JSON, delimiters, WAV metadata, or variable-length prefixes.

### 4.2 Sequence number

-   First packet may use sequence `0`.
-   Increment by one for every transmitted audio packet.
-   Wrap from `0xFFFFFFFF` to `0`.
-   Receiver uses modulo-2\^32 serial arithmetic, not ordinary signed
    comparisons.
-   Sequence numbers identify order, not wall-clock time.
-   Declare a packet lost only after its reorder deadline expires.
-   Never play duplicate packets twice.

### 4.3 Validation

Reject a datagram if: 1. Length is not exactly `1048`. 2. Magic is not
`WFM1`. 3. Version is not `1`. 4. Flags are not `0`. 5. Header length is
not `24`. 6. Sample rate, channel count, bit depth, or
samples-per-packet differ from the contract. 7. Reserved field is
nonzero.

Count rejected packets. Malformed network input must not crash the
receiver.

### 4.4 Example header

``` text
57 46 4D 31   # WFM1
01            # version
00            # flags
00 18         # header length = 24
00 00 00 2A   # sequence = 42
00 00 AC 44   # 44100 Hz
00 01         # mono
00 10         # 16 bits
02 00         # 512 samples
00 00         # reserved
...           # 1024 bytes PCM, little-endian int16
```

## 5. Timing, jitter and latency

A packet represents \~11.61 ms. The sender transmits immediately after
collecting 512 samples; it must not wait to accumulate multiple packets.

Initial receiver tuning values:

  ------------------------------------------------------------------------
  Setting                              Initial value Meaning
  --------------------- ---------------------------- ---------------------
  Packet duration                           11.61 ms Fixed

  Jitter target                  4 packets (\~46 ms) Tune on real Wi-Fi

  Reorder window                           8 packets Bounded

  Startup prebuffer             4 contiguous packets Before playback

  Maximum queued audio         20 packets (\~232 ms) Drop stale audio
                                                     beyond this

  Missing packet policy             512 zero samples Only after deadline

  Late packet policy                            Drop Never play out of
                                                     order
  ------------------------------------------------------------------------

These are starting values, not guaranteed latency. Smaller buffers
reduce delay but increase crackling risk on unstable networks. Make
tuning values configurable on the receiver without changing the
protocol.

### Sample-rate drift

Android capture and Windows playback clocks are independent. Nominally
configuring both to 44,100 Hz does not guarantee identical physical
clock rates. A FIFO can slowly fill or empty during long sessions.

Version 1 must track buffer occupancy, underruns and overruns; keep the
queue bounded; recover from short disturbances; and report sustained
drift. A future version may add a slow adaptive resampler. Do not
silently change sample rate or packet interpretation.

## 6. Network assumptions

-   Phone and PC must be reachable on the same LAN/Wi-Fi network.
-   Android sends to the Windows laptop's IPv4 address and UDP port
    `50005`.
-   Receiver binds to `0.0.0.0:50005` by default.
-   The sender must not assume the router gateway is the laptop.
-   Guest Wi-Fi/client isolation, VPNs, mobile-data routing, and VLAN
    separation may block peer traffic.
-   UDP has no handshake or delivery guarantee. Successful `send()` does
    not prove receipt or playback.

Receiver may lock to the first valid sender endpoint until reset. This
prevents unrelated LAN traffic being mixed into the stream, but is not
cryptographic authentication.

## 7. Security and privacy

Version 1 is unauthenticated and unencrypted. Anyone able to reach the
receiver may attempt to inject valid packets. Use only on a trusted
private network. Never expose UDP `50005` to the public Internet or
configure router port forwarding. A future authenticated protocol must
use established cryptography rather than an ad-hoc password field.

The Android UI must clearly indicate active microphone transmission and
provide a reliable Stop action. Do not record audio to disk.

## 8. Change control

These constants must match in Kotlin and Python:

``` text
UDP_PORT = 50005
SAMPLE_RATE = 44100
CHANNELS = 1
BITS_PER_SAMPLE = 16
BYTES_PER_SAMPLE = 2
SAMPLES_PER_PACKET = 512
PCM_PAYLOAD_BYTES = 1024
HEADER_BYTES = 24
DATAGRAM_BYTES = 1048
PROTOCOL_MAGIC = "WFM1"
PROTOCOL_VERSION = 1
```

Any change to these values or the header layout requires a protocol
version change and updates to both implementations and this document.
Keep constants centralized; do not scatter unexplained magic numbers.

## 9. Definition of done

-   Android emits valid 1,048-byte datagrams at \~86.13 packets/second.
-   Windows validates header and payload before decoding.
-   Receiver writes mono 44.1 kHz audio to `CABLE Input`.
-   Windows applications receive audio through `CABLE Output`.
-   Loss, duplicates, reordering, malformed packets, disconnects and
    output failures do not crash either app.
-   Android Stop releases microphone and socket promptly.
-   Diagnostics expose packet counts, loss estimates,
    late/duplicate/rejected packets, buffer occupancy and output
    underruns.
