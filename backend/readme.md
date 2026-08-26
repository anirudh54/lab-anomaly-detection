# Lab Anomaly Detection

Two-tier anomaly detection for LAB testing:

- **Tier 1 (per sample):** deterministic checks against configured repeat/dilution ranges,
  stratified by test + age + sex, gated first by instrument/result flags (clot, QNS, etc.).
- **Tier 2 (per batch):** Westgard multirule QC evaluation, plus patient-based moving
  statistics ("trend detection") normalized against demographic strata so a batch's age/sex
  mix doesn't masquerade as instrument drift.

No database: every piece of state (flags, audit trail, baselines, trend history, QC history,
reviewer decisions) lives in **append-only CSV ledgers** under `data/`. Nothing is ever edited
in place except a periodic retention compaction (`Ledger.compactKeepingLastN`), which rewrites
a file via temp-file-plus-atomic-rename — never a partial or in-place edit.

## Requirements

- **A JDK 17 or newer.** Sources target Java 17 (`maven.compiler.release=17`) but build and run
  fine on a later JDK; this machine has Temurin 26, which is what `java` on `PATH` resolves to.
  Nothing needs `JAVA_HOME` set.
- **No Maven install needed.** Use the bundled wrapper — `./mvnw` — everywhere this readme says
  so. It resolves Maven 3.9.16 itself. There is no `mvn` on this machine's `PATH`; if you have
  one installed, `mvn` works identically.

## Build & test

```bash
./mvnw test
```

114 tests. The suite covers the ledger's atomicity and concurrency, the config tables' CRUD, both
tiers' rule logic, the ARL simulator's operating characteristics, and an end-to-end run over the
demo batch that asserts each of its seeded failure modes — so if someone edits the demo batch or
the seeded config, the test fails rather than this readme quietly becoming wrong.

## Run against the demo batch

```bash
./mvnw exec:java -Dexec.args="process data/input/BATCH-DEMO-001.csv BATCH-DEMO-001"
```

This processes `data/input/BATCH-DEMO-001.csv` (8 glucose samples + 2 glucose QC points + 2
ferritin samples) and writes:

- `data/flags/flags_log.csv` — every anomaly raised (Tier 1 range violations, instrument-flag
  exclusions, Westgard QC flags, patient-trend flags)
- `data/audit/rule_executions.csv` — every check that ran, pass or fail (including checks that
  were skipped, and why — e.g. "insufficient volume" for the trend evaluator)
- `data/trend/<TEST>.csv` — the normalized patient-value pool per test
- `data/qc_history/<TEST>__<INSTRUMENT>__<LEVEL>.csv` — trailing QC points per level, for
  Westgard's multi-point rules
- `data/reports/<BATCH_ID>_flags.xlsx` — a reviewer-facing summary of that batch's flags

The demo batch deliberately includes: a repeat-range violation (`G003`), a dilution-range
violation (`G004`), a hard-excluded clot sample (`G005`), a missing-DOB sample (`G006`, skipped
from the stratified range check and excluded from trend), a soft instrument-flag sample
(`G008`, excluded from trend only), and a QC point that trips Westgard 1-3s (`QC001`). Both
tests' trend evaluators will report "insufficient volume" on this small demo batch — that's
expected; glucose needs ~60 eligible patient results (reachable within one real ~100-sample
batch) and ferritin needs ~80 (by design, pooled across many batches, since ferritin volume is
low). Rerun with a larger generated batch to see a real trend evaluation fire.

## REST API + Angular UI

The CLI (`Main`) is one way in; there's also a Spring Boot REST API (`ApiApplication`) and an
Angular frontend (`../frontend`, in this repository) for the same underlying pipeline —
same `DataContext`, same CSV ledgers, no database either way.

```bash
./mvnw spring-boot:run
```

Starts the API on `http://localhost:8080`. With the Angular dev server also running (see
`../frontend/README.md`) at `http://localhost:4200`, the UI gives you:

- **Process Batch** — upload a batch CSV/Excel file, run the full pipeline, see the flags raised
  and download the `.xlsx` report. Backs onto `POST /api/batches/process`.
- **Tune Baseline** — upload characterization data and run the ARL tuning harness from the
  browser instead of the CLI. Backs onto `POST /api/tuning/baselines`.
- **Rules pages** (Reference Ranges, Stratum References, Instrument Flag Policies, Trend
  Config, QC Targets) — full CRUD over the `data/reference/*.csv` config tables via
  `GET/POST/PUT/DELETE /api/config/<resource>`. These tables now carry a stable `id` column
  (added for UI addressability) and are backed by `EditableCsvTable`, a genuinely mutable
  CSV table (rewrite-on-edit/delete, still crash-safe via temp-file-plus-atomic-rename) — a
  deliberate exception to the append-only-everywhere rule, since these are hand/UI-maintained
  admin config, not an audit trail.

