import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { InputDirective } from '../../../shared/input/input.directive';
import {
  OrganizationRegistrationDetails,
  OrganizationRegistrationRequest,
} from '../organization-registration.model';
import { OrganizationRegistrationService } from '../organization-registration.service';

const SLUG_PATTERN = /^[a-z0-9]+(?:-[a-z0-9]+)*$/i;
const NON_BLANK_PATTERN = /\S/;

@Component({
  selector: 'janus-organization-registration-view',
  imports: [ReactiveFormsModule, RouterLink, ButtonDirective, InputDirective],
  templateUrl: './organization-registration-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrganizationRegistrationViewComponent {
  protected readonly maxNameLength = 255;
  protected readonly maxEmailLength = 320;
  protected readonly form;
  protected readonly submitting = signal(false);
  protected readonly submitted = signal(false);
  protected readonly registered = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);

  private attempt: OrganizationRegistrationRequest | null = null;

  constructor(
    forms: NonNullableFormBuilder,
    private readonly registration: OrganizationRegistrationService,
    private readonly destroyRef: DestroyRef,
  ) {
    const nameValidators = [
      Validators.required,
      Validators.pattern(NON_BLANK_PATTERN),
      Validators.maxLength(this.maxNameLength),
    ];
    const slugValidators = [
      Validators.required,
      Validators.pattern(SLUG_PATTERN),
      Validators.maxLength(this.maxNameLength),
    ];
    this.form = forms.group({
      organizationName: ['', nameValidators],
      organizationSlug: ['', slugValidators],
      tenantName: ['', nameValidators],
      tenantSlug: ['', slugValidators],
      email: ['', [Validators.required, Validators.email, Validators.maxLength(this.maxEmailLength)]],
      password: ['', [Validators.required, Validators.pattern(NON_BLANK_PATTERN)]],
      displayName: ['', Validators.maxLength(this.maxNameLength)],
    });
  }

  protected invalid(control: AbstractControl): boolean {
    return control.invalid && (control.touched || this.submitted());
  }

  protected submit(): void {
    if (this.submitting() || this.registered()) {
      return;
    }
    this.submitted.set(true);
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    const values = this.form.getRawValue();
    const details: OrganizationRegistrationDetails = {
      organizationName: values.organizationName.trim(),
      organizationSlug: values.organizationSlug.toLowerCase(),
      tenantName: values.tenantName.trim(),
      tenantSlug: values.tenantSlug.toLowerCase(),
      email: values.email.trim().toLowerCase(),
      password: values.password,
      displayName: values.displayName.trim() || null,
    };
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
    if (error instanceof HttpErrorResponse) {
      if (error.status === 0 || error.status >= 500) {
        this.errorMessage.set(
          'We could not confirm whether your organization was created. Retry without changing the form to safely continue.',
        );
        return;
      }
      const body: unknown = error.error;
      if (body !== null && typeof body === 'object' && 'error' in body) {
        const apiError = body.error;
        if (apiError !== null && typeof apiError === 'object') {
          if ('message' in apiError && typeof apiError.message === 'string') {
            this.errorMessage.set(apiError.message);
          }
          if ('details' in apiError && Array.isArray(apiError.details)) {
            this.errorDetails.set(
              apiError.details.filter((detail): detail is string => typeof detail === 'string'),
            );
          }
        }
      }
    }
    if (!this.errorMessage()) {
      this.errorMessage.set('We could not create your organization. Please try again.');
    }
  }
}
