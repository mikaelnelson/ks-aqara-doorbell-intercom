// SPDX-License-Identifier: Apache-2.0
package io.github.mikaelnelson.aqaradoorbell;

import io.github.mikaelnelson.aqaradoorbell.talk.TalkTest;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

public final class ConnectionCheckTest {
    /** The doorbell's description: H.264 video and AAC audio, as an RTSP LAN Preview stream offers them. */
    static final String SDP = "v=0\r\ns=ch2\r\nt=0 0\r\na=control:*\r\nm=video 0 RTP/AVP 96\r\na=rtpmap:96 H264/90000\r\na=control:track1\r\n"
        + "m=audio 0 RTP/AVP 97\r\na=rtpmap:97 MPEG4-GENERIC/16000\r\na=control:track2\r\n";

    public static void main(String[] args) throws Exception {
        ConnectionCheck.ringWaitMillis = 300;
        Texts english = Texts.of("English"), dutch = Texts.of("Nederlands");
        check(dutch.answer(), "Opnemen");

        int closed;
        try (ServerSocket probe = new ServerSocket(0)) {
            closed = probe.getLocalPort();
        }

        // The ring entity first: chosen, sent by Home Assistant, not unavailable.
        check(run(settings("127.0.0.1", closed, "ch2", ""), "off", PICTURE, PLAYS, TALKS, english), english.checkNoRingEntity());
        check(run(settings("127.0.0.1", closed, "ch2", RING), null, PICTURE, PLAYS, TALKS, english), english.checkRingEntityMissing(RING));
        check(run(settings("127.0.0.1", closed, "ch2", RING), "unavailable", PICTURE, PLAYS, TALKS, english), english.checkRingEntityUnavailable(RING));
        // A state that arrives while the check waits counts.
        String[] late = new String[1];
        new Thread(() -> {
            try {
                Thread.sleep(100);
            } catch (InterruptedException ignored) {
                // The test ends.
            }
            late[0] = "off";
        }).start();
        check(ConnectionCheck.run(settings("", closed, "ch2", RING), () -> late[0], PICTURE, PLAYS, TALKS, LOG, english).message, english.checkNotConfigured());

        // Then the doorbell's settings.
        check(run(settings("", closed, "ch2", RING), "off", PICTURE, PLAYS, TALKS, english), english.checkNotConfigured());
        Map<String, Object> custom = values("127.0.0.1", closed, "Custom URL", RING);
        custom.put("streamUrl", "http://127.0.0.1/ch1");
        check(ConnectionCheck.run(new AqaraPlugin.Settings(custom), () -> "off", PICTURE, PLAYS, TALKS, LOG, english).message, english.checkBadStreamUrl());

        // RTSP: a closed port is RTSP LAN Preview turned off; a name that does not resolve is an unreachable doorbell.
        check(run(settings("127.0.0.1", closed, "ch2", RING), "off", PICTURE, PLAYS, TALKS, english), english.checkNoVideo());
        check(run(settings("doorbell.invalid", closed, "ch2", RING), "off", PICTURE, PLAYS, TALKS, english), english.checkUnreachable("doorbell.invalid"));

        // A refused login.
        try (ServerSocket rtsp = new ServerSocket(0)) {
            Thread camera = new Thread(() -> refusing(rtsp));
            camera.start();
            check(run(settings("127.0.0.1", rtsp.getLocalPort(), "ch2", RING), "off", PICTURE, PLAYS, TALKS, english), english.checkLoginRefused());
            camera.join(3000);
        }

        // A device whose RTSP answer cannot be read still ends the check with a result.
        try (ServerSocket rtsp = new ServerSocket(0)) {
            Thread camera = new Thread(() -> {
                try (Socket socket = rtsp.accept()) {
                    socket.getInputStream().read(new byte[4096]);
                    socket.getOutputStream().write("RTSP/1.0 abc OK\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                    Thread.sleep(500);
                } catch (Exception gone) {
                    // The check hung up.
                }
            });
            camera.start();
            check(run(settings("127.0.0.1", rtsp.getLocalPort(), "ch2", RING), "off", PICTURE, PLAYS, TALKS, english), english.checkNoVideo());
            camera.join(3000);
        }

        // Everything works; the stream asked for is the one the Video setting names.
        List<String> requests = new CopyOnWriteArrayList<>();
        check(doorbell(SDP, "ch2", PICTURE, PLAYS, TALKS, requests, english), english.checkOk());
        check(requests.get(0).startsWith("OPTIONS rtsp://127.0.0.1:"), true);
        check(requests.get(0).contains("/ch2 RTSP/1.0"), true);
        check(doorbell(SDP, "ch3", PICTURE, PLAYS, TALKS, requests, english), english.checkOk());
        check(requests.get(0).contains("/ch3 RTSP/1.0"), true);
        // No video track, no picture, a picture this device cannot play, a refused talk session.
        check(doorbell("v=0\r\ns=x\r\nt=0 0\r\nm=audio 0 RTP/AVP 97\r\na=rtpmap:97 MPEG4-GENERIC/16000\r\n", "ch2", PICTURE, PLAYS, TALKS, requests, english), english.checkNoVideo());
        check(doorbell(SDP, "ch2", NO_PICTURE, PLAYS, TALKS, requests, english), english.checkNoPicture());
        List<String> decoded = new CopyOnWriteArrayList<>();
        check(doorbell(SDP, "ch1", PICTURE, player(false, null, decoded), TALKS, requests, english), english.checkMainTooLarge("2560x1920"));
        check(doorbell(SDP, "ch2", PICTURE, player(false, null, decoded), TALKS, requests, english), english.checkVideoTooLarge("2560x1920"));
        check(decoded.isEmpty(), true);  // the decoder said so itself: no test decode
        check(doorbell(SDP, "ch1", PICTURE, player(null, false, decoded), TALKS, requests, english), english.checkMainTooLarge("2560x1920"));
        check(decoded.size(), 1);
        check(doorbell(SDP, "ch1", PICTURE, player(null, null, decoded), TALKS, requests, english), english.checkOk());
        check(doorbell(SDP, "ch2", PICTURE, PLAYS, () -> "refused: ACK 1", requests, english), english.checkNoTalk());

        // A server that asks for Basic authentication gets it.
        try (ServerSocket rtsp = new ServerSocket(0)) {
            List<String> seen = new CopyOnWriteArrayList<>();
            Thread camera = new Thread(() -> basic(rtsp, seen));
            camera.start();
            check(run(settings("127.0.0.1", rtsp.getLocalPort(), "ch2", RING), "off", PICTURE, PLAYS, TALKS, english), english.checkOk());
            camera.join(3000);
            check(seen.stream().anyMatch(r -> r.startsWith("DESCRIBE") && r.contains("Authorization: Basic dXNlcjpzZWNyZXQ=")), true);
        }

        // A device without a screen checks the ring entity only.
        AqaraPlugin.Settings dot = settings("", closed, "ch2", RING);
        ConnectionCheck.Result headless = ConnectionCheck.runRing(dot, () -> "off", english);
        check(headless.ok + " " + headless.message, "true " + english.checkOkHeadless());
        check(ConnectionCheck.runRing(settings("", closed, "ch2", ""), () -> "off", english).message, english.checkNoRingEntity());
        check(ConnectionCheck.runRing(dot, () -> "unavailable", english).message, english.checkRingEntityUnavailable(RING));

        // The words fit any device, not only a wall panel.
        for (Texts texts : new Texts[] {english, dutch}) {
            for (String text : new String[] {texts.checkMainTooLarge("1x1"), texts.checkVideoTooLarge("1x1"), texts.videoNotShown()}) {
                check(text.toLowerCase(java.util.Locale.ROOT).contains("panel") || text.toLowerCase(java.util.Locale.ROOT).contains("paneel"), false);
            }
        }
        System.out.println("ConnectionCheckTest passed");
    }

    private static final String RING = "binary_sensor.front_door_pressed";
    private static final ConnectionCheck.Player PLAYS = player(true, true, new CopyOnWriteArrayList<>());
    private static final ConnectionCheck.Talk TALKS = () -> null;
    private static final ConnectionCheck.Log LOG = line -> {};
    /** A keyframe: SPS (2560x1920), PPS and a slice. */
    private static final byte[] KEYFRAME = concat(new byte[] {0, 0, 0, 1}, java.util.Base64.getDecoder().decode("Z2QAM6wVFKAoAPGQ"),
        new byte[] {0, 0, 0, 1, 0x68, (byte) 0xEE, 0x3C, (byte) 0xB0}, new byte[] {0, 0, 0, 1, 0x65, (byte) 0x88, (byte) 0x84});
    private static final ConnectionCheck.Streams PICTURE = streams(true), NO_PICTURE = streams(false);

    private static Map<String, Object> values(String host, int port, String stream, String ring) {
        Map<String, Object> values = new HashMap<>();
        values.put("host", host);
        values.put("username", "user");
        values.put("password", "secret");
        values.put("rtspPort", String.valueOf(port));
        values.put("stream", stream);
        values.put("ringEntity", ring);
        return values;
    }

    private static AqaraPlugin.Settings settings(String host, int port, String stream, String ring) {
        return new AqaraPlugin.Settings(values(host, port, stream, ring));
    }

    private static String run(AqaraPlugin.Settings s, String ringState, ConnectionCheck.Streams streams, ConnectionCheck.Player player, ConnectionCheck.Talk talk, Texts texts) {
        return ConnectionCheck.run(s, () -> ringState, streams, player, talk, LOG, texts).message;
    }

    /** Runs the check against a fake RTSP server describing sdp; requests gets what it was asked. */
    private static String doorbell(String sdp, String stream, ConnectionCheck.Streams streams, ConnectionCheck.Player player, ConnectionCheck.Talk talk,
                                   List<String> requests, Texts texts) throws Exception {
        requests.clear();
        try (ServerSocket rtsp = new ServerSocket(0)) {
            Thread camera = new Thread(() -> TalkTest.fakeRtsp(rtsp, sdp, requests, new CopyOnWriteArrayList<>()));
            camera.start();
            String message = run(settings("127.0.0.1", rtsp.getLocalPort(), stream, RING), "off", streams, player, talk, texts);
            camera.join(3000);
            return message;
        }
    }

    /** An RTSP server that refuses every login. */
    private static void refusing(ServerSocket server) {
        try (Socket socket = server.accept()) {
            InputStream in = socket.getInputStream();
            for (int i = 0; i < 3; i++) {
                String request = readRequest(in);
                if (request == null) return;
                String cseq = request.replaceAll("(?s).*CSeq: (\\d+).*", "$1");
                socket.getOutputStream().write(("RTSP/1.0 401 Unauthorized\r\nCSeq: " + cseq + "\r\nWWW-Authenticate: Digest realm=\"LIVE555\", nonce=\"n1\"\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            }
        } catch (Exception gone) {
            // The client hung up.
        }
    }

    /** An RTSP server that only answers requests with the right Basic login. */
    private static void basic(ServerSocket server, List<String> seen) {
        try (Socket socket = server.accept()) {
            InputStream in = socket.getInputStream();
            while (true) {
                String request = readRequest(in);
                if (request == null) return;
                seen.add(request);
                String cseq = request.replaceAll("(?s).*CSeq: (\\d+).*", "$1");
                String answer;
                if (!request.contains("Authorization: Basic dXNlcjpzZWNyZXQ=")) {
                    answer = "RTSP/1.0 401 Unauthorized\r\nCSeq: " + cseq + "\r\nWWW-Authenticate: Basic realm=\"doorbell\"\r\n\r\n";
                } else if (request.startsWith("DESCRIBE")) {
                    answer = "RTSP/1.0 200 OK\r\nCSeq: " + cseq + "\r\nContent-Type: application/sdp\r\nContent-Length: " + SDP.length() + "\r\n\r\n" + SDP;
                } else {
                    answer = "RTSP/1.0 200 OK\r\nCSeq: " + cseq + "\r\n\r\n";
                }
                socket.getOutputStream().write(answer.getBytes(StandardCharsets.US_ASCII));
            }
        } catch (Exception gone) {
            // The client hung up.
        }
    }

    private static String readRequest(InputStream in) throws java.io.IOException {
        StringBuilder request = new StringBuilder();
        while (!request.toString().endsWith("\r\n\r\n")) {
            int c = in.read();
            if (c < 0) return null;
            request.append((char) c);
        }
        return request.toString();
    }

    /** A decoder that answers canPlay, and decodes when asked; each test decode is noted. */
    private static ConnectionCheck.Player player(Boolean canPlay, Boolean decodes, List<String> decoded) {
        return new ConnectionCheck.Player() {
            @Override public Boolean canPlay(boolean hevc, int width, int height) { return canPlay; }
            @Override public Boolean decodes(byte[] keyframe) {
                decoded.add(keyframe.length + " bytes");
                return decodes;
            }
        };
    }

    /** A stream that brings a keyframe, or fails. */
    private static ConnectionCheck.Streams streams(boolean works) {
        return listener -> new io.github.mikaelnelson.aqaradoorbell.media.MediaStream() {
            private VideoSink sink;
            @Override public void start() {
                new Thread(() -> {
                    if (works) sink.onVideo(KEYFRAME, 0, true);
                    else listener.onStreamState("stream failed: no picture within 2000 ms");
                }).start();
            }
            @Override public void stop() {}
            @Override public void attachVideo(VideoSink video) { sink = video; }
            @Override public void attachAudio(AudioSink audio) {}
            @Override public long firstKeyframeMillis() { return -1; }
        };
    }

    private static byte[] concat(byte[]... parts) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        for (byte[] part : parts) out.write(part, 0, part.length);
        return out.toByteArray();
    }

    private static void check(Object actual, Object expected) {
        if (!expected.equals(actual)) throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
    }
}
