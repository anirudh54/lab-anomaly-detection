package com.digiantaksh.labanomaly.ledger;

import com.digiantaksh.labanomaly.model.FlagReview;

import java.util.List;

/** Codec for {@code data/flag_reviews/flag_reviews.csv}. */
public final class FlagReviewCodec implements RowCodec<FlagReview> {

    @Override
    public List<String> header() {
        return List.of("review_id", "flag_id", "reviewer", "decision", "comment", "created_at");
    }

    @Override
    public List<String> toRow(FlagReview v) {
        return List.of(Csv.fmt(v.reviewId()), Csv.fmt(v.flagId()), Csv.fmt(v.reviewer()),
                Csv.fmt(v.decision()), Csv.fmt(v.comment()), Csv.fmt(v.createdAt()));
    }

    @Override
    public FlagReview fromRow(List<String> r) {
        return new FlagReview(Csv.str(r, 0), Csv.str(r, 1), Csv.str(r, 2), Csv.str(r, 3),
                Csv.str(r, 4), Csv.instant(r, 5));
    }
}
