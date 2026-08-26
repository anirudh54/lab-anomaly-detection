# lab-anomaly-ui

Angular frontend for [Lab Anomaly Detection](../backend/readme.md). It is a client
over the REST API and nothing more — no logic is duplicated here. Every verdict on this screen
was computed by the backend pipeline and written to a CSV ledger before the browser saw it.

## Requirements

- Node 20+ and npm. (Built and verified on Node 25; Angular warns that odd-numbered Node
  releases never reach LTS, which is worth heeding for production but harmless for dev.)
- The backend API running on `http://localhost:8080`.

## Run

```bash
npm install          # first time only
npm start            # ng serve on http://localhost:4200
```

Start the backend first, from the sibling project:

```bash
cd ../backend && ./mvnw spring-boot:run
```

The API's CORS policy allows `http://localhost:4200` and nothing else, so serving this app from a
different port or host means changing `lab.cors.allowed-origin` on the backend too.

The API origin the UI calls lives in `src/app/core/api.ts` as `API_BASE`.

## Build

```bash
npm run build        # bundles to dist/lab-anomaly-ui
```

## Pages

| Route | Page | Backs onto |
| --- | --- | --- |
| `/process` | **Process Batch** — upload a batch CSV/Excel, run the pipeline, review the flags, download the `.xlsx` report | `POST /api/batches/process` |
| `/tune` | **Tune Baseline** — upload characterization data, run the ARL harness, browse the full baseline version history | `POST /api/tuning/baselines`, `GET /api/baselines` |
| `/rules/reference-ranges` | Tier 1 stratified repeat/dilution ranges | `GET/POST/PUT/DELETE /api/config/reference-ranges` |
| `/rules/stratum-references` | Tier 2 demographic normalization medians | `…/stratum-references` |
| `/rules/instrument-flag-policies` | The gate that runs before Tier 1 | `…/instrument-flag-policies` |
| `/rules/trend-config` | Per-test trend settings | `…/trend-config` |
| `/rules/qc-targets` | Assigned QC mean/SD per level | `…/qc-targets` |

## Structure

```
src/app/
  core/
    models.ts             TypeScript mirrors of the backend records (names match exactly —
                          Jackson serializes records by component name, and there is no DTO
                          translation layer on either side)
    api.ts                HttpClient wrappers + error message extraction
    config-resources.ts   The five rules tables described as data: columns, kinds, blurbs
  shared/
    config-table.*        One CRUD table driving all five rules pages
  pages/
    process-batch.*       Process Batch
    tune-baseline.*       Tune Baseline
    rules-page.ts         Route host resolving :resource to a config resource
  app.*                   Shell: sidebar + routed outlet
```

Two things about this layout are deliberate:

**The five rules pages are one component.** They differ only in their columns, so the columns are
data (`config-resources.ts`) and the editing behaviour exists once. This mirrors the backend,
where the same five resources share a single `ConfigCrudController`.

**Skipped checks get equal billing with flags.** The Process Batch page shows every check that
could not render a verdict, and why. "Why did this batch flag nothing?" is the most common
question a reviewer has, and the answer is almost always a skip — insufficient trend volume, a
missing stratum reference, a sample gated out before Tier 1 ever saw it. Hiding those would make
an unconfigured system look like a clean one.

## Editing config here vs. by hand

The rules pages write straight through to `data/reference/*.csv` in the backend's data directory.
Those five tables are the one deliberate exception to the system's append-only rule — they are
hand-maintained admin config, not an audit trail, so an edit really does replace the old value.
Writes stay crash-safe (temp file plus atomic rename), and editing the CSVs directly still works;
the UI is a convenience, not a gatekeeper.

Everything else the backend writes — flags, the audit trail, baselines, trend history, QC history
— is append-only and has no write path from this UI at all. The baseline history table is
read-only by design: a control limit nobody validated against an ARL estimate is a number with no
meaning, so baselines can only arrive through the tuning harness.
