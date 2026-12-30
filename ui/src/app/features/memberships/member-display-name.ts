import { MemberAccount } from './membership.model';

export function memberDisplayName(account: MemberAccount): string {
  return account.displayName || account.email || 'Profile unavailable';
}
