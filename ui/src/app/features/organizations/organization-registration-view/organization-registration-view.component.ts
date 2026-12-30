import { HttpErrorResponse, HttpStatusCode } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { InputDirective } from '../../../shared/input/input.directive';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { OrganizationRegistrationRequest } from '../organization-registration.model';
import { OrganizationRegistrationService } from '../organization-registration.service';

@Component({
  selector: 'janus-organization-registration-view',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    ButtonDirective,
    InputDirective,
    InlineErrorComponent,
  ],
  templateUrl: './organization-registration-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrganizationRegistrationViewComponent {
  protected readonly form;
  protected readonly submitting = signal(false);
  protected readonly registered = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);

  private attempt: OrganizationRegistrationRequest | null = null;

  constructor(
    forms: NonNullableFormBuilder,
    private readonly registration: OrganizationRegistrationService,
    private readonly destroyRef: DestroyRef,
  ) {
    this.form = forms.group({
      organizationName: '',
      organizationSlug: '',
      tenantName: '',
      tenantSlug: '',
      email: '',
      password: '',
      displayName: '',
    });
  }

  protected submit(): void {
    if (this.submitting() || this.registered()) {
      return;
    }
    const details = this.form.getRawValue();
    const previous = this.attempt;
    const unchanged =
      previous !== null &&
      previous.organizationName === details.organizationName &&
      previous.organizationSlug === details.organizationSlug &&
      previous.tenantName === details.tenantName &&
      previous.tenantSlug === details.tenantSlug &&
      previous.email === details.email &&
      previous.password === details.password &&
      previous.displayName === details.displayName;

    this.attempt = { ...details, requestId: unchanged ? previous.requestId : crypto.randomUUID() };
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.submitting.set(true);

    this.registration
      .register(this.attempt)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.submitting.set(false)),
      )
      .subscribe({
        next: () => {
          this.registered.set(true);
          this.form.controls.password.reset();
          this.attempt = null;
        },
        error: (error: unknown) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    if (
      error instanceof HttpErrorResponse &&
      (error.status === 0 || error.status >= HttpStatusCode.InternalServerError)
    ) {
      this.errorMessage.set(
        'We could not confirm whether your organization was created. Retry without changing the form to safely continue.',
      );
      return;
    }
    const failure = requestErrorDetails(error, 'We could not create your organization. Please try again.');
    this.errorMessage.set(failure.message);
    this.errorDetails.set(failure.details);
  }
}
