package com.digiantaksh.labanomaly.ledger;

import com.digiantaksh.labanomaly.model.Flag;
import com.digiantaksh.labanomaly.model.Severity;
import com.digiantaksh.labanomaly.model.Tier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LedgerTest {

    @TempDir
    Path tmp;

    private Ledger<Flag> ledger() {
        return new Ledger<>(tmp.resolve("nested").resolve("flags.csv"), new FlagCodec());
    }

    private static Flag flag(int i) {
        return new Flag("F" + i, "BATCH-1", "S" + i, "GLUCOSE", Tier.TIER1, "RULE_X",
                Severity.WARNING, "message " + i, (double) i, 1.0, 2.0, "INSTR1",
                Instant.parse("2026-08-23T09:00:00Z"));
    }

    @Test
    @DisplayName("appending creates the parent directory and writes a header exactly once")
    void createsFileWithSingleHeader() throws IOException {
        Ledger<Flag> ledger = ledger();
        ledger.append(flag(1));
        ledger.append(flag(2));

        List<String> lines = Files.readAllLines(ledger.path());
        assertEquals(3, lines.size());
        assertTrue(lines.get(0).startsWith("flag_id,batch_id"));
    }

    @Test
    @DisplayName("rows round trip through the codec unchanged")
    void roundTripsRows() {
        Ledger<Flag> ledger = ledger();
        ledger.append(flag(1));
        List<Flag> read = ledger.readAll();
        assertEquals(1, read.size());
        assertEquals(flag(1), read.get(0));
    }

    @Test
    @DisplayName("reading a ledger that does not exist yields an empty list rather than throwing")
    void readingMissingFileIsEmpty() {
        assertTrue(ledger().readAll().isEmpty());
    }

    @Test
    @DisplayName("readLastN returns the most recent rows, oldest first")
    void readsTail() {
        Ledger<Flag> ledger = ledger();
        ledger.appendAll(IntStream.rangeClosed(1, 10).mapToObj(LedgerTest::flag).toList());

        List<Flag> tail = ledger.readLastN(3);
        assertEquals(List.of("F8", "F9", "F10"), tail.stream().map(Flag::flagId).toList());
    }

    @Test
    @DisplayName("compaction keeps the last N rows, preserves the header, and leaves no temp file behind")
    void compactsKeepingTail() throws IOException {
        Ledger<Flag> ledger = ledger();
        ledger.appendAll(IntStream.rangeClosed(1, 100).mapToObj(LedgerTest::flag).toList());

        int dropped = ledger.compactKeepingLastN(10);

        assertEquals(90, dropped);
        List<Flag> remaining = ledger.readAll();
        assertEquals(10, remaining.size());
        assertEquals("F91", remaining.get(0).flagId());
        assertEquals("F100", remaining.get(9).flagId());

        List<String> lines = Files.readAllLines(ledger.path());
        assertTrue(lines.get(0).startsWith("flag_id,batch_id"));

        try (var stream = Files.list(ledger.path().getParent())) {
            assertFalse(stream.anyMatch(p -> p.getFileName().toString().endsWith(".tmp")),
                    "compaction should not leave a temp file behind");
        }
    }

    @Test
    @DisplayName("compaction is a no-op when the ledger is already within the limit")
    void compactionNoOpWhenSmall() {
        Ledger<Flag> ledger = ledger();
        ledger.appendAll(List.of(flag(1), flag(2)));

        assertEquals(0, ledger.compactKeepingLastN(10));
        assertEquals(2, ledger.readAll().size());
    }

    @Test
    @DisplayName("concurrent appends from many threads lose no rows and corrupt none")
    void concurrentAppendsAreSafe() throws Exception {
        Ledger<Flag> ledger = ledger();
        int threads = 8;
        int perThread = 50;

        var pool = java.util.concurrent.Executors.newFixedThreadPool(threads);
        var latch = new java.util.concurrent.CountDownLatch(threads);
        for (int t = 0; t < threads; t++) {
            final int base = t * perThread;
            pool.submit(() -> {
                try {
                    for (int i = 1; i <= perThread; i++) ledger.append(flag(base + i));
                } finally {
                    latch.countDown();
                }
            });
        }
        assertTrue(latch.await(30, java.util.concurrent.TimeUnit.SECONDS));
        pool.shutdown();

        assertEquals(threads * perThread, ledger.readAll().size());
    }

    @Test
    @DisplayName("ensureExists writes the header without appending any rows")
    void ensureExistsWritesHeaderOnly() throws IOException {
        Ledger<Flag> ledger = ledger();
        ledger.ensureExists();

        assertTrue(Files.exists(ledger.path()));
        assertEquals(1, Files.readAllLines(ledger.path()).size());
        assertTrue(ledger.readAll().isEmpty());
    }
}
