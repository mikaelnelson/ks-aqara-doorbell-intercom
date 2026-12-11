// SPDX-License-Identifier: Apache-2.0
package io.github.mikaelnelson.aqaradoorbell.talk;

import io.github.mikaelnelson.aqaradoorbell.media.Threads;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Talking to an Aqara doorbell on the local network, the way the Aqara Home app does over RTSP LAN Preview: a voice
 * session on TCP 54324 (START_VOICE, answered with ACK 0, then a HEARTBEAT every 5 s, and STOP_VOICE at the end),
 * and the voice itself as AAC-LC 16 kHz mono in RTP (payload type 97, one ADTS frame a packet) to UDP 54323. The
 * doorbell takes one voice session at a time. Opened when the microphone turns on; it sends silence while the
 * microphone has nothing, so the doorbell's playout keeps its pace.
 */
public final class AqaraTalk implements TalkChannel {
    public interface Listener {
        /** "connecting", "open", "talk refused: ...", "talk failed: ..." or "talk ended: ...". */
        void onTalkState(String state);
    }

    /** Makes an encoder for one session. */
    public interface Encoders {
        AacEncoder open() throws IOException;
    }

    static final int PAYLOAD_TYPE = 97;
    static final long HEARTBEAT_MILLIS = 5_000;
    /** No answer from the doorbell for this long, heartbeats included: the session is gone. */
    static final long SILENT_MILLIS = 16_000;
    static final int CONNECT_MILLIS = 3_000;
    static final long FRAME_NANOS = AacEncoder.FRAME_SAMPLES * 1_000_000_000L / AacEncoder.RATE;  // 64 ms

    private final String host;
    private final int controlPort, audioPort;
    private final Encoders encoders;
    private final Listener listener;
    // 128 ms of cushion before the voice flows, and never more than half a second waiting.
    // One frame of cushion, and at most 0.3 s kept: whatever waits here is delay the visitor hears.
    private final TalkQueue queue = new TalkQueue(AacEncoder.FRAME_SAMPLES, AacEncoder.RATE * 3 / 10);
    private final VoiceGain voiceGain = new VoiceGain();
    private volatile boolean boost = true;
    private final long session = System.currentTimeMillis();
    private final int ssrc = ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
    private volatile boolean running;
    private volatile long heardAt;  // nanoTime in ms of the doorbell's last packet
    private volatile int packetsSent;
    private Thread thread;  // guarded by this
    private Socket control;  // guarded by this
    private DatagramSocket audio;  // guarded by this

    /** Automatic gain on the voice (on unless turned off): the doorbell plays it as loud as it arrives. */
    public AqaraTalk boost(boolean on) {
        boost = on;
        return this;
    }

    public AqaraTalk(String host, int controlPort, int audioPort, Encoders encoders, Listener listener) {
        this.host = host;
        this.controlPort = controlPort;
        this.audioPort = audioPort;
        this.encoders = encoders;
        this.listener = listener;
    }

    @Override public synchronized void start() {
        if (thread != null) return;
        running = true;
        thread = Threads.start("aqara-talk", this::run);
    }

