import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { authenticationErrorMessage } from '../../../core/auth/auth-error';
import { AuthService } from '../../../core/auth/auth.service';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { AuthLayoutComponent } from '../auth-layout/auth-layout.component';

@Component({
  selector: 'janus-consent-view',
  imports: [RouterLink, AuthLayoutComponent, ButtonDirective, InlineErrorComponent],
  templateUrl: './consent-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConsentViewComponent implements OnInit {
  protected readonly submitting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);

  constructor(
    protected readonly auth: AuthService,
    private readonly router: Router,
    private readonly destroyRef: DestroyRef,
  ) {}

  ngOnInit(): void {
    if (!this.auth.canConsent()) {
      void this.router.navigateByUrl('/auth/login', { replaceUrl: true });
    }
  }

  protected respond(approved: boolean): void {
    if (this.submitting() || !this.auth.canConsent()) {
      return;
    }
    this.submitting.set(true);
    this.errorMessage.set(null);
    this.auth.consent(approved).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.submitting.set(false)),
    ).subscribe({ error: (error: unknown) => this.errorMessage.set(authenticationErrorMessage(error)) });
  }
}