CORS is open for `http://localhost:4200` only (`WebConfig`); everything else about the backend
(atomicity, single-writer assumption, no DB) is unchanged by adding the API layer.

## Generating validated baselines (ARL tuning)

`data/baselines/*.csv` starts with a placeholder row, but is no longer stuck there — two more
tools close that loop:

```bash
# 1. Synthetic characterization data (stand-in for a real historical export -- see the
#    SYNTHETIC DATA ONLY warning in the class itself). Skip this step once you have real data.
./mvnw exec:java -Dexec.mainClass="com.digiantaksh.labanomaly.tuning.SyntheticCharacterizationGenerator" \
  -Dexec.args="GLUCOSE data/characterization/GLUCOSE_reference_period.csv 3000 7"
./mvnw exec:java -Dexec.mainClass="com.digiantaksh.labanomaly.tuning.SyntheticCharacterizationGenerator" \
  -Dexec.args="FERRITIN data/characterization/FERRITIN_reference_period.csv 1500 8"

# 2. Run characterization data through the same TrendPreprocessor the runtime pipeline uses,
#    validate a control-limit Z via ArlSimulator (bootstrap ARL0/ARL1 estimation -- see the
#    class Javadoc for what it does and doesn't model), and append the resulting Baseline.
./mvnw exec:java -Dexec.mainClass="com.digiantaksh.labanomaly.tuning.BaselineTuner" \
  -Dexec.args="data/characterization/GLUCOSE_reference_period.csv GLUCOSE INSTR1 LOT4521 0.08"
./mvnw exec:java -Dexec.mainClass="com.digiantaksh.labanomaly.tuning.BaselineTuner" \
  -Dexec.args="data/characterization/FERRITIN_reference_period.csv FERRITIN INSTR2 LOTF900 0.15"
```

The last argument to `BaselineTuner` is the clinically meaningful bias to validate detection
against (e.g. `0.08` = 8%), applied additively in log-ratio space for LOG-transformed tests and
multiplicatively for LINEAR ones. `BaselineTuner` appends a new `Baseline` row (append-only —
it never edits the placeholder, just supersedes it by having a later `effectiveFrom`), so the
full version history stays in the ledger for audit purposes.

**This still isn't clinically valid** — the characterization data above is synthetic, not a
real historical export. Re-run `BaselineTuner` against real data before trusting the resulting
control limits; the placeholder-vs-tuned distinction is now purely mechanical (the harness
runs correctly), not a claim about the data's clinical validity.

## Retention / compaction

```bash
./mvnw exec:java -Dexec.mainClass="com.digiantaksh.labanomaly.Main" -Dexec.args="compact data 5000"
```

Rewrites `audit/`, `flags/`, `flag_reviews/`, every `trend/*.csv`, and every `qc_history/*.csv`
to keep only the last N rows each (default 5000), via the same temp-file-plus-atomic-rename
`Ledger.compactKeepingLastN` uses elsewhere — the only operation in the system that rewrites
a ledger file rather than appending to it. Run this periodically once ledgers are large enough
to matter; it's not wired into `process` automatically since retention policy is a judgment
call, not something to run silently on every batch.

## Directory layout

```
data/
  input/            batch files as they arrive (CSV or Excel, untouched)
  characterization/  historical (or, for now, synthetic) reference-period data fed to BaselineTuner
  reference/         config: reference_ranges, stratum_references, instrument_flag_policies,
                     trend_config, qc_targets (CSV with an id column; hand-edited, generated
                     offline, or edited live via the Angular UI's rules pages / config API)
  baselines/         one ledger per test+instrument+reagent_lot: versioned trend-control-limit baselines
  trend/             one ledger per test: the normalized patient-value pool feeding Tier 2
  qc_history/         one ledger per test+instrument+level: trailing QC points for Westgard
  flags/             flags_log.csv — every anomaly raised, immutable once written
  flag_reviews/       flag_reviews.csv — reviewer decisions, append-only, linked by flag_id
  audit/             rule_executions.csv — every check that ran, pass or fail
  reports/            generated .xlsx reviewer summaries, one per batch

src/main/java/com/digiantaksh/labanomaly/
  model/             domain records (SampleResult, QcResult, Flag, Baseline, ReferenceRange, ...)
  ledger/            the generic append-only Ledger<T> + RowCodec implementations
  config/             CSV-backed config stores (ReferenceRangeStore, TrendConfigStore, ...) + DataContext
  rules/             SampleRuleEngine, InstrumentFlagEvaluator, WestgardEvaluator,
                     TrendPreprocessor, PatientTrendEvaluator
  io/                BatchFileReader (CSV/Excel), ReportGenerator (xlsx), BatchData
  pipeline/          BatchProcessor — the sequential orchestrator
  tuning/            ArlSimulator, BaselineTuner, BaselineTuningService, SyntheticCharacterizationGenerator
  api/               ApiApplication (Spring Boot), WebConfig (CORS), GlobalExceptionHandler,
                     api/controller/ (batches, tuning, baselines, and 5 rules-config CRUD controllers)
  Main.java          CLI entry point (process / compact subcommands)
```

