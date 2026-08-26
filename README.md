# Lab Anomaly Detection

Two-tier anomaly detection for clinical laboratory testing, with no database — every piece of
state lives in append-only CSV ledgers.

- **Tier 1 (per sample)** — deterministic range checks stratified by test, age and sex, gated
  first by instrument and result flags (clot, QNS, haemolysis).
- **Tier 2 (per batch)** — Westgard multirule QC, plus patient-based moving statistics normalized
  against demographic strata, so a batch's age and sex mix cannot masquerade as instrument drift.

```
backend/     Java 17 · Spring Boot · the pipeline, the CLI, and the REST API
frontend/    Angular 22 · a client over that API
```

---

> ### ⚠️ Not clinically validated
>
> The reference ranges, stratum references and QC targets in `backend/data/reference/` are
> **plausible fixtures, not lab-derived values**. They exist so the demo batch runs end to end.
>
> The baselines in `backend/data/baselines/` are placeholder rows. The ARL tuning harness that
> replaces them works and is tested, but it has only ever been fed *synthetic* characterization
> data generated from the very stratum references it then measures against — which makes the
> result circular by construction.
>
> Replace both with your own data before this decides anything about a real patient result. See
> [`backend/docs/handover.md`](backend/docs/handover.md) for exactly what needs replacing and what
> breaks if it is wrong.

---

## Quick start

Two terminals. Java 17+ and Node 20+; no Maven install needed — the wrapper handles it.

```bash
# terminal 1 — API on :8080
cd backend && ./mvnw spring-boot:run

# terminal 2 — UI on :4200
cd frontend && npm install && npm start
```

Or run a batch straight through the CLI, no server required:

```bash
cd backend
./mvnw exec:java -Dexec.args="process data/input/BATCH-DEMO-001.csv BATCH-DEMO-001"
```

That processes the demo batch — 8 glucose samples, 2 glucose QC points, 2 ferritin samples —
which deliberately contains one of each failure mode: a repeat-range violation, a dilution-range
violation, a clotted sample, a sample with no date of birth, a soft-flagged sample, and a QC point
that trips Westgard 1-3s.

```bash
./mvnw test        # 114 tests
```

## What makes this different from a CRUD app

**No database, and no plans for one.** Flags, the audit trail, baselines, trend history, QC
history and reviewer decisions are all append-only CSV ledgers under `backend/data/`. Nothing is
ever edited in place. The one operation that rewrites a file — retention compaction — goes through
a temp file and an atomic rename, so a crash leaves either the old complete file or the new one,
never a partial.

**Every check leaves a record, including the ones that didn't run.** A skipped check writes an
audit row with its reason. This is what makes *"why did this batch flag nothing?"* answerable from
the ledger instead of by re-running the pipeline, and it's why the UI gives skipped checks equal
billing with flags. On a typical batch the skips outnumber the flags, and they're usually the more
informative half.

**The evaluator abstains rather than guessing.** Below a configured minimum window volume the
patient-trend evaluator renders no verdict at all. A thin window has a standard error wide enough
that it would neither catch real drift nor stay quiet on noise, and a confident-looking verdict
from one is worse than an explicit "not enough data".

**One code path, two front doors.** The CLI and the REST API share a single `DataContext` and a
single pipeline. They aren't two implementations that agree — they're the same one.

## Documentation

| | |
| --- | --- |
| [`backend/readme.md`](backend/readme.md) | Architecture, data layout, batch file format, the tuning harness, and the design decisions the original spec left open |
| [`frontend/README.md`](frontend/README.md) | UI structure, page-to-endpoint map, and why the five rules pages are one component |
| [`backend/docs/handover.md`](backend/docs/handover.md) | Build handover: what was built, the six decisions that need review, and what's still blocked on real lab data |

## Known limitations

These are documented rather than hidden, and each is explained where it lives:

- **Baselines are not clinically valid** — see the warning above.
- **`PERCENTILE` truncation is treated as `ABSOLUTE`.** Resolve percentile cutoffs to absolute
  values offline during characterization.
- **`ewma_lambda` is carried in config but never consumed.** Deliberate: the ARL simulator draws
  each window independently, which destroys exactly the correlation an EWMA's run length depends
  on. Applying it with an untuned constant would produce a meaningless control limit.
- **Single-writer assumption.** The ledger lock is JVM-local. Safe within one process; running the
  CLI and the API against the same `data/` simultaneously is not. Closing that needs
  `FileChannel` locking.

## A note on `data/input/`

`.gitignore` excludes everything in `backend/data/input/` except the synthetic demo batch. Real
batch files are patient data — dates of birth, sex, results — and committing one to a public
repository is very hard to undo, since git keeps the blob in history even after the file is
deleted. If you add a fixture that genuinely belongs in version control, un-ignore it explicitly
by name.

## License

No license has been chosen yet, which means default copyright applies and nobody may reuse this.
Add one if you want that to change.
