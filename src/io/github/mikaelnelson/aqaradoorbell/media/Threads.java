// SPDX-License-Identifier: Apache-2.0
package io.github.mikaelnelson.aqaradoorbell.media;

import java.util.function.Consumer;

/**
 * The plugin's own threads. A plugin runs inside the Kiosk Satellite process, where anything thrown out of a thread
 * the plugin started takes the whole app down with it. Every such thread starts here, so a codec or socket failure
 * stays inside the plugin and can at worst end the call.
 */
public final class Threads {
    private static volatile Consumer<String> log = message -> System.err.println(message);

    private Threads() {}

    /** Where failures are reported: the plugin's log while it runs. Null goes back to standard error. */
    public static void setLog(Consumer<String> sink) {
        log = sink != null ? sink : message -> System.err.println(message);
    }

    /** Starts body on a new daemon thread named name, with every failure caught and logged. */
    public static Thread start(String name, Runnable body) {
        Thread thread = create(name, body);
        thread.start();
        return thread;
    }

    /** As start, but not started yet: for a caller that keeps the thread before it runs. */
    public static Thread create(String name, Runnable body) {
        Thread thread = new Thread(guard(name, body), name);
        thread.setDaemon(true);
        return thread;
    }

    /** body, with every failure caught and logged: for a task that runs on a thread the plugin owns. */
    public static Runnable guard(String name, Runnable body) {
        return () -> {
            try {
                body.run();
            } catch (Throwable failure) {
                report(name, failure);
            }
        };
    }

    /** Runs one step of a cleanup, so a step that fails cannot keep the steps after it from running. */
    public static void quietly(String what, Runnable step) {
        try {
            step.run();
        } catch (Throwable failure) {
            report(what, failure);
        }
    }

    private static void report(String where, Throwable failure) {
        try {
            log.accept(where + ": stopped by " + failure);
        } catch (Throwable ignored) {
            // Nowhere left to tell.
        }
    }
}
