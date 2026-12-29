import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';

@Component({
  selector: 'janus-avatar',
  templateUrl: './avatar.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'inline-flex shrink-0', 'aria-hidden': 'true' },
})
export class AvatarComponent {
  readonly name = input.required<string>();
  readonly picture = input<string | null>(null);

  protected readonly failedPicture = signal<string | null>(null);
  protected readonly initials = computed(() => {
    const words = this.name().trim().split(/\s+/);
    const first = words[0].charAt(0);
    const last = words.length > 1 ? words[words.length - 1].charAt(0) : '';
    return (first + last).toUpperCase();
  });
  protected readonly color = computed(() => {
    const initial = this.name().trim().charAt(0);
    if (!/^[A-Za-z]$/.test(initial)) {
      return 'bg-avatar-fallback';
    }
    const letter = initial.toUpperCase();
    if (letter <= 'G') return 'bg-avatar-blue';
    if (letter <= 'N') return 'bg-avatar-green';
    if (letter <= 'U') return 'bg-avatar-purple';
    return 'bg-avatar-orange';
  });
}
