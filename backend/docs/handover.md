# Lab Anomaly Handover

**Build handover — 26 August 2026**

A readme described a two-tier lab anomaly detection system in unusual detail. None of the code
existed. This is what got built from it, what had to be decided on your behalf, and what is now
waiting on you.

| | |
| --- | --- |
| Backend | 69 source files |
| Tests | 114 passing |
| Frontend | 7 pages |
| Open decisions | 6 |
| Blocked on you | 2 |

**Status key used below** — `DONE` built and verified running · `YOUR CALL` chosen for you, you may
disagree · `BLOCKED` needs data only you have.

---

## Contents

1. [Where this started](#where-this-started)
2. [What needed building](#what-needed-building)
3. [What was built](#what-was-built)
4. [Decisions to review](#decisions-to-review)
5. [What you need to do](#what-you-need-to-do)
6. [Still placeholder](#still-placeholder)
7. [Verification record](#verification-record)

---

## Where this started

`~/workspace/anomoly detection/` contained exactly one file: an 11 KB `readme.md`. No `pom.xml`, no
`src/`, no `data/`. The sibling Angular project the readme referenced (`../lab-anomaly-ui`) did not
exist either, and a search of the home directory found nothing named `lab-anomaly` or `labanomaly`
anywhere.

The nearest relative was `qc-troubleshooter` — a Gemini-backed QC tool under `com.lab.qc`. Related
domain, unrelated codebase. So the readme was a spec orphaned from code that had never been
written, not documentation for code that had gone missing.

### The environment did not match its own documentation

Worth knowing separately, because the readme asserted things about this machine that were no longer
true:

| The readme claimed | Actually true | What was done |
| --- | --- | --- |
| Bare `java` is JDK 12 | Temurin **26** is the only JDK installed | Target Java 17 via `maven.compiler.release`; runs fine on 26 |
| Homebrew `openjdk` 17 present, wrapper pins `JAVA_HOME` | No Homebrew JDK; `JAVA_HOME` unset | Removed the instruction — nothing needs it |
| Maven 3.8+, commands run as `mvn` | No `mvn` on `PATH` at all | Vendored `mvnw`; rewrote every command as `./mvnw` |

Maven 3.9.16 was already cached in `~/.m2/wrapper/dists`, and Apache POI 5.3.0, Spring Boot 4.0.6
and JUnit 6.0.3 were all in the local repository — so the toolchain was never the constraint. These
three claims were corrected in the readme rather than left to mislead the next person.

---

## What needed building

The readme was unusually precise in places and silent in others. Sorting it into those two piles was
the first real task, because the silences were where the risk was.

### Fully determined by the spec

Roughly two thirds of the system was pinned down well enough to build without guessing: the package
tree and `data/` layout were listed literally; the ledger's append-only rule and its
temp-file-plus-atomic-rename compaction were described precisely; the batch CSV column list was
given in full, along with the Excel sheet discrimination; both CLI subcommands had exact argument
shapes; every API endpoint path was named, along with the CORS policy; and the demo batch's six
seeded failure modes were described per sample ID, precisely enough to author the fixture to match.

Two behaviours were called out as settled policy rather than gaps, and were implemented as stated:

- Missing date of birth skips the stratified range check and flags it, with **no** fallback to an
  unstratified range.
- The five `data/reference/*.csv` tables are genuinely mutable — a deliberate exception to
  append-only.

### Left open

Six things the readme described the *effect* of without specifying the *mechanism*. These became
judgement calls, and they are the part of this document most worth your attention — see
[Decisions to review](#decisions-to-review).

### Not producible at all

Clinically valid baselines. The readme is emphatic about this and it is correct: the tuning harness
can be built and made to run correctly, but the numbers it produces are only as good as the
characterization data behind them. That is a data problem, and the data is yours to supply.

---

## What was built

Everything in the readme, plus the test suite it implied by documenting `./mvnw test` as an entry
point.

### Backend — 69 source files

| Package | Files | What's in it |
| --- | ---: | --- |
| `model/` | 20 | Domain records and enums. Nullable DOB is modelled explicitly — it is an expected input condition, not an error. |
| `ledger/` | 9 | Generic `Ledger<T>`, six row codecs, and a dependency-free CSV parser. The ledger format is part of the contract, so it is worth owning. |
| `config/` | 8 | Five stores, `EditableCsvTable`, and `DataContext` — the shared handle both entry points use. |
| `rules/` | 8 | The gate, Tier 1, Westgard, trend preprocessing and evaluation, plus the sink that forces every check to leave an audit row. |
| `api/` | 14 | Spring Boot app, CORS, error handling, and nine controllers — five of which share one CRUD base class. |
| `tuning/` | 4 | Bootstrap ARL simulator, the tuning service, and both CLIs. |
| `io/` | 3 | Header-driven CSV and Excel reader, and the three-sheet xlsx report generator. |
| `pipeline/` + `Main` | 3 | The sequential orchestrator and the CLI. |

### Three design choices worth flagging

**One `DataContext`, shared.** Each ledger's lock lives on its own object, so two contexts over the
same directory would be two sets of locks over one set of files. The CLI and the API build one and
share it — which is also what makes them provably the same pipeline rather than two implementations
that agree by luck.

**Every check writes an audit row, including skips.** A skipped check records its reason. This is
what makes "why did this batch flag nothing?" answerable from the ledger instead of by re-running
the pipeline, and it is why the UI gives skips equal billing with flags.

**Ledger writes happen once, at the end.** A batch that throws part-way leaves no half-written flag
set. The trend pool is the one exception — it must be written before the trend evaluation that reads
it, or the newest data could never participate in its own verdict.

### Frontend — Angular 22

Signals throughout, standalone components, 82 kB gzipped. Seven routes: Process Batch, Tune
Baseline, and the five rules pages.

The five rules pages are **one component**. They differ only in their columns, so the columns are
data in `core/config-resources.ts` and the editing behaviour exists once — mirroring the backend,
where those same five resources share a single `ConfigCrudController`. Adding a sixth config table
is a descriptor and a three-line controller subclass, not a new page.

The baseline history table is read-only by design. A control limit nobody validated against an ARL
estimate is a number with no meaning, so baselines can only arrive through the tuning harness.

### Tests — 114, all passing

| Suite | Tests | What it pins down |
| --- | ---: | --- |
| `DemoBatchTest` | 13 | The shipped demo batch against the shipped config — every documented failure mode |
| `WestgardEvaluatorTest` | 13 | All six multirules, both firing and correctly staying quiet |
| `BatchFileReaderTest` | 11 | CSV and Excel, header reordering, blank DOB, age at collection time |
| `ArlSimulatorTest` | 10 | ARL monotonicity in Z, false-alarm rate against theory, determinism |
| `TrendPreprocessorTest` | 9 | Both transforms, truncation as exclusion, every exclusion path |
| `LedgerTest` | 8 | Compaction, header preservation, no temp files, 400 concurrent appends |
| `SampleRuleEngineTest` | 8 | Tier 1 including the missing-DOB policy and hard-exclusion skip |
| `PatientTrendEvaluatorTest` | 8 | Volume abstention, baseline supersession, window ageing |
| `CsvTest` / `EditableCsvTableTest` / `StoreLookupTest` | 21 | Parsing edge cases, CRUD in place, config lookup specificity |
| `BaselineTuningServiceTest` / `InstrumentFlagEvaluatorTest` | 13 | End-to-end tuning, thin-pool refusal, all four gate actions |

> **Why `DemoBatchTest` matters.** It runs the *shipped* demo batch against the *shipped* reference
> config and asserts each of the six failure modes the readme promises. If someone edits either, the
> test fails rather than the readme quietly becoming wrong.

---

## Decisions to review

Six things the readme did not specify. All are defensible; none is the only possible reading. They
are also recorded in the readme under "Decisions this document left open", but the first two are
worth looking at properly.

### 1. What "repeat / dilution ranges" actually check — `YOUR CALL`

- **Spec said** — "Deterministic checks against configured repeat/dilution ranges." Nothing further.
- **Chosen** — The literal reading. The repeat range applies to results with `repeat_count > 1`; the
  dilution range to results with `dilution_factor > 1`. A sample that is neither records a SKIP
  saying so.
- **Why** — It is what the words say, and it makes the demo batch's `G003` and `G004` behave exactly
  as documented.
- **The catch** — A plain, unrepeated, undiluted result gets **no Tier 1 range check at all**. On
  the demo batch that is six of ten samples.
- **If you disagree** — If you meant a general reportable-range check on every sample, that is a
  third range pair on `ReferenceRange` and roughly ten lines in `SampleRuleEngine`.

### 2. How demographic normalization works — `YOUR CALL`

- **Spec said** — "Normalized against demographic strata", and that bias applies additively in
  log-ratio space for LOG tests.
- **Chosen** — Divide each value by its stratum's median, then take the natural log for LOG tests —
  the average-of-normals family. Truncation **excludes** values outside its limits rather than
  clamping them.
- **Why** — The log-ratio detail in the spec only makes sense if the pool is a ratio to something;
  the stratum median is the natural denominator. Exclusion over clamping because clamping still lets
  a pathological result's weight into the pool.
- **If you disagree** — This is the single biggest invented decision in the system and it lives in
  one class, `TrendPreprocessor`. A z-score against stratum SD instead of a ratio to median would be
  the obvious alternative.

### 3. The five config table schemas — `YOUR CALL`

- **Spec said** — The five tables by name. Columns for none of them, beyond four field names that
  leaked through the prose.
- **Chosen** — A split following the two tiers: `reference_ranges` carries Tier 1 accept/reject
  bounds, `stratum_references` carries the Tier 2 normalization median. Age bands are inclusive-low,
  exclusive-high, and resolve most-specific-first — a sex-specific row beats `ANY`, and among equals
  the narrower band wins.
- **If you disagree** — Columns are easy to add (the codec, the record, and the UI descriptor). The
  tier split is the structural part worth agreeing on.

### 4. Which Westgard rules — `YOUR CALL`

- **Spec said** — "Westgard multirule", naming only 1-3s.
- **Chosen** — The classic set: 1-2s (warning only), 1-3s, 2-2s, R-4s, 4-1s, 10x. Multi-point rules
  read the trailing ledger so drift spanning several batches is caught; R-4s is evaluated within a
  single run only.
- **Why** — A 4s spread accumulated over days is drift, which the other rules already detect. R-4s
  exists for random error inside one run.
- **If you disagree** — Rules are independent methods on `WestgardEvaluator`. Dropping 1-2s to a
  non-flagging warning, or adding 2-of-3-2s, is local.

### 5. What the trend evaluator compares — `YOUR CALL`

- **Chosen** — Trailing window mean against the baseline centre, with the limit expressed in
  standard errors so window size and limit stay consistent with each other. Window size comes from
  `trend_config`; the limit from the tuned baseline.
- **Given** — The minimum volumes were specified (60 glucose, 80 ferritin), and below them the
  evaluator abstains rather than rendering a verdict from a thin window.

### 6. How the control limit Z is chosen — `YOUR CALL`

- **Chosen** — Bisection for the *smallest* Z reaching a target ARL0 of 500.
- **Why smallest** — Anything wider costs detection power (a longer ARL1) without buying further
  protection from nuisance alarms.
- **If you disagree** — The target ARL0 is one constant,
  `BaselineTuningService.DEFAULT_TARGET_ARL0`. It is currently not exposed through config or the API.

---

## What you need to do

In order. The first is two minutes; the third and fourth are the ones that stand between this and
something a lab could actually use.

### 1. Start it and look at it — `DONE, ready now`

Two terminals. Everything is already installed and the data directory is in a clean first-run state.

```bash
# terminal 1 — API on :8080
cd backend && ./mvnw spring-boot:run

# terminal 2 — UI on :4200
cd frontend && npm start
```

Or drive it from the CLI without the UI:

```bash
./mvnw exec:java -Dexec.args="process data/input/BATCH-DEMO-001.csv BATCH-DEMO-001"
```

### 2. Review the first two decisions — `YOUR CALL`

The repeat/dilution reading and the normalization math. Both are cheap to change now and expensive
once real baselines are tuned against them — a tuned control limit describes whatever quantity the
preprocessor produces, so changing the preprocessor invalidates every baseline downstream of it.

### 3. Replace the seeded reference config — `BLOCKED`

The five tables in `data/reference/` are populated with GLUCOSE and FERRITIN values **that were
invented** so the demo would run end to end. They are plausible, not lab-derived. Every one of them
needs replacing with your own:

| File | What it decides | If it is wrong |
| --- | --- | --- |
| `reference_ranges.csv` | Tier 1 accept/reject bounds per stratum | False flags, or missed violations |
| `stratum_references.csv` | The median every patient value is normalized against | Case-mix leaks into the trend as fake drift |
| `qc_targets.csv` | Assigned mean/SD per QC level | Every Westgard z-score is wrong |
| `instrument_flag_policies.csv` | Which flag codes your analyser emits, and what each means | Unusable samples pass the gate, or good ones are discarded |
| `trend_config.csv` | Transform, truncation limits, window and minimum volume | The trend abstains forever, or pools pathological results |

The flag policies one deserves special attention: the codes were guessed (`C`, `Q`, `H`, `I`, `L`,
`R`, `D`). Your analyser emits whatever it emits. An unrecognised code is audited and otherwise
ignored, so a mismatch **fails quiet rather than loud** — check the audit trail for
"unrecognised instrument flag" after your first real batch.

Edit them in the UI's rules pages, or directly as CSV. Both write the same files.

### 4. Tune baselines against real data — `BLOCKED`

`data/baselines/*.csv` currently holds one placeholder row each. The tuning harness runs correctly
and was verified end to end, but it has only ever been fed synthetic data generated from the very
stratum references it then measures against, which makes the result circular and clinically
meaningless by construction.

Export a real reference period in the ordinary batch format, then:

```bash
./mvnw exec:java \
  -Dexec.mainClass="com.digiantaksh.labanomaly.tuning.BaselineTuner" \
  -Dexec.args="<your-export>.csv GLUCOSE INSTR1 LOT4521 0.08"
```

The last argument is the clinically meaningful bias to validate detection against. Skip
`SyntheticCharacterizationGenerator` entirely once you have real data.

> **Caveat on the reference period.** The bootstrap assumes the characterization pool is itself in
> control. Feeding it a period that contains real drift produces an optimistic sigma and a control
> limit that is too wide — it will look fine and detect nothing.

### 5. Decide a retention policy — `YOUR CALL`

Compaction exists and works but is deliberately not wired into `process` — how much history you are
required to keep is a judgment call, not something to apply silently on every batch. Once ledgers
are large enough to matter, schedule:

```bash
./mvnw exec:java -Dexec.mainClass="com.digiantaksh.labanomaly.Main" \
  -Dexec.args="compact data 5000"
```

### 6. Put it under version control — `YOUR CALL`

Neither directory is a git repository. Given that the config tables are now hand-editable through a
web UI, having a history of who changed a reference range and when seems worth more than usual here.

---

## Still placeholder

Four gaps the readme already documented, all still open. The implementation works around them rather
than pretending they were closed.

**PERCENTILE truncation is treated as ABSOLUTE.** Setting `truncation_type = PERCENTILE` changes
nothing today. Resolve percentile cutoffs to absolute values offline during characterization and
store those.

**`ewma_lambda` is carried but never consumed.** Not an oversight, and here is why: the ARL simulator
draws each evaluation window independently, which matches how the runtime pipeline evaluates but
destroys exactly the correlation between successive statistics that an EWMA's run length depends on.
Tuning lambda properly needs a sequential simulation the harness does not do. Applying it with an
untuned constant would produce a control limit that means nothing, so the evaluator deliberately
ignores it.

**Single-writer assumption.** The ledger lock is JVM-local. It makes concurrent access safe within
one process — which the CLI and the API each are — and there is a test running 400 concurrent
appends to prove it. It does **not** guard two processes writing the same ledger. Running the CLI and
the API against the same `data/` simultaneously is currently unsafe; closing that needs
`FileChannel` locking.

**Baseline values.** Covered above. Mechanically produced, clinically meaningless until fed real
data.

---

## Verification record

What was actually run and observed, rather than what compiled.

| Check | Result |
| --- | --- |
| Demo batch, CLI | 10 samples, 2 QC, 6 pooled to trend, 43 checks (17 pass / 19 skip / 7 fail), 7 flags — all six seeded failure modes reproduced |
| Trend abstention | Glucose "4 of 60 required", ferritin "2 of 80 required" — exactly as the readme predicts for a batch this size |
| Tuning, glucose | Z = 3.8074 · ARL0 500 · ARL1 12.4 @ 8% · 2,923 pooled, 77 excluded |
| Tuning, ferritin | Z = 3.0892 · ARL0 500 · ARL1 6.4 @ 15% |
| Config CRUD over HTTP | POST assigns an id, PUT replaces in place, DELETE returns 204, unknown id returns a 404 naming the resource |
| Report download | 8,596-byte xlsx served with the correct content type |
| UI, driven in Chrome | Uploaded the demo batch, ran a tuning, created and deleted a QC target — no console errors |
| CLI / API equivalence | UI tuning returned Z 3.807, centre 1.015782, n = 2,923 — identical to the CLI, confirming one code path rather than two that agree |
| Compaction | 150 rows dropped across five ledger types; headers preserved, no temp files left behind |
| Clean build | `./mvnw clean test` — 114 tests, 0 failures |

> **One observation worth keeping.** Processing the demo batch a second time raises *eight* flags,
> not seven — 2-2s fires because level-1 QC history now holds two consecutive low points. That is the
> append-only ledger working correctly, not a bug, and it is a good illustration of why the
> multi-point rules read the ledger rather than just the batch.

---

Built 26 August 2026 from `readme.md` alone. The two projects have since been moved into a single
repository as `backend/` and `frontend/`; the original paths are preserved above as a record of how
things stood at build time. Both readmes have been updated to match what now exists — including the
three environment claims that were no longer true.

*A formatted version of this document is published as a private Artifact:*
<https://claude.ai/code/artifact/e17a30b0-018a-4921-9328-6a944ce63fcb>
*Its HTML source is `handover.html`, alongside this file — edit that and republish to update the
page at the same URL.*
