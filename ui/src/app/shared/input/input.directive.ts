import { Directive } from '@angular/core';

@Directive({
  selector: 'input[janusInput], textarea[janusInput], select[janusInput]',
  host: {
    class:
      'min-h-10 w-full rounded-control border border-border bg-surface px-3 py-2 ' +
      'text-sm text-content placeholder:text-subtle focus:border-focus focus:outline-none ' +
      'focus:ring-1 focus:ring-focus disabled:cursor-not-allowed disabled:bg-surface-muted ' +
      'disabled:text-muted aria-invalid:border-danger',
  },
})
export class InputDirective {}
