export interface SearchOption<T> {
  readonly value: T;
  readonly label: string;
  readonly description?: string;
  readonly picture?: string | null;
}
