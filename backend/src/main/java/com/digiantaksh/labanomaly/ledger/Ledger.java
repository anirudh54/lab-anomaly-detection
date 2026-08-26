package com.digiantaksh.labanomaly.ledger;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * An append-only CSV ledger.
 *
 * <p>Every piece of runtime state in this system is a {@code Ledger} — flags, audit rows,
 * baselines, trend points, QC history, reviewer decisions. Rows are only ever appended; nothing is
 * edited in place. The single exception is {@link #compactKeepingLastN(int)}, which rewrites the
 * file via a temp file plus an atomic rename, so a crash mid-compaction leaves either the old
 * complete file or the new complete file, never a partial one.
 *
 * <p><strong>Single-writer assumption.</strong> The lock here is a JVM-local
 * {@link ReadWriteLock}: it makes concurrent access safe within one process, which is what the
 * CLI and the API both are. It does <em>not</em> guard against two processes writing the same
 * ledger; that would need {@code FileChannel}-based file locking.
 */
public final class Ledger<T> {

    private final Path path;
    private final RowCodec<T> codec;
    private final ReadWriteLock lock = new ReentrantReadWriteLock();

    public Ledger(Path path, RowCodec<T> codec) {
        this.path = path;
        this.codec = codec;
    }

    public Path path() {
        return path;
    }

    /** Creates the parent directory and writes the header row if the file does not exist yet. */
    public void ensureExists() {
        lock.writeLock().lock();
        try {
            initIfAbsent();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed creating ledger " + path, e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void append(T value) {
        appendAll(List.of(value));
    }

    public void appendAll(Collection<? extends T> values) {
        if (values == null || values.isEmpty()) return;
        lock.writeLock().lock();
        try {
            initIfAbsent();
            StringBuilder sb = new StringBuilder();
            for (T value : values) {
                sb.append(Csv.toLine(codec.toRow(value))).append('\n');
            }
            Files.writeString(path, sb.toString(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed appending to ledger " + path, e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public List<T> readAll() {
        lock.readLock().lock();
        try {
            if (!Files.exists(path)) return List.of();
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            List<T> out = new ArrayList<>();
            for (int i = 1; i < lines.size(); i++) { // row 0 is the header
                String line = lines.get(i);
                if (line == null || line.isBlank()) continue;
                out.add(codec.fromRow(Csv.parseLine(line)));
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed reading ledger " + path, e);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** The most recent {@code n} rows, oldest first. Cheaper to reason about than readAll+sublist. */
    public List<T> readLastN(int n) {
        if (n <= 0) return List.of();
        List<T> all = readAll();
        if (all.size() <= n) return all;
        return new ArrayList<>(all.subList(all.size() - n, all.size()));
    }

    public int size() {
        return readAll().size();
    }

    /**
     * Retention compaction: rewrite the file keeping only its last {@code keep} rows.
     *
     * <p>This is the only operation in the system that rewrites a ledger rather than appending to
     * it. It writes a sibling temp file and then atomically renames it over the original, so the
     * ledger is never observed in a partial state.
     *
     * @return the number of rows dropped
     */
    public int compactKeepingLastN(int keep) {
        if (keep < 0) throw new IllegalArgumentException("keep must be >= 0");
        lock.writeLock().lock();
        try {
            if (!Files.exists(path)) return 0;
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            if (lines.isEmpty()) return 0;

            String header = lines.get(0);
            List<String> rows = new ArrayList<>();
            for (int i = 1; i < lines.size(); i++) {
                if (!lines.get(i).isBlank()) rows.add(lines.get(i));
            }
            if (rows.size() <= keep) return 0;

            List<String> kept = rows.subList(rows.size() - keep, rows.size());
            int dropped = rows.size() - kept.size();

            Path tmp = Files.createTempFile(path.getParent(), path.getFileName().toString(), ".tmp");
            try (BufferedWriter w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                w.write(header);
                w.write('\n');
                for (String row : kept) {
                    w.write(row);
                    w.write('\n');
                }
            }
            atomicReplace(tmp, path);
            return dropped;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed compacting ledger " + path, e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    private void initIfAbsent() throws IOException {
        if (Files.exists(path)) return;
        Path parent = path.getParent();
        if (parent != null) Files.createDirectories(parent);
        Files.writeString(path, Csv.toLine(codec.header()) + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    }

    /**
     * Renames {@code from} over {@code to}, preferring an atomic move and falling back to a plain
     * replace on filesystems that cannot promise atomicity.
     */
    public static void atomicReplace(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
