import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  effect,
  ElementRef,
  input,
  output,
  signal,
  viewChildren,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, finalize, Observable, of, Subject, switchMap, timer } from 'rxjs';
import { requestErrorDetails } from '../../core/http/request-error';
import { AvatarComponent } from '../avatar/avatar.component';
import { ButtonDirective } from '../button/button.directive';
import { InlineErrorComponent } from '../inline-error/inline-error.component';
import { InputDirective } from '../input/input.directive';
import { SEARCH_DELAY_MS } from '../search-input/search-delay';
import { SearchOption } from './search-picker.model';

@Component({
  selector: 'janus-search-picker',
  imports: [InputDirective, ButtonDirective, AvatarComponent, InlineErrorComponent],
  templateUrl: './search-picker.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    class: 'relative block',
    '(document:pointerdown)': 'closeOutside($event)',
    '(focusout)': 'closeOnBlur($event)',
  },
})
export class SearchPickerComponent<T> {
  readonly inputId = input.required<string>();
  readonly label = input.required<string>();
  readonly search = input.required<(query: string) => Observable<readonly SearchOption<T>[]>>();
  readonly selection = input<SearchOption<T> | null>(null);
  readonly selectionChange = output<SearchOption<T> | null>();
  readonly placeholder = input('Search…');
  readonly disabled = input(false);
  readonly showAvatars = input(false);

  protected readonly query = signal('');
  protected readonly options = signal<readonly SearchOption<T>[]>([]);
  protected readonly open = signal(false);
  protected readonly loading = signal(false);
  protected readonly activeIndex = signal(-1);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);

  private readonly searches = new Subject<string>();
  private readonly optionButtons = viewChildren<ElementRef<HTMLButtonElement>>('optionButton');

  constructor(
    private readonly element: ElementRef<HTMLElement>,
    destroyRef: DestroyRef,
  ) {
    this.searches.pipe(
      switchMap((query) => {
        this.options.set([]);
        this.activeIndex.set(-1);
        this.errorMessage.set(null);
        this.errorDetails.set([]);
        if (!query) {
          return of<readonly SearchOption<T>[]>([]);
        }
        this.loading.set(true);
        return timer(SEARCH_DELAY_MS).pipe(
          switchMap(() => this.search()(query)),
          catchError((error: unknown) => {
            const failure = requestErrorDetails(error, 'Could not load results. Please try again.');
            this.errorMessage.set(failure.message);
            this.errorDetails.set(failure.details);
            return of<readonly SearchOption<T>[]>([]);
          }),
          finalize(() => this.loading.set(false)),
        );
      }),
      takeUntilDestroyed(destroyRef),
    ).subscribe((options) => this.options.set(options));

    effect(() => {
      if (this.disabled()) {
        this.close();
      }
    });
  }

  protected type(query: string): void {
    this.query.set(query);
    this.selectionChange.emit(null);
    this.open.set(true);
    this.searches.next(query);
  }

  protected showResults(): void {
    if (!this.open()) {
      this.open.set(true);
      if (!this.selection()) {
        this.searches.next(this.query());
      }
    }
  }

  protected retry(): void {
    this.searches.next(this.query());
  }

  protected choose(option: SearchOption<T>): void {
    this.query.set('');
    this.close();
    this.selectionChange.emit(option);
  }

  protected onKeydown(event: KeyboardEvent): void {
    if (event.key === 'Escape' && this.open()) {
      event.preventDefault();
      event.stopPropagation();
      this.close();
    } else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      this.showResults();
      const count = this.options().length;
      if (count) {
        const index = this.activeIndex();
        const nextIndex = event.key === 'ArrowDown'
          ? (index + 1) % count
          : (index < 0 ? count - 1 : (index - 1 + count) % count);
        this.activeIndex.set(nextIndex);
        this.optionButtons()[nextIndex]?.nativeElement.scrollIntoView({ block: 'nearest' });
      }
    } else if (event.key === 'Enter' && this.open()) {
      event.preventDefault();
      const option = this.options()[this.activeIndex()];
      if (option) {
        this.choose(option);
      }
    }
  }

  protected closeOutside(event: PointerEvent): void {
    if (event.target instanceof Node && !this.element.nativeElement.contains(event.target)) {
      this.close();
    }
  }

  protected closeOnBlur(event: FocusEvent): void {
    if (!(event.relatedTarget instanceof Node)
      || !this.element.nativeElement.contains(event.relatedTarget)) {
      this.close();
    }
  }

  private close(): void {
    this.open.set(false);
    this.searches.next('');
  }
}
