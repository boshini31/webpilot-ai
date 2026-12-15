import { Component, computed, signal } from '@angular/core';

@Component({
  selector: 'app-new-analysis',
  templateUrl: './new-analysis.html',
  styleUrl: './new-analysis.scss',
})
export class NewAnalysis {
  url = signal('');
  authorized = signal(false);
  message = signal('');

  canStart = computed(() => this.url().trim().length > 0 && this.authorized());

  start(): void {
    // Real validation and analysis are added in Phase 2 and later.
    this.message.set(
      'Analysis is not available yet. URL validation comes in Phase 2.'
    );
  }
}