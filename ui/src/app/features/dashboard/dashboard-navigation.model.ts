import { IconName } from '../../shared/icon/icon.model';

export interface DashboardNavigationItem {
  readonly label: string;
  readonly path: string;
  readonly icon: IconName;
}
