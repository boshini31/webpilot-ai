import { Component, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';

@Component({
  selector: 'app-root',
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  private http = inject(HttpClient);

  title = 'WebPilot AI';
  backendStatus = signal('Checking backend...');

  constructor() {
    this.http.get<{ status: string; service: string }>('/api/ping').subscribe({
      next: (res) => this.backendStatus.set(`Backend says: ${res.status} (${res.service})`),
      error: () => this.backendStatus.set('Backend is not reachable'),
    });
  }
}