    @Override public void stop() {
        Thread t;
        Socket c;
        DatagramSocket a;
        synchronized (this) {
            boolean wasRunning = running;
            running = false;
            t = thread;
            c = control;
            a = audio;
            control = null;
            audio = null;
            if (wasRunning && c != null) {
                try {
                    // Gives the doorbell's speaker back at once, rather than when the session times out.
                    OutputStream out = c.getOutputStream();
                    out.write(LanPacket.build(LanPacket.STOP_VOICE, session));
                    out.flush();
                } catch (IOException gone) {
                    // Closing anyway.
                }
            }
        }
        close(c);
        if (a != null) a.close();
        if (t != null && t != Thread.currentThread()) {
            t.interrupt();
            try {
                t.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override public void write(short[] samples, int count) {
        queue.write(samples, count);
    }

    @Override public void clear() {
        queue.clear();
    }

    @Override public int rate() {
        return AacEncoder.RATE;
    }

    /** RTP packets sent so far, for the log and tests. */
    public int packetsSent() {
        return packetsSent;
    }

    private void run() {
        listener.onTalkState("connecting");
        Socket socket = new Socket();
        AacEncoder encoder = null;
        String ended = null;
        try {
            socket.setTcpNoDelay(true);
            socket.connect(new InetSocketAddress(host, controlPort), CONNECT_MILLIS);
            socket.setSoTimeout(CONNECT_MILLIS);
            synchronized (this) {
                if (!running) return;
                control = socket;
            }
            OutputStream out = socket.getOutputStream();
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream(), 256));
            out.write(LanPacket.build(LanPacket.START_VOICE, session));
            out.flush();
            LanPacket answer = LanPacket.read(in);
            if (answer.type != LanPacket.ACK || answer.value != 0) {
                listener.onTalkState("talk refused: the doorbell answered " + LanPacket.name(answer.type) + " " + answer.value);
                return;
            }
            heardAt = now();
            encoder = encoders.open();
            DatagramSocket udp = new DatagramSocket();
            udp.connect(new InetSocketAddress(host, audioPort));
            synchronized (this) {
                if (!running) {
                    udp.close();
                    return;
                }
                audio = udp;
            }
            socket.setSoTimeout(0);
            Threads.start("aqara-talk-acks", () -> readAcks(in));
            queue.dropQuietStart(500);
            listener.onTalkState("open");
            ended = send(out, udp, encoder);
        } catch (Exception | LinkageError error) {
            if (running) listener.onTalkState("talk failed: " + error);
            return;
        } finally {
            final AacEncoder used = encoder;
            if (used != null) Threads.quietly("talk: encoder release", used::release);
            DatagramSocket udp;
            synchronized (this) {
                if (control == socket) control = null;
                udp = audio;
                audio = null;
            }
            close(socket);
            if (udp != null) udp.close();
        }
        if (running && ended != null) listener.onTalkState(ended);
    }

    /** Paces one AAC frame every 64 ms and a heartbeat every 5 s; returns why the session ended, or null for stop(). */
    private String send(OutputStream out, DatagramSocket udp, AacEncoder encoder) throws IOException {
        short[] frame = new short[AacEncoder.FRAME_SAMPLES];
        List<byte[]> ready = new ArrayList<>();
        byte[] packet = new byte[12 + 2048];
        int sequence = ThreadLocalRandom.current().nextInt(0x10000);
        long timestamp = ThreadLocalRandom.current().nextInt() & 0xFFFFFFFFL;
        long next = System.nanoTime();
        long heartbeatAt = now() + HEARTBEAT_MILLIS;
        while (running) {
            long wait = next - System.nanoTime();
            if (wait > 0) {
                try {
                    Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
                } catch (InterruptedException stopped) {
                    return null;
                }
            } else if (-wait > 4 * FRAME_NANOS) {
                next = System.nanoTime();  // held up (the device slept): no burst to catch up
            }
            next += FRAME_NANOS;
            if (!running) return null;
            long now = now();
            if (now - heardAt > SILENT_MILLIS) return "talk failed: the doorbell stopped answering";
            if (now >= heartbeatAt) {
                out.write(LanPacket.build(LanPacket.HEARTBEAT, session));
                out.flush();
                heartbeatAt = now + HEARTBEAT_MILLIS;
            }
            queue.next(frame, frame.length);
            if (boost) voiceGain.apply(frame, frame.length);
            ready.clear();
            encoder.encode(frame, ready);
            for (byte[] aac : ready) {
                if (aac.length > packet.length - 12) continue;  // never so large at 32 kbit/s
                packet[0] = (byte) 0x80;
                packet[1] = (byte) PAYLOAD_TYPE;
                packet[2] = (byte) (sequence >> 8);
                packet[3] = (byte) sequence;
                for (int i = 0; i < 4; i++) packet[4 + i] = (byte) (timestamp >>> (24 - 8 * i));
                for (int i = 0; i < 4; i++) packet[8 + i] = (byte) (ssrc >>> (24 - 8 * i));
                System.arraycopy(aac, 0, packet, 12, aac.length);
                udp.send(new DatagramPacket(packet, 12 + aac.length));
                packetsSent++;
                sequence = (sequence + 1) & 0xFFFF;
                timestamp = (timestamp + AacEncoder.FRAME_SAMPLES) & 0xFFFFFFFFL;
            }
        }
        return null;
    }

    /** The doorbell's answers to the heartbeats; a closed connection ends the session. */
    private void readAcks(DataInputStream in) {
        try {
            while (running) {
                LanPacket packet = LanPacket.read(in);
                if (packet.type == LanPacket.ACK && packet.value == 0) heardAt = now();
            }
        } catch (IOException closed) {
            // Reported below.
        } finally {
            // However the reading ended, the sender reports it on its next frame.
            if (running) heardAt = Long.MIN_VALUE / 2;
        }
    }

    /**
     * For the Check button: opens a voice session and closes it again at once, sending no audio. Null when the
     * doorbell accepted it, else why not.
     */
    public static String probe(String host, int controlPort) {
        long session = System.currentTimeMillis();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, controlPort), CONNECT_MILLIS);
            socket.setSoTimeout(CONNECT_MILLIS);
            OutputStream out = socket.getOutputStream();
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream(), 256));
            out.write(LanPacket.build(LanPacket.START_VOICE, session));
            out.flush();
            LanPacket answer = LanPacket.read(in);
            try {
                out.write(LanPacket.build(LanPacket.STOP_VOICE, session));
                out.flush();
            } catch (IOException ignored) {
                // The answer is what counts.
            }
            if (answer.type != LanPacket.ACK || answer.value != 0) return "refused: " + LanPacket.name(answer.type) + " " + answer.value;
            return null;
        } catch (IOException error) {
            return String.valueOf(error);
        }
    }

    private static long now() {
        return System.nanoTime() / 1_000_000;
    }

    private static void close(Socket socket) {
        if (socket == null) return;
        try {
            socket.close();
        } catch (IOException ignored) {
            // Gone.
        }
    }
}
