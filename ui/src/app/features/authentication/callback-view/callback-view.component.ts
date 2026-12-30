import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { authenticationErrorMessage } from '../../../core/auth/auth-error';
import { AuthService } from '../../../core/auth/auth.service';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { AuthLayoutComponent } from '../auth-layout/auth-layout.component';

@Component({
  selector: 'janus-callback-view',
  imports: [RouterLink, AuthLayoutComponent, InlineErrorComponent],
  templateUrl: './callback-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CallbackViewComponent implements OnInit {
  protected readonly errorMessage = signal<string | null>(null);

  constructor(
    private readonly auth: AuthService,
    private readonly router: Router,
    private readonly destroyRef: DestroyRef,
  ) {}

  ngOnInit(): void {
    const parameters = new URLSearchParams(window.location.search);
    window.history.replaceState(window.history.state, '', window.location.pathname);
    this.auth.completeLogin(parameters).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { void this.router.navigateByUrl('/dashboard', { replaceUrl: true }); },
      error: (error: unknown) => this.errorMessage.set(authenticationErrorMessage(error)),
    });
  }
}
