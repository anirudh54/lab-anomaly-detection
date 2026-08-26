import { ConfigRow } from './models';

export type ColumnKind = 'text' | 'number' | 'select' | 'boolean';

export interface ColumnDef {
  key: string;
  label: string;
  kind: ColumnKind;
  /** Options for a `select` column. */
  options?: string[];
  /** Placeholder / example value, shown in the editor. */
  hint?: string;
  /** Step for a numeric input. */
  step?: number;
  /** Default for a newly created row. */
  fallback?: unknown;
}

export interface ConfigResourceDef {
  /** URL segment under `/api/config/`. */
  path: string;
  /** Route segment under `/rules/`. */
  route: string;
  title: string;
  /** What this table controls, and what breaks if it is wrong. */
  blurb: string;
  /** Backing CSV file, so the page names the file an operator would otherwise hand-edit. */
  file: string;
  columns: ColumnDef[];
}

const SEX_OPTIONS = ['ANY', 'MALE', 'FEMALE'];

/**
 * The five rules-config tables.
 *
 * Each is the same CRUD shape over a different table, exactly as on the backend, so the shape is
 * described once as data rather than reimplemented five times as components.
 */
export const CONFIG_RESOURCES: ConfigResourceDef[] = [
  {
    path: 'reference-ranges',
    route: 'reference-ranges',
    title: 'Reference Ranges',
    blurb:
      'Tier 1 acceptable-value ranges, stratified by test, age band and sex. The repeat range ' +
      'applies to repeated results, the dilution range to diluted ones. Age bands are ' +
      'inclusive at the low bound and exclusive at the high bound.',
    file: 'data/reference/reference_ranges.csv',
    columns: [
      { key: 'testCode', label: 'Test', kind: 'text', hint: 'GLUCOSE' },
      { key: 'sex', label: 'Sex', kind: 'select', options: SEX_OPTIONS, fallback: 'ANY' },
      { key: 'ageMinYears', label: 'Age from', kind: 'number', fallback: 0 },
      { key: 'ageMaxYears', label: 'Age to', kind: 'number', fallback: 200 },
      { key: 'repeatLow', label: 'Repeat low', kind: 'number', step: 0.1 },
      { key: 'repeatHigh', label: 'Repeat high', kind: 'number', step: 0.1 },
      { key: 'dilutionLow', label: 'Dilution low', kind: 'number', step: 0.1 },
      { key: 'dilutionHigh', label: 'Dilution high', kind: 'number', step: 0.1 },
      { key: 'unit', label: 'Unit', kind: 'text', hint: 'mg/dL' },
      { key: 'active', label: 'Active', kind: 'boolean', fallback: true },
    ],
  },
  {
    path: 'stratum-references',
    route: 'stratum-references',
    title: 'Stratum References',
    blurb:
      'The demographic medians Tier 2 normalizes patient values against, so a batch’s age and ' +
      'sex mix cannot masquerade as instrument drift. A sample whose stratum has no row here is ' +
      'excluded from the trend pool.',
    file: 'data/reference/stratum_references.csv',
    columns: [
      { key: 'testCode', label: 'Test', kind: 'text', hint: 'GLUCOSE' },
      { key: 'sex', label: 'Sex', kind: 'select', options: SEX_OPTIONS, fallback: 'ANY' },
      { key: 'ageMinYears', label: 'Age from', kind: 'number', fallback: 0 },
      { key: 'ageMaxYears', label: 'Age to', kind: 'number', fallback: 200 },
      { key: 'referenceMedian', label: 'Median', kind: 'number', step: 0.1 },
      { key: 'referenceSd', label: 'SD', kind: 'number', step: 0.1 },
      { key: 'source', label: 'Source', kind: 'text', hint: 'where this estimate came from' },
      { key: 'active', label: 'Active', kind: 'boolean', fallback: true },
    ],
  },
  {
    path: 'instrument-flag-policies',
    route: 'instrument-flag-policies',
    title: 'Instrument Flag Policies',
    blurb:
      'The gate that runs before Tier 1. HARD_EXCLUDE takes a sample out of range checking and ' +
      'the trend pool entirely; SOFT_EXCLUDE_TREND leaves Tier 1 intact but keeps the sample out ' +
      'of the pool; INFO changes nothing. An unlisted code is audited and otherwise ignored.',
    file: 'data/reference/instrument_flag_policies.csv',
    columns: [
      { key: 'flagCode', label: 'Code', kind: 'text', hint: 'C' },
      { key: 'description', label: 'Description', kind: 'text', hint: 'Clotted specimen' },
      {
        key: 'action',
        label: 'Action',
        kind: 'select',
        options: ['HARD_EXCLUDE', 'SOFT_EXCLUDE_TREND', 'INFO'],
        fallback: 'INFO',
      },
      { key: 'raiseFlag', label: 'Raise flag', kind: 'boolean', fallback: true },
      {
        key: 'severity',
        label: 'Severity',
        kind: 'select',
        options: ['INFO', 'WARNING', 'CRITICAL'],
        fallback: 'WARNING',
      },
      { key: 'active', label: 'Active', kind: 'boolean', fallback: true },
    ],
  },
  {
    path: 'trend-config',
    route: 'trend-config',
    title: 'Trend Config',
    blurb:
      'Per-test Tier 2 settings. Values outside the truncation limits are excluded from the pool ' +
      'rather than clamped. Below the minimum window volume the evaluator abstains instead of ' +
      'rendering a verdict from a thin window. PERCENTILE truncation is currently treated as ' +
      'ABSOLUTE, and ewma_lambda is carried but not yet consumed.',
    file: 'data/reference/trend_config.csv',
    columns: [
      { key: 'testCode', label: 'Test', kind: 'text', hint: 'GLUCOSE' },
      {
        key: 'transform',
        label: 'Transform',
        kind: 'select',
        options: ['LINEAR', 'LOG'],
        fallback: 'LINEAR',
      },
      {
        key: 'truncationType',
        label: 'Truncation',
        kind: 'select',
        options: ['ABSOLUTE', 'PERCENTILE'],
        fallback: 'ABSOLUTE',
      },
      { key: 'truncationLow', label: 'Trunc. low', kind: 'number', step: 0.1 },
      { key: 'truncationHigh', label: 'Trunc. high', kind: 'number', step: 0.1 },
      { key: 'windowSize', label: 'Window', kind: 'number', fallback: 60 },
      { key: 'minWindowVolume', label: 'Min volume', kind: 'number', fallback: 60 },
      { key: 'ewmaLambda', label: 'EWMA λ', kind: 'number', step: 0.01, fallback: 0.2 },
      { key: 'active', label: 'Active', kind: 'boolean', fallback: true },
    ],
  },
  {
    path: 'qc-targets',
    route: 'qc-targets',
    title: 'QC Targets',
    blurb:
      'Assigned mean and SD per QC material level, used to convert QC values into the z-scores ' +
      'the Westgard rules operate on. A lot-specific row wins over a lot-agnostic one. A level ' +
      'with no target here cannot be evaluated at all.',
    file: 'data/reference/qc_targets.csv',
    columns: [
      { key: 'testCode', label: 'Test', kind: 'text', hint: 'GLUCOSE' },
      { key: 'instrumentId', label: 'Instrument', kind: 'text', hint: 'INSTR1' },
      { key: 'level', label: 'Level', kind: 'text', hint: 'LEVEL1' },
      { key: 'reagentLot', label: 'Reagent lot', kind: 'text', hint: 'blank = any lot' },
      { key: 'targetMean', label: 'Target mean', kind: 'number', step: 0.1 },
      { key: 'targetSd', label: 'Target SD', kind: 'number', step: 0.01 },
      { key: 'active', label: 'Active', kind: 'boolean', fallback: true },
    ],
  },
];

export function resourceByRoute(route: string): ConfigResourceDef | undefined {
  return CONFIG_RESOURCES.find((r) => r.route === route);
}

/** A blank row for this resource, using each column's declared fallback. */
export function emptyRow(def: ConfigResourceDef): ConfigRow {
  const row: Record<string, unknown> = { id: '' };
  for (const column of def.columns) {
    if (column.fallback !== undefined) {
      row[column.key] = column.fallback;
    } else {
      row[column.key] = column.kind === 'number' ? 0 : column.kind === 'boolean' ? false : '';
    }
  }
  return row as ConfigRow;
}
