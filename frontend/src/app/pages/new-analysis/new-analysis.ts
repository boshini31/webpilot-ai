import { Component, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';

interface PreflightResult {
  allowed: boolean;
  finalUrl: string | null;
  statusCode: number | null;
  redirectChain: string[];
  reason: string | null;
}

@Component({
  selector: 'app-new-analysis',
  templateUrl: './new-analysis.html',
  styleUrl: './new-analysis.scss',
})
export class NewAnalysis {
  private http = inject(HttpClient);

  url = signal('');
  authorized = signal(false);
  loading = signal(false);
  result = signal<PreflightResult | null>(null);
  error = signal('');

  canStart = computed(
    () => this.url().trim().length > 0 && this.authorized() && !this.loading()
  );

  start(): void {
    this.loading.set(true);
    this.result.set(null);
    this.error.set('');

    this.http
      .post<PreflightResult>('/api/url-check', {
        url: this.url().trim(),
        authorized: this.authorized(),
      })
      .subscribe({
        next: (res) => {
          this.result.set(res);
          this.loading.set(false);
        },
        error: () => {
          this.error.set('Could not reach the backend. Is it running?');
          this.loading.set(false);
        },
      });
  }
}