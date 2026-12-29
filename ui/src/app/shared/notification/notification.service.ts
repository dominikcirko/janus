import { Injectable, signal } from '@angular/core';

@Injectable({ providedIn: 'root' })
export class NotificationService {
  private readonly currentMessage = signal<string | null>(null);
  readonly message = this.currentMessage.asReadonly();

  success(message: string): void {
    this.currentMessage.set(message);
  }

  dismiss(): void {
    this.currentMessage.set(null);
  }
}
