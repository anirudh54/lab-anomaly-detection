/**
 * TypeScript mirrors of the backend's domain records.
 *
 * The field names match the Java records exactly, because Jackson serializes records by
 * component name and there is no DTO translation layer on either side.
 */

export type Sex = 'MALE' | 'FEMALE' | 'UNKNOWN';
export type Transform = 'LINEAR' | 'LOG';
export type TruncationType = 'ABSOLUTE' | 'PERCENTILE';
export type FlagAction = 'HARD_EXCLUDE' | 'SOFT_EXCLUDE_TREND' | 'INFO';
export type Severity = 'INFO' | 'WARNING' | 'CRITICAL';
export type Tier = 'TIER1' | 'TIER2';
export type Outcome = 'PASS' | 'FAIL' | 'SKIP';

export interface Flag {
  flagId: string;
  batchId: string;
  subjectId: string;
  testCode: string;
  tier: Tier;
  ruleCode: string;
  severity: Severity;
  message: string;
  observedValue: number | null;
  expectedLow: number | null;
  expectedHigh: number | null;
  instrumentId: string;
  createdAt: string;
}

export interface RuleExecution {
  executionId: string;
  batchId: string;
  subjectId: string;
  testCode: string;
  ruleCode: string;
  outcome: Outcome;
  detail: string;
  createdAt: string;
}

export interface ProcessResponse {
  batchId: string;
  sourceName: string;
  sampleCount: number;
  qcCount: number;
  trendPointsPooled: number;
  checksExecuted: number;
  checksByOutcome: Record<string, number>;
  flagsByRule: Record<string, number>;
  flags: Flag[];
  executions: RuleExecution[];
  reportFileName: string;
  processedAt: string;
}

export interface Baseline {
  baselineId: string;
  testCode: string;
  instrumentId: string;
  reagentLot: string;
  center: number;
  sigma: number;
  controlLimitZ: number;
  windowSize: number;
  arl0: number;
  arl1: number;
  detectBias: number;
  method: string;
  effectiveFrom: string;
  createdAt: string;
  source: string;
}

export interface BaselineView {
  baseline: Baseline;
  inForce: boolean;
  ledgerFile: string;
}

export interface TuningResponse {
  baseline: Baseline;
  rowsRead: number;
  pooledValues: number;
  excludedValues: number;
  exclusionReasons: Record<string, number>;
  targetArl0: number;
  ledgerPath: string;
  caveat: string;
}

export interface ApiError {
  status: number;
  error: string;
  message: string;
  path: string;
  timestamp: string;
}

// -- config table rows ------------------------------------------------------------------

export interface ReferenceRange {
  id: string;
  testCode: string;
  sex: string;
  ageMinYears: number;
  ageMaxYears: number;
  repeatLow: number;
  repeatHigh: number;
  dilutionLow: number;
  dilutionHigh: number;
  unit: string;
  active: boolean;
}

export interface StratumReference {
  id: string;
  testCode: string;
  sex: string;
  ageMinYears: number;
  ageMaxYears: number;
  referenceMedian: number;
  referenceSd: number;
  source: string;
  active: boolean;
}

export interface InstrumentFlagPolicy {
  id: string;
  flagCode: string;
  description: string;
  action: FlagAction;
  raiseFlag: boolean;
  severity: Severity;
  active: boolean;
}

export interface TrendConfig {
  id: string;
  testCode: string;
  transform: Transform;
  truncationType: TruncationType;
  truncationLow: number;
  truncationHigh: number;
  windowSize: number;
  minWindowVolume: number;
  ewmaLambda: number;
  active: boolean;
}

export interface QcTarget {
  id: string;
  testCode: string;
  instrumentId: string;
  level: string;
  reagentLot: string;
  targetMean: number;
  targetSd: number;
  active: boolean;
}

/** Any row a config table can hold. Every one carries a stable `id`. */
export type ConfigRow = Record<string, unknown> & { id: string };
