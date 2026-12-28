import { IconName } from '../../shared/icon/icon.model';

export interface ConsoleNavigationItem {
  readonly label: string;
  readonly path: string;
  readonly icon: IconName;
}
