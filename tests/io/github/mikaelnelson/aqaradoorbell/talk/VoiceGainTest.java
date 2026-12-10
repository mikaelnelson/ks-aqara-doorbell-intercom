package io.github.mikaelnelson.aqaradoorbell.talk;

/** The voice's automatic gain: quiet speech comes up, loud speech never clips, room noise is not raised. */
public final class VoiceGainTest {
    public static void main(String[] args) {
        VoiceGain g = new VoiceGain();
        // Quiet speech (peak 1000, about -30 dBFS) starts at +12 dB and rises towards the target.
        int first = peak(apply(g, tone(1000)));
        check(first >= 3500 && first <= 4600, "first frame raised by 4x to 4.5x: " + first);
        int last = 0;
        for (int i = 0; i < 60; i++) last = peak(apply(g, tone(1000)));
        check(last > 9000 && last <= 32767, "settles near the maximum gain: " + last);
        // A loud word right after falls at once: never clipped hard.
        int loud = peak(apply(g, tone(20000)));
        check(loud < 32767 && loud > 16000, "loud word limited, not clipped: " + loud);
        check(g.gain() <= 1f, "gain drops to 1 on loud speech: " + g.gain());
        // Room noise between words keeps the gain where it is.
        float before = g.gain();
        for (int i = 0; i < 20; i++) apply(g, tone(300));
        check(g.gain() == before, "noise does not raise the gain");
        // The limiter bends smoothly up to full scale.
        check(VoiceGain.limit(10000f) == 10000, "linear below the knee");
        check(VoiceGain.limit(80000f) < 32767 && VoiceGain.limit(80000f) > 28000, "bent above the knee");
        check(VoiceGain.limit(-80000f) == -VoiceGain.limit(80000f), "symmetric");
        System.out.println("VoiceGainTest passed");
    }

    private static short[] tone(int amplitude) {
        short[] s = new short[AacEncoder.FRAME_SAMPLES];
        for (int i = 0; i < s.length; i++) s[i] = (short) Math.round(amplitude * Math.sin(2 * Math.PI * 440 * i / 16000.0));
        return s;
    }

    private static short[] apply(VoiceGain g, short[] s) {
        g.apply(s, s.length);
        return s;
    }

    private static int peak(short[] s) {
        int p = 0;
        for (short v : s) p = Math.max(p, Math.abs(v));
        return p;
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
