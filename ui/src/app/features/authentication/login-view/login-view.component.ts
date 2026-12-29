import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { authenticationErrorMessage } from '../../../core/auth/auth-error';
import { AuthService } from '../../../core/auth/auth.service';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { InputDirective } from '../../../shared/input/input.directive';
import { AuthLayoutComponent } from '../auth-layout/auth-layout.component';

@Component({
  selector: 'janus-login-view',
  imports: [ReactiveFormsModule, RouterLink, AuthLayoutComponent, ButtonDirective, InputDirective],
  templateUrl: './login-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LoginViewComponent implements OnInit {
  protected readonly form;
  protected readonly loading = signal(false);
  protected readonly submitting = signal(false);
  protected readonly submitted = signal(false);
  protected readonly errorMessage = signal<string | null>(null);

  constructor(
    protected readonly auth: AuthService,
    forms: NonNullableFormBuilder,
    private readonly router: Router,
    private readonly destroyRef: DestroyRef,
  ) {
    this.form = forms.group({
      email: ['', [Validators.required, Validators.email]],
      password: ['', [Validators.required, Validators.pattern(/\S/)]],
    });
  }

  ngOnInit(): void {
    if (this.auth.hasSession()) {
      this.loading.set(true);
      this.auth.accessToken().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: () => { void this.router.navigateByUrl('/dashboard', { replaceUrl: true }); },
        error: () => this.initialize(),
      });
    } else {
      this.initialize();
    }
  }

  protected initialize(): void {
    this.loading.set(true);
    this.errorMessage.set(null);
    this.auth.beginLogin().pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.loading.set(false)),
    ).subscribe({ error: (error: unknown) => this.errorMessage.set(authenticationErrorMessage(error)) });
  }

  protected submit(): void {
    if (this.loading() || this.submitting() || !this.auth.canLogin()) {
      return;
    }
    this.submitted.set(true);
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.submitting.set(true);
    this.errorMessage.set(null);
    const { email, password } = this.form.getRawValue();
    this.auth.login(email, password).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.submitting.set(false)),
    ).subscribe({
      next: () => {
        this.form.controls.password.reset();
        void this.router.navigateByUrl('/auth/consent');
      },
      error: (error: unknown) => this.errorMessage.set(authenticationErrorMessage(error)),
    });
  }
}
