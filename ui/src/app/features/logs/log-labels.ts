const EVENT_LABELS: Readonly<Record<string, string>> = {
  EVENT_TYPE_LOGIN_FAILED: 'Login failed',
};

const REASON_LABELS: Readonly<Record<string, string>> = {
  LOGIN_FAILURE_REASON_INVALID_CREDENTIALS: 'Invalid credentials',
  LOGIN_FAILURE_REASON_RATE_LIMITED: 'Rate limited',
};

const PARTICIPANT_LABELS: Readonly<Record<string, string>> = {
  ACTOR_TYPE_UNSPECIFIED: '',
  ACTOR_TYPE_USER: 'User',
  ACTOR_TYPE_APPLICATION: 'Application',
  ACTOR_TYPE_SYSTEM: 'System',
  ACTOR_TYPE_ANONYMOUS: 'Anonymous',
  TARGET_TYPE_UNSPECIFIED: '',
  TARGET_TYPE_USER: 'User',
  TARGET_TYPE_TENANT: 'Tenant',
  TARGET_TYPE_ORGANIZATION: 'Organization',
  TARGET_TYPE_OAUTH_CLIENT: 'OAuth client',
};

export function logEventLabel(eventType: string): string {
  return EVENT_LABELS[eventType] ?? eventType;
}

export function logReasonLabel(reason: string): string {
  return REASON_LABELS[reason] ?? reason;
}

export function logParticipantLabel(type: string | null): string {
  return type === null ? '' : PARTICIPANT_LABELS[type] ?? type;
}
