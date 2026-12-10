package io.github.mikaelnelson.aqaradoorbell.talk;

/**
 * Automatic gain for the voice that goes to the door. A panel's microphone, after Android's own processing, often
 * peaks far below full scale, and the doorbell plays what it gets without raising it, so a visitor hears a whisper.
 * The Aqara Home app does the same with its own automatic gain before it sends the voice.
 *
 * Per frame: the gain falls at once when the voice would go past TARGET_PEAK, and rises slowly (RISE per frame)
 * towards the gain that brings the voice there, at most MAX_GAIN. Near-silence (below QUIET_PEAK) keeps the gain
 * where it is, so the room's hiss between words is not raised to speech level. The gain moves smoothly across each
 * frame, and a soft limit keeps any peak that slips through from clipping. Not thread-safe: one sender uses it.
 */
public final class VoiceGain {
    static final float TARGET_PEAK = 0.5f * 32767;
    static final float MAX_GAIN = 10f;     // +20 dB
    static final float START_GAIN = 4f;    // +12 dB: the first word of a hold is already loud
    static final float RISE = 1.12f;       // about +1 dB per 64 ms frame
    static final int QUIET_PEAK = 600;     // about -35 dBFS: room noise, not a voice

    private float gain = START_GAIN;

    public float gain() {
        return gain;
    }

    /** Raises pcm[0, count) in place. */
    public void apply(short[] pcm, int count) {
        int peak = 0;
        for (int i = 0; i < count; i++) {
            int v = Math.abs(pcm[i]);
            if (v > peak) peak = v;
        }
        float from = gain;
        float to = gain;
        if (peak >= QUIET_PEAK) {
            float wanted = Math.min(MAX_GAIN, TARGET_PEAK / peak);
            to = wanted < gain ? wanted : Math.min(wanted, gain * RISE);
            if (to < 1f) to = 1f;  // never quieter than the microphone itself
        }
        for (int i = 0; i < count; i++) {
            float g = count > 1 && to < from ? to : from + (to - from) * i / count;  // falls at once, rises across
            pcm[i] = limit(pcm[i] * g);
        }
        gain = to;
    }

    /** Linear up to 3/4 of full scale, then bends towards full scale instead of clipping. */
    static short limit(float v) {
        float knee = 0.75f * 32767;
        float a = Math.abs(v);
        if (a > knee) {
            float over = a - knee;
            float room = 32767 - knee;
            a = knee + room * over / (over + room);
        }
        return (short) Math.round(v < 0 ? -a : a);
    }
}
