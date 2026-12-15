import { Routes } from '@angular/router';
import { Dashboard } from './pages/dashboard/dashboard';
import { NewAnalysis } from './pages/new-analysis/new-analysis';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
  { path: 'dashboard', component: Dashboard },
  { path: 'new-analysis', component: NewAnalysis },
];