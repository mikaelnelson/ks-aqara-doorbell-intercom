// SPDX-License-Identifier: Apache-2.0
package io.github.mikaelnelson.aqaradoorbell.media;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

public final class ThreadsTest {
    public static void main(String[] args) throws Exception {
        List<String> logged = new CopyOnWriteArrayList<>();
        Threads.setLog(logged::add);
        AtomicReference<Throwable> escaped = new AtomicReference<>();
        Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, failure) -> escaped.set(failure));
        try {
            // A runtime failure and an error both stay in the thread and reach the log.
            Thread failing = Threads.start("test-runtime", () -> { throw new IllegalStateException("codec gone"); });
            failing.join(2000);
            Thread erring = Threads.start("test-error", () -> { throw new NoSuchMethodError("older Android"); });
            erring.join(2000);
            check(escaped.get(), null);
            check(failing.isDaemon(), true);
            check(failing.getName(), "test-runtime");
            check(logged.contains("test-runtime: stopped by java.lang.IllegalStateException: codec gone"), true);
            check(logged.contains("test-error: stopped by java.lang.NoSuchMethodError: older Android"), true);

            // A cleanup goes on past a step that fails.
            logged.clear();
            boolean[] ran = new boolean[2];
            Threads.quietly("step 1", () -> { throw new IllegalArgumentException("bad surface"); });
            Threads.quietly("step 2", () -> ran[1] = true);
            check(ran[1], true);
            check(logged.size(), 1);

            // A log that fails itself is not a way out either.
            Threads.setLog(message -> { throw new RuntimeException("log gone"); });
            Thread quiet = Threads.start("test-log", () -> { throw new IllegalStateException("x"); });
            quiet.join(2000);
            check(escaped.get(), null);

            // create() hands back the thread before it runs.
            Thread later = Threads.create("test-later", () -> {});
            check(later.getState(), Thread.State.NEW);
            check(later.isDaemon(), true);
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before);
            Threads.setLog(null);
        }
        System.out.println("ThreadsTest passed");
    }

    private static void check(Object actual, Object expected) {
        if (expected == null ? actual != null : !expected.equals(actual)) throw new AssertionError("expected " + expected + " but got " + actual);
    }
}
