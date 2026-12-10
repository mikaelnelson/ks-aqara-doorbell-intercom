// SPDX-License-Identifier: Apache-2.0
package io.github.mikaelnelson.aqaradoorbell;

import java.util.HashMap;
import java.util.Map;

/** The Ring entity rules: which Home Assistant states are a doorbell press. */
public final class RingEntityTest {
    public static void main(String[] args) {
        // on and off: only off to on, never the first state, never from unavailable or unknown.
        RingEntity r = new RingEntity("binary_sensor.doorbell_pressed");
        check(r.state(), null);
        check(r.available(), false);
        check(r.report("on", 0), false);  // the current state when subscribing: not a press
        check(r.available(), true);
        check(r.report("off", 1_000), false);
        check(r.report("on", 2_000), true);
        check(r.report("on", 3_000), false);  // the same state again (a reconnect resends it)
        check(r.report("off", 9_000), false);
        check(r.report("on", 10_000), true);
        check(r.report("unavailable", 11_000), false);
        check(r.available(), false);
        check(r.report("on", 30_000), false);  // back from unavailable: not a press
        check(r.report("off", 31_000), false);
        check(r.report("unknown", 32_000), false);
        check(r.report("on", 40_000), false);  // from unknown: not a press either
        check(r.state(), "on");

        // Debounce: a second press within 5 s is the same visitor; after it, a new press.
        r = new RingEntity("input_boolean.doorbell");
        r.report("off", 0);
        check(r.report("on", 100_000), true);
        check(r.report("off", 101_000), false);
        check(r.report("on", 102_000), false);
        check(r.report("off", 103_000), false);
        check(r.report("on", 105_100), true);

        // An event entity: a new timestamp after the first state seen, also after a first unknown (never fired).
        RingEntity e = new RingEntity("event.front_door_doorbell");
        check(e.report("2026-12-09T20:00:00.000+00:00", 0), false);
        check(e.report("2026-12-09T20:00:00.000+00:00", 1_000), false);  // resent
        check(e.report("2026-12-09T20:05:00.000+00:00", 10_000), true);
        check(e.report("unavailable", 20_000), false);
        check(e.report("2026-12-09T20:05:00.000+00:00", 30_000), false);  // the old one back after unavailable
        check(e.report("2026-12-09T20:06:00.000+00:00", 40_000), true);
        check(e.report("2026-12-09T20:06:01.000+00:00", 41_000), false);  // within 5 s
        RingEntity fresh = new RingEntity("event.doorbell");
        check(fresh.report("unknown", 0), false);
        check(fresh.report("2026-12-09T21:00:00.000+00:00", 60_000), true);

        // Kiosk Satellite's snapshot: a missing or unreachable entity is unavailable; status unknown keeps the state.
        check(AqaraPlugin.ringStateOf(snapshot("available", "off")), "off");
        check(AqaraPlugin.ringStateOf(snapshot("unknown", "")), "");
        check(AqaraPlugin.ringStateOf(snapshot("not_found", "off")), "unavailable");
        check(AqaraPlugin.ringStateOf(snapshot(null, "on")), "on");
        System.out.println("RingEntityTest passed");
    }

    private static Map<String, Object> snapshot(String status, String state) {
        Map<String, Object> snapshot = new HashMap<>();
        if (status != null) snapshot.put("status", status);
        snapshot.put("state", state);
        return snapshot;
    }

    private static void check(Object actual, Object expected) {
        if (expected == null ? actual != null : !expected.equals(actual)) throw new AssertionError("expected " + expected + " but got " + actual);
    }
}
