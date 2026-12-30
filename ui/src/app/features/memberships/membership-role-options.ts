import { DropdownOption } from '../../shared/dropdown/dropdown.model';
import { MembershipRole } from './membership.model';

export const membershipRoleLabels: Readonly<Record<MembershipRole, string>> = {
  OWNER: 'Owner',
  ADMIN: 'Admin',
  MEMBER: 'Member',
};

export const membershipRoleOptions: readonly DropdownOption<MembershipRole>[] =
  (Object.keys(membershipRoleLabels) as MembershipRole[]).map((value) => ({
    value,
    label: membershipRoleLabels[value],
  }));

export const organizationMembershipRoleOptions = membershipRoleOptions.filter(
  (option) => option.value !== 'MEMBER',
);
