// SPDX-License-Identifier: Apache-2.0
package io.github.mikaelnelson.aqaradoorbell;

/**
 * The Ring entity setting: which of a Home Assistant entity's states are a doorbell press. Kiosk Satellite sends the
 * entity's current state first and then each change, and sends the current state again after it reconnects, so
 * neither may ring:
 * <ul>
 * <li>binary_sensor and input_boolean (and anything else with on and off): only off to on. The first state after
 *     subscribing, and unavailable or unknown to on, never ring.</li>
 * <li>event: a new timestamp, after the first state seen. unavailable and unknown never ring, and the timestamp from
 *     before them coming back does not either.</li>
 * </ul>
 * A press within DEBOUNCE_MILLIS of the last one is the same visitor. Not thread-safe: the caller guards it.
 */
final class RingEntity {
    static final long DEBOUNCE_MILLIS = 5_000;

    final String entityId;
    private final boolean event;
    private boolean seen;
    private String last;  // the last state, for on and off
    private String lastEvent;  // the last real timestamp, for an event entity
    private long lastPress = Long.MIN_VALUE / 2;

    RingEntity(String entityId) {
        this.entityId = entityId;
        this.event = entityId.startsWith("event.");
    }

    /** Whether the entity says anything usable: false before the first state and while it is unavailable. */
    boolean available() {
        return seen && last != null && !last.equals("unavailable");
    }

    /** The last state Home Assistant reported, or null before the first. */
    String state() {
        return last;
    }

    /** A state as Home Assistant reports it; true when it is a press. now is monotonic milliseconds. */
    boolean report(String state, long now) {
        String previous = last;
        boolean first = !seen;
        seen = true;
        last = state;
        boolean press;
        if (event) {
            boolean real = real(state);
            press = !first && real && !state.equals(lastEvent);
            if (real) lastEvent = state;
        } else {
            press = !first && "on".equals(state) && "off".equals(previous);
        }
        if (!press) return false;
        if (now - lastPress < DEBOUNCE_MILLIS) return false;
        lastPress = now;
        return true;
    }

    private static boolean real(String state) {
        return state != null && !state.isEmpty() && !state.equals("unavailable") && !state.equals("unknown");
    }
}
