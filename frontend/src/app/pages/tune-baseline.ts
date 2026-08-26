import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../core/api';
import { BaselineView, TuningResponse } from '../core/models';

/**
 * Run the ARL tuning harness from the browser instead of the CLI.
 *
 * <p>The page shows the resulting ARL0 and ARL1 as prominently as the control limit itself,
 * because a Z with no run-length estimate beside it is just a number. It also keeps the
 * synthetic-data caveat visible after a successful run rather than only in the docs — a clean
 * result here says the harness ran, not that the limits mean anything clinically.
 */
@Component({
  selector: 'app-tune-baseline',
  imports: [FormsModule],
  templateUrl: './tune-baseline.html',
  styleUrl: './tune-baseline.css',
})
export class TuneBaseline {
  private readonly api = inject(ApiService);

  readonly file = signal<File | null>(null);
  readonly testCode = signal('');
  readonly instrumentId = signal('');
  readonly reagentLot = signal('');
  /** Held as a percentage in the form; the API takes a fraction. */
  readonly detectBiasPercent = signal(8);

  readonly running = signal(false);
  readonly error = signal<string | null>(null);
  readonly result = signal<TuningResponse | null>(null);

  readonly baselines = signal<BaselineView[]>([]);
  readonly loadingBaselines = signal(false);

  readonly canRun = computed(
    () =>
      this.file() !== null &&
      this.testCode().trim().length > 0 &&
      this.instrumentId().trim().length > 0 &&
      this.detectBiasPercent() > 0 &&
      !this.running(),
  );

  constructor() {
    this.loadBaselines();
  }

  onFile(event: Event): void {
    this.file.set((event.target as HTMLInputElement).files?.[0] ?? null);
    this.error.set(null);
  }

  run(): void {
    const file = this.file();
    if (!file) return;

    this.running.set(true);
    this.error.set(null);
    this.result.set(null);

    this.api
      .tuneBaseline(
        file,
        this.testCode().trim().toUpperCase(),
        this.instrumentId().trim(),
        this.reagentLot().trim(),
        this.detectBiasPercent() / 100,
      )
      .subscribe({
        next: (response) => {
          this.result.set(response);
          this.running.set(false);
          this.loadBaselines();
        },
        error: (e: Error) => {
          this.error.set(e.message);
          this.running.set(false);
        },
      });
  }

  loadBaselines(): void {
    this.loadingBaselines.set(true);
    this.api.baselines().subscribe({
      next: (rows) => {
        this.baselines.set(rows);
        this.loadingBaselines.set(false);
      },
      error: () => this.loadingBaselines.set(false),
    });
  }

  exclusionRows(): { reason: string; count: number }[] {
    const reasons = this.result()?.exclusionReasons ?? {};
    return Object.entries(reasons).map(([reason, count]) => ({ reason, count }));
  }

  round(value: number, places = 4): string {
    if (!Number.isFinite(value)) return '—';
    return value.toFixed(places);
  }

  percent(fraction: number): string {
    return `${(fraction * 100).toFixed(1)}%`;
  }

  isPlaceholder(view: BaselineView): boolean {
    return view.baseline.method === 'placeholder';
  }
}
