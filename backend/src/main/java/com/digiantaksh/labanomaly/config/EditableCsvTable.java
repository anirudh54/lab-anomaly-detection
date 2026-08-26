package com.digiantaksh.labanomaly.config;

import com.digiantaksh.labanomaly.ledger.Csv;
import com.digiantaksh.labanomaly.ledger.Ledger;
import com.digiantaksh.labanomaly.ledger.RowCodec;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * A genuinely mutable CSV table, addressed by a stable {@code id} column.
 *
 * <p>This is a deliberate exception to the append-only-everywhere rule that governs
 * {@link Ledger}. These tables are hand-maintained (or UI-maintained) admin config — reference
 * ranges, stratum references, flag policies, trend config, QC targets — not an audit trail, so
 * an edit really should replace the old value rather than accumulate a history.
 *
 * <p>Crash safety is unchanged: every mutation rewrites the whole file to a temp file and then
 * atomically renames it over the original, so a reader never sees a partially written table.
 */
public final class EditableCsvTable<T> {

    private final Path path;
    private final RowCodec<T> codec;
    private final Function<T, String> idOf;
    private final BiFunction<T, String, T> withId;
    private final ReadWriteLock lock = new ReentrantReadWriteLock();

    public EditableCsvTable(Path path, RowCodec<T> codec,
                            Function<T, String> idOf, BiFunction<T, String, T> withId) {
        this.path = path;
        this.codec = codec;
        this.idOf = idOf;
        this.withId = withId;
    }

    public Path path() {
        return path;
    }

    public List<T> findAll() {
        lock.readLock().lock();
        try {
            if (!Files.exists(path)) return List.of();
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            List<T> out = new ArrayList<>();
            for (int i = 1; i < lines.size(); i++) {
                if (lines.get(i).isBlank()) continue;
                out.add(codec.fromRow(Csv.parseLine(lines.get(i))));
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed reading config table " + path, e);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Only rows whose {@code active} flag is set, which is what the rule engines consume. */
    public List<T> findActive(Function<T, Boolean> isActive) {
        return findAll().stream().filter(r -> Boolean.TRUE.equals(isActive.apply(r))).toList();
    }

    public Optional<T> findById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return findAll().stream().filter(r -> id.equals(idOf.apply(r))).findFirst();
    }

    /** Appends a new row, assigning an id when the caller did not supply one. */
    public T insert(T value) {
        lock.writeLock().lock();
        try {
            List<T> rows = new ArrayList<>(findAllUnlocked());
            String id = idOf.apply(value);
            if (id == null || id.isBlank()) id = UUID.randomUUID().toString().substring(0, 8);
            if (containsId(rows, id)) {
                throw new IllegalArgumentException("Duplicate id '" + id + "' in " + path.getFileName());
            }
            T stored = withId.apply(value, id);
            rows.add(stored);
            rewriteUnlocked(rows);
            return stored;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Replaces the row with this id in place. Returns empty when no such row exists. */
    public Optional<T> update(String id, T value) {
        if (id == null || id.isBlank()) return Optional.empty();
        lock.writeLock().lock();
        try {
            List<T> rows = new ArrayList<>(findAllUnlocked());
            for (int i = 0; i < rows.size(); i++) {
                if (id.equals(idOf.apply(rows.get(i)))) {
                    T stored = withId.apply(value, id);
                    rows.set(i, stored);
                    rewriteUnlocked(rows);
                    return Optional.of(stored);
                }
            }
            return Optional.empty();
        } finally {
            lock.writeLock().unlock();
        }
    }

    public boolean delete(String id) {
        if (id == null || id.isBlank()) return false;
        lock.writeLock().lock();
        try {
            List<T> rows = new ArrayList<>(findAllUnlocked());
            boolean removed = rows.removeIf(r -> id.equals(idOf.apply(r)));
            if (removed) rewriteUnlocked(rows);
            return removed;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Creates the file with just its header if it does not exist yet. */
    public void ensureExists() {
        lock.writeLock().lock();
        try {
            if (!Files.exists(path)) rewriteUnlocked(List.of());
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Replaces the entire table contents. Used by seeding and by bulk config import. */
    public void replaceAll(List<T> rows) {
        lock.writeLock().lock();
        try {
            rewriteUnlocked(rows);
        } finally {
            lock.writeLock().unlock();
        }
    }

    private boolean containsId(List<T> rows, String id) {
        return rows.stream().anyMatch(r -> id.equals(idOf.apply(r)));
    }

    private List<T> findAllUnlocked() {
        try {
            if (!Files.exists(path)) return List.of();
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            List<T> out = new ArrayList<>();
            for (int i = 1; i < lines.size(); i++) {
                if (lines.get(i).isBlank()) continue;
                out.add(codec.fromRow(Csv.parseLine(lines.get(i))));
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed reading config table " + path, e);
        }
    }

    private void rewriteUnlocked(List<T> rows) {
        try {
            Path parent = path.getParent();
            if (parent != null) Files.createDirectories(parent);
            Path tmp = Files.createTempFile(parent, path.getFileName().toString(), ".tmp");
            try (BufferedWriter w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                w.write(Csv.toLine(codec.header()));
                w.write('\n');
                for (T row : rows) {
                    w.write(Csv.toLine(codec.toRow(row)));
                    w.write('\n');
                }
            }
            Ledger.atomicReplace(tmp, path);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed writing config table " + path, e);
        }
    }
}
