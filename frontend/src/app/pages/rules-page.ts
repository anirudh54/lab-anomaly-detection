import { Component, computed, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { map } from 'rxjs/operators';
import { ConfigTable } from '../shared/config-table';
import { CONFIG_RESOURCES, ConfigResourceDef, resourceByRoute } from '../core/config-resources';

/**
 * Route host for the five rules pages. Resolves the `:resource` path segment to a
 * {@link ConfigResourceDef} and hands it to the shared CRUD table.
 */
@Component({
  selector: 'app-rules-page',
  imports: [ConfigTable],
  template: `
    @if (def(); as resource) {
      <app-config-table [def]="resource" />
    } @else {
      <div class="card">
        <div class="empty">
          Unknown rules resource. Try one of: {{ known }}.
        </div>
      </div>
    }
  `,
})
export class RulesPage {
  private readonly route = inject(ActivatedRoute);

  readonly known = CONFIG_RESOURCES.map((r) => r.route).join(', ');

  private readonly resourceParam = toSignal(
    this.route.paramMap.pipe(map((params) => params.get('resource') ?? '')),
    { initialValue: '' },
  );

  readonly def = computed<ConfigResourceDef | undefined>(() =>
    resourceByRoute(this.resourceParam()),
  );
}
