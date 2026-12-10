// SPDX-License-Identifier: Apache-2.0
package io.github.mikaelnelson.aqaradoorbell;

import io.github.mikaelnelson.aqaradoorbell.media.AvcConfig;
import io.github.mikaelnelson.aqaradoorbell.media.HevcConfig;
import io.github.mikaelnelson.aqaradoorbell.media.MediaStream;
import io.github.mikaelnelson.aqaradoorbell.media.RtspSession;
import io.github.mikaelnelson.aqaradoorbell.media.Sdp;
import io.github.mikaelnelson.aqaradoorbell.media.SpsInfo;
import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The settings page's Check button: what a call needs, in order, each with a message a person can act on. The ring
 * entity (Home Assistant has sent its state, and it is not unavailable; no real press is waited for); the RTSP stream
 * (the login, and a video track); the first picture; whether this panel can play that picture; and the talk
 * session, opened and closed again at once without sending any audio, so nothing plays at the door.
 */
final class ConnectionCheck {
    static final class Result {
        final boolean ok;
        final String message;

        Result(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    /** The panel's video decoder, as a seam for tests. */
    interface Player {
        /** Whether the decoder a call uses can show a picture of this size, or null when it does not say. */
        /** hevc: an H.265 picture; a device with no H.265 decoder at all answers false. */
        Boolean canPlay(boolean hevc, int width, int height);

        /** Decodes one keyframe without showing it: true when a picture came out, false when refused, null unclear. */
        Boolean decodes(byte[] keyframe);
    }

    /** The call's stream, as a seam for tests. */
    interface Streams {
        /** The stream, not yet started. */
        MediaStream open(MediaStream.Listener listener);
    }

    /** The ring entity's last state from Home Assistant, as a seam for tests. */
    interface Ring {
        /** null before Home Assistant sent any. */
        String state();
    }

    /** The talk session, as a seam for tests. */
    interface Talk {
        /** Opens and closes a voice session: null when the doorbell accepted it, else why not. */
        String probe();
    }

    /** Where the check writes what failed, beyond the message on the settings page. */
    interface Log {
        void line(String text);
    }

    /** How long the stream may take to its first picture: within a GOP, normally a second or two. */
    static final long PICTURE_MILLIS = 18_000;
    /** How long Home Assistant may take to send the ring entity's state after it was first followed. */
    static long ringWaitMillis = 5_000;

    private ConnectionCheck() {}

    /** Always returns a result, so the settings page never stays on "Checking". */
    static Result run(AqaraPlugin.Settings s, Ring ring, Streams streams, Player player, Talk talk, Log log, Texts texts) {
        try {
            Result problem = ring(s, ring, texts);
            if (problem != null) return problem;
            if (!s.configured()) return new Result(false, texts.checkNotConfigured());
            if (s.stream() == null) return new Result(false, texts.checkBadStreamUrl());
            return media(s, streams, player, talk, log, texts);
        } catch (RuntimeException error) {
            return new Result(false, texts.checkFailed(describe(error)));
        }
    }

    /**
     * A device without a screen, such as a smart speaker: it only plays the chime, so only the ring entity is checked.
     */
    static Result runRing(AqaraPlugin.Settings s, Ring ring, Texts texts) {
        try {
            Result problem = ring(s, ring, texts);
            return problem != null ? problem : new Result(true, texts.checkOkHeadless());
        } catch (RuntimeException error) {
            return new Result(false, texts.checkFailed(describe(error)));
        }
    }

    /** The ring entity: chosen, known to Home Assistant and not unavailable. Null: it works. */
    private static Result ring(AqaraPlugin.Settings s, Ring ring, Texts texts) {
        if (s.ringEntity.isEmpty()) return new Result(false, texts.checkNoRingEntity());
        String state = ring.state();
        long until = System.nanoTime() / 1_000_000 + ringWaitMillis;
        while (state == null && System.nanoTime() / 1_000_000 < until) {
            try {
                Thread.sleep(100);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                break;
            }
            state = ring.state();
        }
        if (state == null) return new Result(false, texts.checkRingEntityMissing(s.ringEntity));
        if (state.equals("unavailable")) return new Result(false, texts.checkRingEntityUnavailable(s.ringEntity));
        return null;
    }

    /** Video and talking, once the ring entity works. */
    private static Result media(AqaraPlugin.Settings s, Streams streams, Player player, Talk talk, Log log, Texts texts) {
        AqaraPlugin.Stream stream = s.stream();
        RtspSession rtsp = new RtspSession(stream.host, stream.port, stream.path, stream.username, stream.password);
        try {
            Sdp sdp = rtsp.describe(Collections.<String, String>emptyMap());
            if (sdp.receive("video") == null) return new Result(false, texts.checkNoVideo());
        } catch (IOException error) {
            log.line("check: RTSP: " + error);
            if (String.valueOf(error.getMessage()).contains("refused the username or password")) return new Result(false, texts.checkLoginRefused());
            if (portClosed(error)) return new Result(false, texts.checkNoVideo());  // the doorbell is there, its RTSP is off
            if (unreachable(error)) return new Result(false, texts.checkUnreachable(stream.host));
            return new Result(false, texts.checkNoVideo());
        } finally {
            rtsp.close();
        }

        byte[] keyframe = firstPicture(streams, log);
        if (keyframe == null) return new Result(false, texts.checkNoPicture());

        // Whether this panel can play it: the decoder's own answer, or else one picture decoded as a test.
        boolean largest = s.streamChoice.equals("ch1");
        boolean hevc = HevcConfig.is(keyframe);
        SpsInfo picture = hevc ? HevcConfig.of(keyframe).size : AvcConfig.of(keyframe).size;
        if (picture == null && hevc && Boolean.FALSE.equals(player.canPlay(true, 640, 480))) {
            log.line("check: this device has no H.265 decoder");
            return new Result(false, largest ? texts.checkMainTooLarge("H.265") : texts.checkVideoTooLarge("H.265"));
        }
        if (picture != null) {
            Boolean plays = player.canPlay(hevc, picture.width, picture.height);
            if (plays == null) plays = player.decodes(keyframe);
            if (Boolean.FALSE.equals(plays)) {
                String size = (hevc ? "H.265, " : "") + picture.width + "x" + picture.height;
                log.line("check: this device's decoder cannot play " + size);
                return new Result(false, largest ? texts.checkMainTooLarge(size) : texts.checkVideoTooLarge(size));
            }
        }

        String refused = talk.probe();
        if (refused != null) {
            log.line("check: talk: " + refused);
            return new Result(false, texts.checkNoTalk());
        }
        return new Result(true, texts.checkOk());
    }

    /** Opens the stream and waits for its first keyframe, or null when none comes; why goes to the log. */
    private static byte[] firstPicture(Streams streams, Log log) {
        CountDownLatch done = new CountDownLatch(1);
        byte[][] picture = new byte[1][];
        String[] failed = new String[1];
        MediaStream stream = streams.open(state -> {
            if (state.startsWith("stream failed") || state.startsWith("stream ended")) {
                failed[0] = state;
                done.countDown();
            }
        });
        stream.attachVideo((annexB, micros, keyframe) -> {
            if (keyframe && picture[0] == null) {
                picture[0] = annexB;
                done.countDown();
            }
        });
        stream.start();
        try {
            if (!done.await(PICTURE_MILLIS, TimeUnit.MILLISECONDS)) failed[0] = "no picture within " + PICTURE_MILLIS + " ms";
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } finally {
            stream.stop();
        }
        if (picture[0] == null) log.line("check: video: " + (failed[0] == null ? "stopped" : failed[0]));
        return picture[0];
    }

    /** Nothing listens on the port, rather than a doorbell that is away. */
    static boolean portClosed(IOException error) {
        String message = String.valueOf(error.getMessage());
        return error instanceof ConnectException && (message.contains("refused") || message.contains("ECONNREFUSED"));
    }

    private static boolean unreachable(IOException error) {
        return error instanceof ConnectException || error instanceof SocketTimeoutException || error instanceof NoRouteToHostException
            || error instanceof UnknownHostException;
    }

    private static String describe(Throwable error) {
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }
}
