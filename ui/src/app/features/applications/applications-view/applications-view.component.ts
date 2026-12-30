import { HttpErrorResponse, HttpStatusCode } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { ApiPage } from '../../../core/http/api-page.model';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { DropdownComponent } from '../../../shared/dropdown/dropdown.component';
import { DropdownOption } from '../../../shared/dropdown/dropdown.model';
import { EmptyStateComponent } from '../../../shared/empty-state/empty-state.component';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { PageNavComponent } from '../../../shared/page-nav/page-nav.component';
import { ClientMetadata } from '../application.model';
import { ApplicationService } from '../application.service';

@Component({
  selector: 'janus-applications-view',
  imports: [
    RouterLink,
    PageHeaderComponent,
    PageNavComponent,
    EmptyStateComponent,
    InlineErrorComponent,
    ButtonDirective,
    DropdownComponent,
  ],
  templateUrl: './applications-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ApplicationsViewComponent implements OnInit {
  protected readonly sortControl = new FormControl('clientName,asc', { nonNullable: true });
  protected readonly sortOptions: readonly DropdownOption<string>[] = [
    { value: 'clientName,asc', label: 'Name: A–Z' },
    { value: 'clientName,desc', label: 'Name: Z–A' },
    { value: 'clientId,asc', label: 'Client ID' },
    { value: 'type,asc', label: 'Client type' },
    { value: 'status,asc', label: 'Status' },
  ];
  protected readonly result = signal<ApiPage<ClientMetadata> | null>(null);
  protected readonly loading = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);

  private requestedPage = 0;

  constructor(
    private readonly service: ApplicationService,
    private readonly destroyRef: DestroyRef,
  ) {
    this.sortControl.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      this.load(0);
    });
  }

  ngOnInit(): void {
    this.load();
  }

  protected load(page = this.requestedPage): void {
    if (this.loading()) {
      return;
    }
    this.requestedPage = page;
    this.result.set(null);
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.loading.set(true);
    this.service.getPage(page, this.sortControl.value).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.loading.set(false)),
    ).subscribe({
      next: (result) => this.result.set(result),
      error: (error: unknown) => {
        const failure = requestErrorDetails(error, 'Could not load applications. Please try again.');
        this.errorMessage.set(
          error instanceof HttpErrorResponse && error.status === HttpStatusCode.MethodNotAllowed
            ? 'The application service could not complete the request. Please try again.'
            : failure.message,
        );
        this.errorDetails.set(failure.details);
      },
    });
  }
}
