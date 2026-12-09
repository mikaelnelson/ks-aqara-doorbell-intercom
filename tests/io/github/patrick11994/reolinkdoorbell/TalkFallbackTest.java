// SPDX-License-Identifier: Apache-2.0
package io.github.patrick11994.reolinkdoorbell;

/** Talk over Automatic: when Baichuan talk gives way to the ONVIF backchannel, and for how long. */
public final class TalkFallbackTest {
    public static void main(String[] args) {
        // A refusal is the doorbell's way, from now on; 422 is someone else talking, so only for this call.
        check(ReolinkPlugin.talkFallback("talk refused: the doorbell offers no ADPCM talk over Baichuan", false, false), true);
        check(ReolinkPlugin.talkFallback("talk refused: TalkConfig answered 422", false, false), false);
        // Nothing listens on 9000 (#17): from now on, unless Baichuan talk opened before (a rebooting doorbell).
        check(ReolinkPlugin.talkFallback("talk failed: java.net.ConnectException: ECONNREFUSED", false, false), true);
        check(ReolinkPlugin.talkFallback("talk failed: java.net.ConnectException: ECONNREFUSED", false, true), false);
        // The session closed before it opened, as on the Lumus (#23): the same.
        check(ReolinkPlugin.talkFallback("talk failed: Connection reset", false, false), true);
        check(ReolinkPlugin.talkFallback("talk failed: EOFException", false, true), false);
        // Once open, a drop is retried over Baichuan, as before.
        check(ReolinkPlugin.talkFallback("talk failed: Connection reset", true, true), null);
        check(ReolinkPlugin.talkFallback("talk ended", true, true), null);
        check(ReolinkPlugin.talkFallback("open", true, true), null);
        check(ReolinkPlugin.talkFallback("connecting", false, false), null);
        System.out.println("TalkFallbackTest passed");
    }

    private static void check(Object actual, Object expected) {
        if (expected == null ? actual != null : !expected.equals(actual)) throw new AssertionError("expected " + expected + " but got " + actual);
    }
}