## Batch input file format

**CSV** — one file per batch, rows discriminated by a `record_type` column (`SAMPLE` or `QC`):

```
record_type,sample_id,test_code,value,repeat_count,dilution_factor,level,instrument_id,reagent_lot,date_of_birth,sex,instrument_flags,timestamp
SAMPLE,G001,GLUCOSE,95,1,1,,INSTR1,LOT4521,1985-05-01,MALE,,2026-08-23T09:00:00Z
QC,QC001,GLUCOSE,76.5,,,LEVEL1,INSTR1,LOT4521,,,,2026-08-23T09:00:00Z
```

`instrument_flags` is semicolon-delimited (e.g. `H;I`). `date_of_birth`/`sex` are sample-only;
leave `date_of_birth` blank for a missing-DOB sample (it will be excluded from trend
normalization per policy, but still goes through Tier 1 / instrument-flag gating).

**Excel** — a workbook with a `Samples` sheet and/or a `QC` sheet, same column names as headers
in row 1 (each sheet only needs its own relevant columns — no `record_type` needed since the
sheet itself is the discriminator).

## Decisions this document left open

These were not specified above and had to be chosen. They are all defensible, none is the only
possible reading, and each is a reasonable thing to argue with:

- **Config table schemas.** The five `data/reference/*.csv` tables had names but no columns. The
  split between `reference_ranges` (Tier 1, stratified accept/reject bounds) and
  `stratum_references` (Tier 2, the normalization median per stratum) follows the two-tier split
  itself. Both use age bands that are inclusive at the low bound and exclusive at the high one,
  and resolve most-specific-first: a sex-specific row beats an `ANY` row, and among equals the
  narrower age band wins.
- **Which Westgard rules.** Only 1-3s was named. The classic multirule set is implemented:
  1-2s (warning only), 1-3s, 2-2s, R-4s, 4-1s, 10x. The multi-point rules read the trailing QC
  ledger so a run of drift is caught across batches; R-4s is evaluated within a single run only,
  because a 4s spread accumulated over days is drift, which is what the other rules are for.
- **What "repeat/dilution ranges" check.** Read literally: the repeat range applies to results
  with `repeat_count > 1`, the dilution range to results with `dilution_factor > 1`. A sample
  that is neither records a SKIP saying so rather than being silently passed. This is what makes
  the demo batch's `G003` and `G004` behave as documented, but it does mean a plain result gets
  no Tier 1 range check at all — if the intent was a general reportable-range check on every
  sample, that is a third range and a small change to `SampleRuleEngine`.
- **How normalization works.** Each eligible value is divided by its stratum's median, then
  log-transformed for LOG tests — the average-of-normals family. Truncation **excludes** values
  outside its limits rather than clamping them, since clamping would still let a pathological
  result's weight into the pool.
- **What the trend evaluator compares.** The trailing window mean against the baseline centre,
  with the limit expressed in standard errors so window size and limit stay consistent. Window
  size comes from `trend_config`; the limit comes from the tuned baseline.
- **How `Z` is chosen.** Bisection for the smallest `Z` reaching a target ARL0 of 500. Smallest
  is deliberate: anything wider costs detection power without buying further protection from
  nuisance alarms.

## What's still a placeholder, not a finished design

- **Baseline values** in `data/baselines/*.csv` are now produced by a real, tested tuning
  pipeline (`SyntheticCharacterizationGenerator` → `BaselineTuner` → `ArlSimulator`, see
  above) rather than hand-picked numbers — but the characterization data feeding it is still
  synthetic. Swap in a real historical export and re-run `BaselineTuner` before trusting the
  resulting control limits clinically.
- **`ArlSimulator` treats each evaluation window as an independent bootstrap draw** (matching
  how the runtime pipeline evaluates — a fresh trailing window per batch), not a continuously
  updated single-point control chart. That's a legitimate simplification for picking `Z`, but
  a more elaborate sequential simulation would be needed to tune something like the EWMA
  smoothing constant (`ewma_lambda` in `TrendConfig`) precisely — it isn't consumed by the
  tuner or the evaluator yet.
- **Percentile-type truncation** (`TrendConfig.truncationType = PERCENTILE`) is currently
  treated the same as `ABSOLUTE` — resolve percentile cutoffs to absolute values offline
  during characterization and store them as `truncation_low`/`truncation_high`.
- **Single-writer assumption**: the `Ledger` read/write lock only guards against races within
  one JVM. If more than one process ever writes the same ledger concurrently, add
  `FileChannel`-based file locking.
- Tier 1's behavior on missing DOB is **confirmed policy**: skip the stratified range check and
  flag it (see `G006` in the demo batch), rather than falling back to a default unstratified
  range.