import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../core/api';
import { ColumnDef, ConfigResourceDef, emptyRow } from '../core/config-resources';
import { ConfigRow } from '../core/models';

/**
 * The one CRUD table behind all five rules pages.
 *
 * The five config resources differ only in their columns, so the editing behaviour lives here
 * once and each page supplies a {@link ConfigResourceDef}. This mirrors the backend, where the
 * same five resources share a single `ConfigCrudController`.
 *
 * <p>Editing is inline and one row at a time: these tables are small, hand-maintained, and a
 * mistake in them silently changes how every subsequent batch is judged, so the interaction is
 * deliberately explicit — open a row, change it, save or cancel.
 */
@Component({
  selector: 'app-config-table',
  imports: [FormsModule],
  templateUrl: './config-table.html',
  styleUrl: './config-table.css',
})
export class ConfigTable {
  readonly def = input.required<ConfigResourceDef>();

  private readonly api = inject(ApiService);

  readonly rows = signal<ConfigRow[]>([]);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);

  /** Id of the row being edited, `'__new__'` while creating, or null when idle. */
  readonly editingId = signal<string | null>(null);
  readonly draft = signal<ConfigRow | null>(null);
  readonly saving = signal(false);
  readonly confirmingDeleteId = signal<string | null>(null);

  readonly isCreating = computed(() => this.editingId() === NEW_ROW);

  constructor() {
    // The router reuses this component across the five rules routes, so the reload has to be
    // driven by the input changing rather than by construction.
    effect(() => {
      this.def();
      this.reload();
    });
  }

  reload(): void {
    this.loading.set(true);
    this.error.set(null);
    this.cancel();
    this.api.listConfig<ConfigRow>(this.def().path).subscribe({
      next: (rows) => {
        this.rows.set(rows);
        this.loading.set(false);
      },
      error: (e: Error) => {
        this.error.set(e.message);
        this.loading.set(false);
      },
    });
  }

  startCreate(): void {
    this.notice.set(null);
    this.confirmingDeleteId.set(null);
    this.draft.set(emptyRow(this.def()));
    this.editingId.set(NEW_ROW);
  }

  startEdit(row: ConfigRow): void {
    this.notice.set(null);
    this.confirmingDeleteId.set(null);
    this.draft.set({ ...row });
    this.editingId.set(row.id);
  }

  cancel(): void {
    this.editingId.set(null);
    this.draft.set(null);
  }

  save(): void {
    const draft = this.draft();
    if (!draft) return;

    this.saving.set(true);
    this.error.set(null);

    const done = (message: string) => {
      this.saving.set(false);
      this.notice.set(message);
      this.cancel();
      this.reload();
    };
    const failed = (e: Error) => {
      this.saving.set(false);
      this.error.set(e.message);
    };

    if (this.isCreating()) {
      const { id, ...body } = draft;
      this.api.createConfig(this.def().path, body).subscribe({
        next: (created) => done(`Added ${created.id}.`),
        error: failed,
      });
    } else {
      this.api.updateConfig(this.def().path, draft.id, draft).subscribe({
        next: (updated) => done(`Saved ${updated.id}.`),
        error: failed,
      });
    }
  }

  askDelete(row: ConfigRow): void {
    this.notice.set(null);
    this.confirmingDeleteId.set(row.id);
  }

  confirmDelete(row: ConfigRow): void {
    this.saving.set(true);
    this.api.deleteConfig(this.def().path, row.id).subscribe({
      next: () => {
        this.saving.set(false);
        this.confirmingDeleteId.set(null);
        this.notice.set(`Deleted ${row.id}.`);
        this.reload();
      },
      error: (e: Error) => {
        this.saving.set(false);
        this.error.set(e.message);
      },
    });
  }

  // -- draft field access ---------------------------------------------------------------

  value(row: ConfigRow, column: ColumnDef): string {
    const raw = row[column.key];
    if (column.kind === 'boolean') return raw ? 'yes' : 'no';
    if (raw === null || raw === undefined || raw === '') return '—';
    if (column.kind === 'number' && !Number.isFinite(Number(raw))) return '—';
    return String(raw);
  }

  draftValue(column: ColumnDef): string | number | boolean {
    const draft = this.draft();
    if (!draft) return '';
    const raw = draft[column.key];
    if (column.kind === 'boolean') return Boolean(raw);
    if (column.kind === 'number') return Number(raw ?? 0);
    return String(raw ?? '');
  }

  setDraft(column: ColumnDef, value: string | number | boolean): void {
    const draft = this.draft();
    if (!draft) return;
    const parsed = column.kind === 'number' ? Number(value) : value;
    this.draft.set({ ...draft, [column.key]: parsed });
  }

  onText(column: ColumnDef, event: Event): void {
    this.setDraft(column, (event.target as HTMLInputElement | HTMLSelectElement).value);
  }

  onCheck(column: ColumnDef, event: Event): void {
    this.setDraft(column, (event.target as HTMLInputElement).checked);
  }
}

export const NEW_ROW = '__new__';
