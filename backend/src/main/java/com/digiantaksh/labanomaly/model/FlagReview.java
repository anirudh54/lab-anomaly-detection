package com.digiantaksh.labanomaly.model;

import java.time.Instant;

/** A reviewer's decision on a raised flag. Append-only; a later row supersedes an earlier one. */
public record FlagReview(
        String reviewId,
        String flagId,
        String reviewer,
        String decision,
        String comment,
        Instant createdAt) {
}
