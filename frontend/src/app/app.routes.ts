import { Routes } from '@angular/router';
import { ProcessBatch } from './pages/process-batch';
import { RulesPage } from './pages/rules-page';
import { TuneBaseline } from './pages/tune-baseline';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'process' },
  { path: 'process', component: ProcessBatch, title: 'Process Batch · Lab Anomaly' },
  { path: 'tune', component: TuneBaseline, title: 'Tune Baseline · Lab Anomaly' },
  { path: 'rules/:resource', component: RulesPage, title: 'Rules · Lab Anomaly' },
  { path: '**', redirectTo: 'process' },
];
