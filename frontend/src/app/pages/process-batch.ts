import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../core/api';
import { Flag, ProcessResponse, RuleExecution } from '../core/models';

/**
 * Upload a batch file, run the full pipeline, see what it flagged.
 *
 * <p>The skipped checks get equal billing with the flags, behind a toggle. "Why did this batch
 * flag nothing?" is the most common question a reviewer has, and the answer is almost always in
 * the skips — insufficient volume, a missing stratum reference, a sample gated out before Tier 1
 * ever saw it.
 */
@Component({
  selector: 'app-process-batch',
  imports: [FormsModule],
  templateUrl: './process-batch.html',
  styleUrl: './process-batch.css',
})
export class ProcessBatch {
  private readonly api = inject(ApiService);

  readonly file = signal<File | null>(null);
  readonly batchId = signal('');
  readonly running = signal(false);
  readonly error = signal<string | null>(null);
  readonly result = signal<ProcessResponse | null>(null);
  readonly showSkips = signal(false);
  readonly downloading = signal(false);

  readonly canRun = computed(() => this.file() !== null && !this.running());

  readonly skipped = computed<RuleExecution[]>(
    () => this.result()?.executions.filter((e) => e.outcome === 'SKIP') ?? [],
  );

  readonly outcomeOrder = ['PASS', 'FAIL', 'SKIP'];

  onFile(event: Event): void {
    const input = event.target as HTMLInputElement;
    const picked = input.files?.[0] ?? null;
    this.file.set(picked);
    this.error.set(null);
    if (picked && !this.batchId().trim()) {
      this.batchId.set(picked.name.replace(/\.[^.]+$/, ''));
    }
  }

  run(): void {
    const file = this.file();
    if (!file) return;

    this.running.set(true);
    this.error.set(null);
    this.result.set(null);

    this.api.processBatch(file, this.batchId()).subscribe({
      next: (response) => {
        this.result.set(response);
        this.running.set(false);
      },
      error: (e: Error) => {
        this.error.set(e.message);
        this.running.set(false);
      },
    });
  }

  downloadReport(): void {
    const result = this.result();
    if (!result) return;

    this.downloading.set(true);
    this.api.downloadReport(result.batchId).subscribe({
      next: (blob) => {
        this.downloading.set(false);
        const url = URL.createObjectURL(blob);
        const anchor = document.createElement('a');
        anchor.href = url;
        anchor.download = result.reportFileName;
        anchor.click();
        URL.revokeObjectURL(url);
      },
      error: (e: Error) => {
        this.downloading.set(false);
        this.error.set(e.message);
      },
    });
  }

  severityClass(flag: Flag): string {
    return flag.severity.toLowerCase();
  }

  outcomeCount(outcome: string): number {
    return this.result()?.checksByOutcome[outcome] ?? 0;
  }

  ruleCounts(): { rule: string; count: number }[] {
    const byRule = this.result()?.flagsByRule ?? {};
    return Object.entries(byRule).map(([rule, count]) => ({ rule, count }));
  }

  formatValue(value: number | null): string {
    return value === null || value === undefined ? '—' : String(value);
  }

  formatRange(low: number | null, high: number | null): string {
    if (low === null && high === null) return '—';
    return `[${low ?? '−∞'}, ${high ?? '∞'}]`;
  }
}
