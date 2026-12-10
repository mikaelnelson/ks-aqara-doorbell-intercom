// SPDX-License-Identifier: Apache-2.0
package io.github.mikaelnelson.aqaradoorbell.talk;

import io.github.mikaelnelson.aqaradoorbell.Await;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class TalkTest {
    public static void main(String[] args) throws Exception {
        packetsMatchAbsent42();
        adtsHeader();
        downsamplerFilters();
        quietStartDropped();
        talkAgainstFakeDoorbell();
        refusedAndProbe();
        System.out.println("TalkTest passed");
    }

    /** The control packets, byte for byte as absent42's aqara-doorbell builds them, and its CRC's check value. */
    static void packetsMatchAbsent42() throws Exception {
        long session = 1765300000123L;
        check(hex(LanPacket.build(LanPacket.START_VOICE, session)), "feef0000080000019b0414557bf9cf");
        check(hex(LanPacket.build(LanPacket.STOP_VOICE, session)), "feef0100080000019b0414557bac5e");
        check(hex(LanPacket.build(LanPacket.HEARTBEAT, session)), "feef0300080000019b0414557b077c");
        check(hex(LanPacket.build(LanPacket.ACK, 0)), "feef02000100dc70");
        check(hex(LanPacket.build(LanPacket.ACK, 1)), "feef02000101cdf9");
        byte[] nine = "123456789".getBytes(StandardCharsets.US_ASCII);
        check(LanPacket.crc16(nine, 0, nine.length), 0x906E);
        // Reading back: two packets in one read, and a broken checksum refused.
        byte[] two = concat(LanPacket.build(LanPacket.ACK, 0), LanPacket.build(LanPacket.HEARTBEAT, session));
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(two));
        LanPacket first = LanPacket.read(in), second = LanPacket.read(in);
        check(first.type + " " + first.value + " " + second.type + " " + second.value, "2 0 3 " + session);
        byte[] broken = LanPacket.build(LanPacket.ACK, 0);
        broken[5] = 1;
        try {
            LanPacket.read(new DataInputStream(new ByteArrayInputStream(broken)));
            throw new AssertionError("a bad checksum was accepted");
        } catch (java.io.IOException expected) {
            // Good.
        }
    }

    /** ADTS for AAC-LC 16 kHz mono, as ffmpeg writes it: profile LC, rate index 8, one channel, the frame's length. */
    static void adtsHeader() {
        byte[] frame = AacEncoder.adts(new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9, 10}, 0, 10);
        check(hex(java.util.Arrays.copyOf(frame, 7)), "fff16040023ffc");
        check(frame.length, 17);
        check(frame[16], (byte) 10);
    }

    /** 48 or 16 kHz to 8 kHz: 1 kHz speech passes almost unchanged, 6 kHz (would alias to 2 kHz) is strongly cut. 8 kHz passes through. */
    static void downsamplerFilters() {
        for (int rate : new int[] {48000, 16000}) {
            check(peakAfter(rate, 1000) > 9000, true);
            check(peakAfter(rate, 6000) < 1500, true);
        }
        check(peakAfter(8000, 1000) > 9900, true);
        try {
            new Downsampler(44100, 8000);
            throw new AssertionError("44.1 kHz is not a multiple of 8 kHz");
        } catch (IllegalArgumentException expected) {
            // Good.
        }
    }

    private static int peakAfter(int rate, int frequency) {
        Downsampler d = new Downsampler(rate, 8000);
        short[] in = new short[rate], out = new short[8000];
        for (int i = 0; i < in.length; i++) in[i] = (short) (10000 * Math.sin(2 * Math.PI * frequency * i / rate));
        int n = d.process(in, in.length, out, 0);
        check(n, 8000);
        int peak = 0;
        for (int i = 1000; i < n; i++) peak = Math.max(peak, Math.abs(out[i]));
        return peak;
    }

    /** Setup backlog: leading silence goes down to the cushion, the first sound and everything after it stays. */
    static void quietStartDropped() {
        TalkQueue q = new TalkQueue(100, 1000);
        q.write(filled(300, (short) 50), 300);  // quiet
        q.write(filled(200, (short) -2000), 200);  // "hello"
        q.dropQuietStart(1000);
        short[] out = new short[200];
        q.next(out, 200);
        check(out[0], (short) -2000);
        check(out[199], (short) -2000);

        q = new TalkQueue(100, 1000);
        q.write(filled(300, (short) 50), 300);  // only quiet: kept down to the cushion
        q.dropQuietStart(1000);
        q.next(out, 100);
        check(out[0], (short) 50);
        q.next(out, 1);
        check(out[0], (short) 0);  // ran dry: nothing more was kept

        q = new TalkQueue(100, 1000);
        q.write(filled(300, (short) 3000), 300);  // someone already speaks: nothing goes
        q.dropQuietStart(1000);
        q.next(out, 200);
        q.next(out, 100);
        check(out[0], (short) 3000);
    }

    /**
     * The talk session against a fake doorbell: START_VOICE with the session time, ACK 0, then AAC in RTP to the audio
     * port, paced at one frame each 64 ms, carrying the microphone's audio once it has some; STOP_VOICE on stop.
     */
    static void talkAgainstFakeDoorbell() throws Exception {
        try (ServerSocket control = new ServerSocket(0); DatagramSocket audio = new DatagramSocket(0, InetAddress.getLoopbackAddress())) {
            List<LanPacket> received = new CopyOnWriteArrayList<>();
            Thread doorbell = new Thread(() -> fakeControl(control, 0, received));
            doorbell.start();
            List<byte[]> packets = new CopyOnWriteArrayList<>();
            Thread listener = new Thread(() -> {
                byte[] buffer = new byte[2048];
                try {
                    while (true) {
                        DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                        audio.receive(packet);
                        packets.add(java.util.Arrays.copyOf(packet.getData(), packet.getLength()));
                    }
                } catch (Exception closed) {
                    // The test ends.
                }
            });
            listener.setDaemon(true);
            listener.start();
            List<String> states = new CopyOnWriteArrayList<>();
            List<short[]> encoded = new CopyOnWriteArrayList<>();
            AqaraTalk talk = new AqaraTalk("127.0.0.1", control.getLocalPort(), audio.getLocalPort(), () -> fakeEncoder(encoded), states::add).boost(false);  // exact samples through; the gain has its own test
            check(talk.rate(), 16000);
            talk.start();
            Await.until(() -> states.contains("open") && packets.size() >= 3, 5000, "the talk session open and sending");
            check(encoded.get(0)[0], (short) 0);  // silence until the microphone has something
            long sending = System.nanoTime();
            int before = packets.size();
            talk.write(filled(4096, (short) 4000), 4096);  // 256 ms of "speech"
            Await.until(() -> encoded.stream().anyMatch(f -> f[0] == 4000) && packets.size() >= before + 10, 5000, "the speech sent");
            double seconds = (System.nanoTime() - sending) / 1e9;
            int sent = packets.size() - before;
            check(sent <= seconds * 1000 / 64 + 3, true);  // paced, not sent in a burst
            byte[] first = packets.get(0);
            check(first[0] & 0xFF, 0x80);
            check(first[1] & 0x7F, 97);
            check(first[12] & 0xFF, 0xFF);  // an ADTS frame follows the RTP header
            int s0 = ((first[2] & 0xFF) << 8) | (first[3] & 0xFF), s1 = ((packets.get(1)[2] & 0xFF) << 8) | (packets.get(1)[3] & 0xFF);
            check(s1, (s0 + 1) & 0xFFFF);
            check((uint(packets.get(1), 4) - uint(first, 4)) & 0xFFFFFFFFL, 1024L);
            check(uint(first, 8), uint(packets.get(1), 8));  // one SSRC
            talk.stop();
            control.close();
            doorbell.join(3000);
            check(received.get(0).type, LanPacket.START_VOICE);
            check(Math.abs(received.get(0).value - System.currentTimeMillis()) < 60_000, true);
            check(received.get(received.size() - 1).type, LanPacket.STOP_VOICE);
            check(received.get(received.size() - 1).value, received.get(0).value);
        }
    }

    /** A doorbell that answers 1 (busy) is a refusal; the Check button's probe opens and closes without audio. */
    static void refusedAndProbe() throws Exception {
        try (ServerSocket control = new ServerSocket(0)) {
            Thread doorbell = new Thread(() -> fakeControl(control, 1, new CopyOnWriteArrayList<>()));
            doorbell.start();
            List<String> states = new CopyOnWriteArrayList<>();
            AqaraTalk talk = new AqaraTalk("127.0.0.1", control.getLocalPort(), 9, () -> fakeEncoder(new CopyOnWriteArrayList<>()), states::add);
            talk.start();
            Await.until(() -> states.stream().anyMatch(s -> s.startsWith("talk refused")), 5000, "the refusal");
            talk.stop();
            control.close();
            doorbell.join(3000);
        }
        try (ServerSocket control = new ServerSocket(0)) {
            List<LanPacket> received = new CopyOnWriteArrayList<>();
            Thread doorbell = new Thread(() -> fakeControl(control, 0, received));
            doorbell.start();
            check(AqaraTalk.probe("127.0.0.1", control.getLocalPort()), null);
            doorbell.join(3000);
            check(received.size(), 2);
            check(received.get(0).type + " " + received.get(1).type, LanPacket.START_VOICE + " " + LanPacket.STOP_VOICE);
        }
        try (ServerSocket control = new ServerSocket(0)) {
            Thread doorbell = new Thread(() -> fakeControl(control, 1, new CopyOnWriteArrayList<>()));
            doorbell.start();
            check(AqaraTalk.probe("127.0.0.1", control.getLocalPort()), "refused: ACK 1");
            doorbell.join(3000);
        }
        int closed;
        try (ServerSocket probe = new ServerSocket(0)) {
            closed = probe.getLocalPort();
        }
        check(AqaraTalk.probe("127.0.0.1", closed).contains("ConnectException"), true);
    }

    /** The doorbell's control port: answers START_VOICE with ack, every HEARTBEAT with 0, until STOP_VOICE or close. */
    static void fakeControl(ServerSocket server, int ack, List<LanPacket> received) {
        try (Socket socket = server.accept()) {
            DataInputStream in = new DataInputStream(socket.getInputStream());
            OutputStream out = socket.getOutputStream();
            while (true) {
                LanPacket packet = LanPacket.read(in);
                received.add(packet);
                if (packet.type == LanPacket.START_VOICE) out.write(LanPacket.build(LanPacket.ACK, ack));
                if (packet.type == LanPacket.HEARTBEAT) out.write(LanPacket.build(LanPacket.ACK, 0));
                if (packet.type == LanPacket.STOP_VOICE) return;
            }
        } catch (Exception closed) {
            // The client went away.
        }
    }

    /** An encoder that answers each frame at once with a small ADTS frame, noting the samples it was given. */
    static AacEncoder fakeEncoder(List<short[]> encoded) {
        return new AacEncoder() {
            @Override public void encode(short[] pcm, List<byte[]> out) {
                encoded.add(pcm.clone());
                out.add(AacEncoder.adts(new byte[] {(byte) (pcm[0] >> 8), (byte) pcm[0]}, 0, 2));
            }

            @Override public void release() {}
        };
    }

    /** A minimal RTSP server describing sdp; it records the requests and any interleaved packets it receives. */
    public static void fakeRtsp(ServerSocket server, String sdp, List<String> requests, List<byte[]> packets) {
        try (Socket socket = server.accept()) {
            InputStream raw = socket.getInputStream();
            DataInputStream in = new DataInputStream(raw);
            OutputStream out = socket.getOutputStream();
            while (true) {
                int first = in.read();
                if (first < 0) return;
                if (first == '$') {
                    in.readUnsignedByte();
                    byte[] packet = new byte[in.readUnsignedShort()];
                    in.readFully(packet);
                    packets.add(packet);
                    continue;
                }
                StringBuilder request = new StringBuilder().append((char) first);
                while (!request.toString().endsWith("\r\n\r\n")) request.append((char) in.read());
                String text = request.toString();
                requests.add(text);
                String cseq = text.replaceAll("(?s).*CSeq: (\\d+).*", "$1");
                String method = text.substring(0, text.indexOf(' '));
                String extra = "";
                String body = "";
                if (method.equals("DESCRIBE")) {
                    body = sdp;
                    extra = "Content-Type: application/sdp\r\nContent-Length: " + body.length() + "\r\n";
                } else if (method.equals("SETUP")) {
                    extra = "Session: 12AB;timeout=30\r\nTransport: RTP/AVP/TCP;unicast;interleaved=0-1\r\n";
                }
                out.write(("RTSP/1.0 200 OK\r\nCSeq: " + cseq + "\r\n" + extra + "\r\n" + body).getBytes(StandardCharsets.UTF_8));
                if (method.equals("TEARDOWN")) return;
            }
        } catch (Exception closed) {
            // The client went away.
        }
    }

    private static long uint(byte[] b, int at) {
        return ((b[at] & 0xFFL) << 24) | ((b[at + 1] & 0xFFL) << 16) | ((b[at + 2] & 0xFFL) << 8) | (b[at + 3] & 0xFFL);
    }

    private static String hex(byte[] data) {
        StringBuilder hex = new StringBuilder();
        for (byte b : data) hex.append(String.format("%02x", b & 0xFF));
        return hex.toString();
    }

    private static byte[] concat(byte[]... parts) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        for (byte[] part : parts) out.write(part, 0, part.length);
        return out.toByteArray();
    }

    private static short[] filled(int count, short value) {
        short[] samples = new short[count];
        java.util.Arrays.fill(samples, value);
        return samples;
    }

    private static void check(Object actual, Object expected) {
        if (expected == null ? actual != null : !expected.equals(actual)) throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
    }
}
