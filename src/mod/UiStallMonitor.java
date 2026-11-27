package mod;

import java.awt.EventQueue;
import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Samples the Swing thread only when it stops processing its event queue. */
final class UiStallMonitor {
    private static final int MAX_STALLS = 8;
    private static final long MIB = 1024 * 1024;

    private final Path log;
    private final long thresholdMillis;
    private final long periodMillis;
    private Thread edt = Thread.currentThread();
    private long postedAt;
    private volatile long processedAt;
    private volatile Thread processingThread;
    private int stalls;
    private int snapshots;
    private boolean wroteLog;

    UiStallMonitor(Path log, long thresholdMillis, long periodMillis) {
        this.log = log;
        this.thresholdMillis = thresholdMillis;
        this.periodMillis = periodMillis;
    }

    void start() {
        Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread worker = new Thread(runnable, "iMindMap Mod - diagnosi UI");
            worker.setDaemon(true);
            return worker;
        }).scheduleWithFixedDelay(this::check, 0, periodMillis, TimeUnit.MILLISECONDS);
    }

    void check() {
        long acknowledged = processedAt;
        if (postedAt == 0 || acknowledged != 0) {
            if (snapshots > 0) {
                write(Instant.now() + " UI di nuovo in risposta dopo " + elapsed(acknowledged) + " ms");
                snapshots = 0;
            }
            if (stalls >= MAX_STALLS) return;
            if (acknowledged != 0) edt = processingThread;
            processedAt = 0;
            postedAt = System.nanoTime();
            EventQueue.invokeLater(() -> {
                processingThread = Thread.currentThread();
                processedAt = System.nanoTime();
            });
            return;
        }
        long delay = elapsed(System.nanoTime());
        if (snapshots >= 3 || delay < thresholdMillis * (1L << snapshots)) return;
        if (snapshots++ == 0) stalls++;
        sample(delay);
    }

    private long elapsed(long until) {
        return TimeUnit.NANOSECONDS.toMillis(until - postedAt);
    }

    private void sample(long delay) {
        Runtime runtime = Runtime.getRuntime();
        long gcMillis = 0;
        for (GarbageCollectorMXBean collector : ManagementFactory.getGarbageCollectorMXBeans()) {
            gcMillis += Math.max(0, collector.getCollectionTime());
        }
        String memory = "Heap usato/impegnato/massimo (MiB): " +
            (runtime.totalMemory() - runtime.freeMemory()) / MIB + "/" +
            runtime.totalMemory() / MIB + "/" + runtime.maxMemory() / MIB + "; tempo GC cumulativo " + gcMillis + " ms";
        List<String> lines = new ArrayList<String>();
        lines.add(Instant.now() + " UI in ritardo da " + delay + " ms");
        lines.add(memory);
        ThreadInfo info = ManagementFactory.getThreadMXBean().getThreadInfo(edt.getId(), 40);
        if (info != null) {
            appendThread(lines, info);
            if (info.getLockOwnerId() != -1) {
                ThreadInfo owner = ManagementFactory.getThreadMXBean().getThreadInfo(info.getLockOwnerId(), 20);
                if (owner != null) appendThread(lines, owner);
            }
        }
        write(lines.toArray(new String[0]));
    }

    private static void appendThread(List<String> lines, ThreadInfo info) {
        lines.add("Thread #" + info.getThreadId() + " " + info.getThreadState());
        for (StackTraceElement frame : info.getStackTrace()) lines.add("    at " + frame);
    }

    private void write(String... lines) {
        try {
            if (wroteLog) {
                Files.write(log, java.util.Arrays.asList(lines), StandardCharsets.UTF_8, StandardOpenOption.APPEND);
            } else {
                Files.write(log, java.util.Arrays.asList(lines), StandardCharsets.UTF_8);
                wroteLog = true;
            }
        } catch (IOException error) {
            if (!wroteLog) Agent.report(error);
            stalls = MAX_STALLS;
        }
    }
}
