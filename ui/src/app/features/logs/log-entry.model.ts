export interface LoginFailedDetails {
  readonly reason: string;
}

export interface LogEntry {
  readonly eventId: string;
  readonly occurredAt: string;
  readonly eventType: string;
  readonly sourceService: string;
  readonly tenantId: string | null;
  readonly organizationId: string | null;
  readonly actorType: string | null;
  readonly actorId: string | null;
  readonly targetType: string | null;
  readonly targetId: string | null;
  readonly clientId: string | null;
  readonly correlationId: string | null;
  readonly ipAddress: string | null;
  readonly userAgent: string | null;
  readonly message: string;
  readonly details: LoginFailedDetails | null;
}
