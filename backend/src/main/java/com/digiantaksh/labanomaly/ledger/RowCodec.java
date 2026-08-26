package com.digiantaksh.labanomaly.ledger;

import java.util.List;

/**
 * Converts one domain object to and from a CSV row. Implementations own their column order; the
 * header they declare is written when a ledger file is first created and is what
 * {@link Ledger#compactKeepingLastN(int)} preserves when it rewrites the file.
 */
public interface RowCodec<T> {

    /** Column names, in the order {@link #toRow(Object)} emits them. */
    List<String> header();

    List<String> toRow(T value);

    T fromRow(List<String> fields);
}
