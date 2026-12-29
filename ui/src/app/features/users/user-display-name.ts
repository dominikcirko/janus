import { User } from './user.model';

export function userDisplayName(user: User): string {
  return user.displayName?.trim()
    || [user.givenName, user.familyName].filter(Boolean).join(' ').trim()
    || user.email;
}
