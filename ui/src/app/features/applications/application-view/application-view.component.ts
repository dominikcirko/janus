import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import {
  catchError,
  EMPTY,
  finalize,
  skip,
  startWith,
  Subject,
  switchMap,
  takeUntil,
  tap,
} from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { DropdownOption } from '../../../shared/dropdown/dropdown.model';
import { DropdownComponent } from '../../../shared/dropdown/dropdown.component';
import { InputDirective } from '../../../shared/input/input.directive';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import {
  ClientAuthenticationMethod,
  ClientGrantType,
  ClientMetadata,
  ClientRegistrationResponse,
} from '../application.model';
import { ApplicationService } from '../application.service';

@Component({
  selector: 'janus-application-view',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    PageHeaderComponent,
    ButtonDirective,
    InputDirective,
    InlineErrorComponent,
    DropdownComponent,
  ],
  templateUrl: './application-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ApplicationViewComponent implements OnInit {
  protected readonly form;
  protected readonly registrationForm;
  protected readonly clientId = signal<string | null>(null);
  protected readonly application = signal<ClientMetadata | null>(null);
  protected readonly registered = signal<ClientRegistrationResponse | null>(null);
  protected readonly loading = signal(false);
  protected readonly saving = signal(false);
  protected readonly saved = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);
  protected readonly grants: readonly DropdownOption<ClientGrantType>[] = [
    { value: 'authorization_code', label: 'Authorization code' },
    { value: 'refresh_token', label: 'Refresh token' },
    { value: 'client_credentials', label: 'Client credentials' },
    { value: 'urn:ietf:params:oauth:grant-type:device_code', label: 'Device code' },
  ];
  protected readonly authenticationMethods: readonly DropdownOption<ClientAuthenticationMethod | null>[] = [
    { value: null, label: 'Use server default' },
    { value: 'none', label: 'None — public client' },
    { value: 'client_secret_basic', label: 'Client secret basic — confidential client' },
  ];
  protected readonly responseTypes: readonly DropdownOption<readonly 'code'[] | null>[] = [
    { value: null, label: 'Use server default' },
    { value: ['code'], label: 'Authorization code (code)' },
    { value: [], label: 'None' },
  ];

  private readonly reload = new Subject<void>();

  constructor(
    private readonly forms: NonNullableFormBuilder,
    private readonly service: ApplicationService,
    private readonly route: ActivatedRoute,
    private readonly destroyRef: DestroyRef,
  ) {
    this.form = forms.group({
      client_name: forms.control<string | null>(null),
      client_uri: forms.control<string | null>(null),
      scope: forms.control<string | null>(null),
      description: forms.control<string | null>(null),
      redirect_uris: forms.array<FormControl<string>>([]),
    });
    this.registrationForm = forms.group({
      token_endpoint_auth_method: forms.control<ClientAuthenticationMethod | null>(null),
      grant_types: forms.control<readonly ClientGrantType[] | null>(null),
      response_types: forms.control<readonly 'code'[] | null>(null),
    });
  }

  ngOnInit(): void {
    this.route.paramMap.pipe(
      switchMap((parameters) => {
        const clientId = parameters.get('clientId');
        this.clientId.set(clientId);
        this.application.set(null);
        this.registered.set(null);
        this.registrationForm.reset();
        this.clearFeedback();
        this.resetForm();
        if (clientId === null) {
          return EMPTY;
        }
        return this.reload.pipe(
          startWith(undefined),
          switchMap(() => {
            this.loading.set(true);
            this.clearFeedback();
            return this.service.getById(clientId).pipe(
              tap((application) => {
                this.application.set(application);
                this.resetForm();
              }),
              catchError((error: unknown) => {
                this.showError(error, 'Could not load this application. Please try again.');
                return EMPTY;
              }),
              finalize(() => this.loading.set(false)),
            );
          }),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe();
  }

  protected load(): void {
    this.reload.next();
  }

  protected addRedirect(): void {
    this.form.controls.redirect_uris.push(this.forms.control(''));
  }

  protected removeRedirect(index: number): void {
    this.form.controls.redirect_uris.removeAt(index);
  }

  protected resetForm(): void {
    const application = this.application();
    this.form.reset({
      client_name: application?.client_name ?? null,
      client_uri: application?.client_uri ?? null,
      scope: application?.scope ?? null,
      description: application?.description ?? null,
    });
    this.form.controls.redirect_uris.clear();
    for (const uri of application?.redirect_uris ?? ['']) {
      this.form.controls.redirect_uris.push(this.forms.control(uri));
    }
    this.clearFeedback();
  }

  protected save(): void {
    const clientId = this.clientId();
    if (this.loading() || this.saving() || this.registered() || (clientId && !this.application())) {
      return;
    }
    this.saving.set(true);
    this.clearFeedback();
    const metadata = this.form.getRawValue();
    if (clientId) {
      this.service.update(clientId, metadata).pipe(
        takeUntil(this.route.paramMap.pipe(skip(1))),
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.saving.set(false)),
      ).subscribe({
        next: (application) => {
          this.application.set(application);
          this.resetForm();
          this.saved.set(true);
        },
        error: (error: unknown) => this.showError(error, 'Could not save this application. Please try again.'),
      });
    } else {
      this.service.register({ ...metadata, ...this.registrationForm.getRawValue() }).pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.saving.set(false)),
      ).subscribe({
        next: (registered) => {
          this.registered.set(registered);
          this.form.reset();
          this.registrationForm.reset();
        },
        error: (error: unknown) => this.showError(error, 'Could not register this application. Please try again.'),
      });
    }
  }

  private clearFeedback(): void {
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.saved.set(false);
  }

  private showError(error: unknown, fallback: string): void {
    const failure = requestErrorDetails(error, fallback);
    this.errorMessage.set(failure.message);
    this.errorDetails.set(failure.details);
  }
}
