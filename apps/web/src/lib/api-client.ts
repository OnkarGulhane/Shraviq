import { z } from "zod";

export const SystemHealthSchema = z.object({
  status: z.enum(["UP", "DEGRADED", "DOWN"]),
  service: z.string(),
  environment: z.string(),
  database: z.enum(["UP", "DOWN"]),
  timestampUtc: z.string(),
});

export type SystemHealth = z.infer<typeof SystemHealthSchema>;

export const MembershipSummarySchema = z.object({
  membershipId: z.string(),
  organizationId: z.string(),
  organizationName: z.string(),
  organizationCode: z.string(),
  timezone: z.string(),
  role: z.enum(["OWNER", "ADMIN", "MANAGER", "EMPLOYEE", "BILLING_USER"]),
  capabilities: z.array(z.string()),
  teamId: z.string().nullable(),
});

export type MembershipSummary = z.infer<typeof MembershipSummarySchema>;
export type OrganizationRole = MembershipSummary["role"];

export const UserSessionSchema = z.object({
  userId: z.string(),
  email: z.string(),
  fullName: z.string(),
  emailVerified: z.boolean(),
  activeOrganizationId: z.string().nullable(),
  activeRole: z
    .enum(["OWNER", "ADMIN", "MANAGER", "EMPLOYEE", "BILLING_USER"])
    .nullable(),
  capabilities: z.array(z.string()),
  memberships: z.array(MembershipSummarySchema),
});

export type UserSessionView = z.infer<typeof UserSessionSchema>;

export const AuthTokenResponseSchema = z.object({
  accessToken: z.string(),
  user: UserSessionSchema,
});

export type AuthTokenResponse = z.infer<typeof AuthTokenResponseSchema>;

export const OrganizationViewSchema = z.object({
  id: z.string(),
  organizationCode: z.string(),
  name: z.string(),
  industry: z.string().nullable(),
  teamSize: z.string().nullable(),
  website: z.string().nullable(),
  taxId: z.string().nullable(),
  addressLine: z.string().nullable(),
  city: z.string().nullable(),
  state: z.string().nullable(),
  country: z.string().nullable(),
  postalCode: z.string().nullable(),
  timezone: z.string(),
  locale: z.string(),
  currency: z.string(),
  workingStartTime: z.string(),
  workingEndTime: z.string(),
  breakDurationMinutes: z.number(),
  phoneMaskingEnabled: z.boolean(),
  recordingEnabled: z.boolean(),
  recordingConsentNotice: z.string(),
  recordingStorageQuotaBytes: z.number(),
  recordingRetentionDays: z.number(),
  status: z.string(),
  createdAt: z.string(),
  updatedAt: z.string(),
});

export type OrganizationView = z.infer<typeof OrganizationViewSchema>;

export const TeamViewSchema = z.object({
  id: z.string(),
  organizationId: z.string(),
  name: z.string(),
  description: z.string().nullable(),
  createdAt: z.string(),
});

export type TeamView = z.infer<typeof TeamViewSchema>;

export const MemberViewSchema = z.object({
  membershipId: z.string(),
  userId: z.string(),
  email: z.string(),
  fullName: z.string(),
  role: z.enum(["OWNER", "ADMIN", "MANAGER", "EMPLOYEE", "BILLING_USER"]),
  teamId: z.string().nullable(),
  managedTeamIds: z.array(z.string()),
  status: z.string(),
  createdAt: z.string(),
  updatedAt: z.string(),
});

export type MemberView = z.infer<typeof MemberViewSchema>;

export const InvitationViewSchema = z.object({
  id: z.string(),
  email: z.string(),
  role: z.enum(["OWNER", "ADMIN", "MANAGER", "EMPLOYEE", "BILLING_USER"]),
  teamId: z.string().nullable(),
  status: z.string(),
  expiresAt: z.string(),
  acceptedAt: z.string().nullable(),
  createdAt: z.string(),
});

export type InvitationView = z.infer<typeof InvitationViewSchema>;

export const AuditLogPageSchema = z.object({
  items: z.array(
    z.object({
      id: z.string(),
      actorUserId: z.string().nullable(),
      actorEmail: z.string().nullable(),
      action: z.string(),
      resourceType: z.string(),
      resourceId: z.string().nullable(),
      metadataJson: z.string(),
      correlationId: z.string().nullable(),
      createdAt: z.string(),
    }),
  ),
  page: z.number(),
  size: z.number(),
  totalElements: z.number(),
  totalPages: z.number(),
});

export type AuditLogPage = z.infer<typeof AuditLogPageSchema>;

export const ApiErrorSchema = z.object({
  code: z.string(),
  message: z.string(),
  status: z.number(),
  correlationId: z.string(),
  timestampUtc: z.string(),
  fieldErrors: z
    .array(z.object({ field: z.string(), reason: z.string() }))
    .optional(),
});

export class ApiClientError extends Error {
  readonly code: string;
  readonly status: number;
  readonly correlationId: string;
  readonly fieldErrors: Array<{ field: string; reason: string }>;

  constructor(
    message: string,
    code: string,
    status: number,
    correlationId: string,
    fieldErrors: Array<{ field: string; reason: string }> = [],
  ) {
    super(message);
    this.name = "ApiClientError";
    this.code = code;
    this.status = status;
    this.correlationId = correlationId;
    this.fieldErrors = fieldErrors;
  }
}

export function createCorrelationId(): string {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `web-${Date.now()}-${Math.random().toString(16).slice(2, 10)}`;
}

interface RequestOptions<T> {
  method?: "GET" | "POST" | "PATCH" | "PUT" | "DELETE";
  accessToken?: string | null;
  organizationId?: string | null;
  body?: unknown;
  includeCsrfHeader?: boolean;
  schema?: z.ZodType<T>;
  fallbackErrorMessage?: string;
}

export async function apiRequest<T>(
  apiBaseUrl: string,
  path: string,
  options: RequestOptions<T> = {},
): Promise<{ data: T; correlationId: string }> {
  const correlationId = createCorrelationId();
  const normalizedBase = apiBaseUrl.replace(/\/+$/, "");
  const headers: Record<string, string> = {
    Accept: "application/json",
    "X-Correlation-Id": correlationId,
  };

  if (options.body !== undefined) {
    headers["Content-Type"] = "application/json";
  }
  if (options.accessToken) {
    headers.Authorization = `Bearer ${options.accessToken}`;
  }
  if (options.organizationId) {
    headers["X-Organization-Id"] = options.organizationId;
  }
  if (options.includeCsrfHeader) {
    headers["X-Requested-With"] = "callos-web";
  }

  const response = await fetch(`${normalizedBase}${path}`, {
    method: options.method ?? "GET",
    headers,
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
    credentials: "include",
    cache: "no-store",
  });

  const responseCorrelationId =
    response.headers.get("X-Correlation-Id") ?? correlationId;

  if (response.status === 204) {
    return {
      data: undefined as T,
      correlationId: responseCorrelationId,
    };
  }

  const rawBody: unknown = await response.json().catch(() => null);

  if (!response.ok) {
    const parsedError = ApiErrorSchema.safeParse(rawBody);
    if (parsedError.success) {
      throw new ApiClientError(
        parsedError.data.message,
        parsedError.data.code,
        parsedError.data.status,
        parsedError.data.correlationId,
        parsedError.data.fieldErrors ?? [],
      );
    }
    throw new ApiClientError(
      options.fallbackErrorMessage ?? "Request failed",
      "API_UNREACHABLE",
      response.status,
      responseCorrelationId,
    );
  }

  const data = options.schema ? options.schema.parse(rawBody) : (rawBody as T);
  return {
    data,
    correlationId: responseCorrelationId,
  };
}

export async function fetchSystemHealth(apiBaseUrl: string): Promise<{
  health: SystemHealth;
  correlationId: string;
}> {
  const result = await apiRequest(apiBaseUrl, "/api/v1/system/health", {
    schema: SystemHealthSchema,
    fallbackErrorMessage: "Unable to verify backend API health",
  });
  return { health: result.data, correlationId: result.correlationId };
}

export async function registerUser(
  apiBaseUrl: string,
  payload: { email: string; fullName: string; password: string },
): Promise<AuthTokenResponse> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/auth/register", {
    method: "POST",
    body: payload,
    schema: AuthTokenResponseSchema,
  });
  return res.data;
}

export async function loginUser(
  apiBaseUrl: string,
  payload: { email: string; password: string; organizationId?: string },
): Promise<AuthTokenResponse> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/auth/login", {
    method: "POST",
    body: payload,
    schema: AuthTokenResponseSchema,
  });
  return res.data;
}

export async function refreshSession(apiBaseUrl: string): Promise<AuthTokenResponse> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/auth/refresh", {
    method: "POST",
    includeCsrfHeader: true,
    schema: AuthTokenResponseSchema,
  });
  return res.data;
}

export async function logoutSession(apiBaseUrl: string): Promise<void> {
  await apiRequest<void>(apiBaseUrl, "/api/v1/auth/logout", {
    method: "POST",
    includeCsrfHeader: true,
  });
}

export async function switchOrganization(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<AuthTokenResponse> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/auth/switch-organization", {
    method: "POST",
    accessToken,
    body: { organizationId },
    schema: AuthTokenResponseSchema,
  });
  return res.data;
}

export async function fetchMe(
  apiBaseUrl: string,
  accessToken: string,
  organizationId?: string | null,
): Promise<UserSessionView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/auth/me", {
    accessToken,
    organizationId,
    schema: UserSessionSchema,
  });
  return res.data;
}

export async function forgotPassword(
  apiBaseUrl: string,
  email: string,
): Promise<{ message: string }> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/auth/password/forgot", {
    method: "POST",
    body: { email },
    schema: z.object({ message: z.string() }),
  });
  return res.data;
}

export async function resetPassword(
  apiBaseUrl: string,
  payload: { token: string; newPassword: string },
): Promise<{ message: string }> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/auth/password/reset", {
    method: "POST",
    body: payload,
    schema: z.object({ message: z.string() }),
  });
  return res.data;
}

export async function changePassword(
  apiBaseUrl: string,
  accessToken: string,
  payload: { currentPassword: string; newPassword: string },
): Promise<AuthTokenResponse> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/auth/password/change", {
    method: "POST",
    accessToken,
    body: payload,
    schema: AuthTokenResponseSchema,
  });
  return res.data;
}

export async function createOrganization(
  apiBaseUrl: string,
  accessToken: string,
  payload: Record<string, unknown>,
): Promise<OrganizationView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/organizations", {
    method: "POST",
    accessToken,
    body: payload,
    schema: OrganizationViewSchema,
  });
  return res.data;
}

export async function fetchCurrentOrganization(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<OrganizationView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/organizations/current", {
    accessToken,
    organizationId,
    schema: OrganizationViewSchema,
  });
  return res.data;
}

export async function updateCurrentOrganization(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  payload: Record<string, unknown>,
): Promise<OrganizationView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/organizations/current", {
    method: "PATCH",
    accessToken,
    organizationId,
    body: payload,
    schema: OrganizationViewSchema,
  });
  return res.data;
}

export async function listTeams(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<TeamView[]> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/teams", {
    accessToken,
    organizationId,
    schema: z.array(TeamViewSchema),
  });
  return res.data;
}

export async function createTeam(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  payload: { name: string; description?: string },
): Promise<TeamView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/teams", {
    method: "POST",
    accessToken,
    organizationId,
    body: payload,
    schema: TeamViewSchema,
  });
  return res.data;
}

export async function updateTeam(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  teamId: string,
  payload: { name?: string; description?: string },
): Promise<TeamView> {
  const res = await apiRequest(apiBaseUrl, `/api/v1/teams/${teamId}`, {
    method: "PATCH",
    accessToken,
    organizationId,
    body: payload,
    schema: TeamViewSchema,
  });
  return res.data;
}

export async function listMembers(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<MemberView[]> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/members", {
    accessToken,
    organizationId,
    schema: z.array(MemberViewSchema),
  });
  return res.data;
}

export async function updateMember(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  membershipId: string,
  payload: Record<string, unknown>,
): Promise<MemberView> {
  const res = await apiRequest(apiBaseUrl, `/api/v1/members/${membershipId}`, {
    method: "PATCH",
    accessToken,
    organizationId,
    body: payload,
    schema: MemberViewSchema,
  });
  return res.data;
}

export async function listInvitations(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<InvitationView[]> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/members/invitations", {
    accessToken,
    organizationId,
    schema: z.array(InvitationViewSchema),
  });
  return res.data;
}

export async function createInvitation(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  payload: { email: string; role: OrganizationRole; teamId?: string | null },
): Promise<InvitationView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/members/invitations", {
    method: "POST",
    accessToken,
    organizationId,
    body: payload,
    schema: InvitationViewSchema,
  });
  return res.data;
}

export async function revokeInvitation(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  invitationId: string,
): Promise<InvitationView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/members/invitations/${invitationId}/revoke`,
    {
      method: "POST",
      accessToken,
      organizationId,
      schema: InvitationViewSchema,
    },
  );
  return res.data;
}

export async function acceptInvitation(
  apiBaseUrl: string,
  payload: { token: string; fullName?: string; password?: string },
  accessToken?: string | null,
): Promise<AuthTokenResponse> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/invitations/accept", {
    method: "POST",
    accessToken,
    body: payload,
    schema: AuthTokenResponseSchema,
  });
  return res.data;
}

export async function fetchAuditLogs(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  params: { page?: number; size?: number; action?: string; resourceType?: string } = {},
): Promise<AuditLogPage> {
  const query = new URLSearchParams();
  if (params.page !== undefined) query.set("page", String(params.page));
  if (params.size !== undefined) query.set("size", String(params.size));
  if (params.action) query.set("action", params.action);
  if (params.resourceType) query.set("resourceType", params.resourceType);
  const qs = query.toString();

  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/audit-logs${qs ? `?${qs}` : ""}`,
    {
      accessToken,
      organizationId,
      schema: AuditLogPageSchema,
    },
  );
  return res.data;
}

export const DeviceViewSchema = z.object({
  id: z.string(),
  organizationId: z.string(),
  userId: z.string(),
  employeeName: z.string(),
  employeeEmail: z.string(),
  appDeviceId: z.string(),
  model: z.string(),
  osVersion: z.string(),
  appVersion: z.string(),
  recordingCapable: z.boolean(),
  capabilityNotes: z.string().nullable(),
  status: z.string(),
  lastSeenAt: z.string().nullable(),
  lastSyncAt: z.string().nullable(),
  lastSyncErrorCategory: z.string().nullable(),
  lastSyncErrorMessage: z.string().nullable(),
  revokedAt: z.string().nullable(),
  createdAt: z.string(),
});

export type DeviceView = z.infer<typeof DeviceViewSchema>;

export const PairingTokenViewSchema = z.object({
  id: z.string(),
  pairingToken: z.string(),
  organizationCode: z.string(),
  organizationName: z.string(),
  targetUserId: z.string(),
  expiresAt: z.string(),
});

export type PairingTokenView = z.infer<typeof PairingTokenViewSchema>;

export const CallTypeEnum = z.enum([
  "INCOMING",
  "OUTGOING",
  "MISSED",
  "REJECTED",
  "BLOCKED",
  "UNKNOWN",
]);

export type CallType = z.infer<typeof CallTypeEnum>;

export const CallLogItemSchema = z.object({
  id: z.string(),
  eventTimestamp: z.string(),
  callType: CallTypeEnum,
  phoneNumber: z.string(),
  phoneNormalized: z.string().nullable(),
  phoneMasked: z.boolean(),
  contactId: z.string().nullable(),
  contactName: z.string().nullable(),
  employeeUserId: z.string(),
  employeeName: z.string(),
  durationSeconds: z.number().nullable(),
  source: z.string().nullable(),
  deviceId: z.string(),
  deviceModel: z.string(),
  recordingAvailable: z.boolean(),
  leadStatus: z.string().nullable(),
  nextFollowUpAt: z.string().nullable(),
  notesPreview: z.string().nullable(),
  dealStatus: z.string().nullable(),
});

export type CallLogItem = z.infer<typeof CallLogItemSchema>;

export const CallLogsPageSchema = z.object({
  items: z.array(CallLogItemSchema),
  page: z.number(),
  size: z.number(),
  totalElements: z.number(),
  totalPages: z.number(),
  hasEnrolledDevice: z.boolean(),
  phoneMaskingApplied: z.boolean(),
});

export type CallLogsPageResponse = z.infer<typeof CallLogsPageSchema>;

export const AmendmentViewSchema = z.object({
  id: z.string(),
  fieldName: z.string(),
  previousValue: z.string().nullable(),
  amendedValue: z.string(),
  reason: z.string(),
  amendedByUserId: z.string(),
  amendedByName: z.string(),
  createdAt: z.string(),
});

export type AmendmentView = z.infer<typeof AmendmentViewSchema>;

export const CallDetailViewSchema = z.object({
  id: z.string(),
  clientEventUuid: z.string(),
  callType: CallTypeEnum,
  phoneNumber: z.string(),
  phoneNormalized: z.string().nullable(),
  phoneMasked: z.boolean(),
  eventTimestamp: z.string(),
  deviceTimezoneOffset: z.string().nullable(),
  durationSeconds: z.number().nullable(),
  source: z.string().nullable(),
  syncSource: z.string(),
  schemaVersion: z.string(),
  employeeUserId: z.string(),
  employeeName: z.string(),
  employeeEmail: z.string(),
  deviceId: z.string(),
  deviceModel: z.string(),
  deviceOsVersion: z.string(),
  contactId: z.string().nullable(),
  contactName: z.string().nullable(),
  leadStatus: z.string().nullable(),
  dealStatus: z.string().nullable(),
  notesPreview: z.string().nullable(),
  recordingAvailable: z.boolean(),
  ingestedAt: z.string(),
  amendments: z.array(AmendmentViewSchema),
});

export type CallDetailView = z.infer<typeof CallDetailViewSchema>;

export interface CallLogFilterParams {
  search?: string;
  from?: string;
  to?: string;
  employeeId?: string;
  callType?: CallType | "";
  deviceId?: string;
  recordingAvailable?: boolean | "";
  leadStatus?: string;
  dealStatus?: string;
  page?: number;
  size?: number;
  sortBy?: string;
  sortDir?: "asc" | "desc";
}

function buildCallQueryParams(params: CallLogFilterParams): string {
  const query = new URLSearchParams();
  if (params.search) query.set("search", params.search);
  if (params.from) query.set("from", params.from);
  if (params.to) query.set("to", params.to);
  if (params.employeeId) query.set("employeeId", params.employeeId);
  if (params.callType) query.set("callType", params.callType);
  if (params.deviceId) query.set("deviceId", params.deviceId);
  if (params.recordingAvailable !== undefined && params.recordingAvailable !== "") {
    query.set("recordingAvailable", String(params.recordingAvailable));
  }
  if (params.leadStatus) query.set("leadStatus", params.leadStatus);
  if (params.dealStatus) query.set("dealStatus", params.dealStatus);
  if (params.page !== undefined) query.set("page", String(params.page));
  if (params.size !== undefined) query.set("size", String(params.size));
  if (params.sortBy) query.set("sortBy", params.sortBy);
  if (params.sortDir) query.set("sortDir", params.sortDir);
  const qs = query.toString();
  return qs ? `?${qs}` : "";
}

export async function listDevices(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<DeviceView[]> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/devices", {
    accessToken,
    organizationId,
    schema: z.array(DeviceViewSchema),
  });
  return res.data;
}

export async function createPairingToken(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  targetUserId?: string,
): Promise<PairingTokenView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/devices/pairing-tokens", {
    method: "POST",
    accessToken,
    organizationId,
    body: targetUserId ? { targetUserId } : {},
    schema: PairingTokenViewSchema,
  });
  return res.data;
}

export async function revokeDevice(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  deviceId: string,
): Promise<DeviceView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/devices/${deviceId}/revoke`,
    {
      method: "POST",
      accessToken,
      organizationId,
      schema: DeviceViewSchema,
    },
  );
  return res.data;
}

export async function fetchCallEvents(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  params: CallLogFilterParams = {},
): Promise<CallLogsPageResponse> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/call-events${buildCallQueryParams(params)}`,
    {
      accessToken,
      organizationId,
      schema: CallLogsPageSchema,
    },
  );
  return res.data;
}

export async function fetchCallDetail(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  callEventId: string,
): Promise<CallDetailView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/call-events/${callEventId}`,
    {
      accessToken,
      organizationId,
      schema: CallDetailViewSchema,
    },
  );
  return res.data;
}

export async function addCallAmendment(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  callEventId: string,
  payload: { fieldName: string; amendedValue: string; reason: string },
): Promise<AmendmentView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/call-events/${callEventId}/amendments`,
    {
      method: "POST",
      accessToken,
      organizationId,
      body: payload,
      schema: AmendmentViewSchema,
    },
  );
  return res.data;
}

export async function exportCallLogsCsvBlob(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  params: CallLogFilterParams = {},
): Promise<Blob> {
  const correlationId = createCorrelationId();
  const normalizedBase = apiBaseUrl.replace(/\/+$/, "");
  const response = await fetch(
    `${normalizedBase}/api/v1/call-events/export${buildCallQueryParams(params)}`,
    {
      method: "GET",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "X-Organization-Id": organizationId,
        "X-Correlation-Id": correlationId,
      },
      credentials: "include",
      cache: "no-store",
    },
  );

  if (!response.ok) {
    const rawBody: unknown = await response.json().catch(() => null);
    const parsedError = ApiErrorSchema.safeParse(rawBody);
    if (parsedError.success) {
      throw new ApiClientError(
        parsedError.data.message,
        parsedError.data.code,
        parsedError.data.status,
        parsedError.data.correlationId,
      );
    }
    throw new ApiClientError(
      "Unable to export call logs",
      "EXPORT_FAILED",
      response.status,
      response.headers.get("X-Correlation-Id") ?? correlationId,
    );
  }

  return response.blob();
}

// ---------- Phase 4: CRM Contacts, Lead Statuses, Follow-ups, Opportunities ----------

export const LeadStatusViewSchema = z.object({
  id: z.string(),
  code: z.string(),
  label: z.string(),
  colorToken: z.string(),
  sortOrder: z.number(),
  isDefault: z.boolean(),
  active: z.boolean(),
});
export type LeadStatusView = z.infer<typeof LeadStatusViewSchema>;

export const ContactPhoneViewSchema = z.object({
  id: z.string(),
  label: z.string(),
  phoneNumber: z.string(),
  phoneNormalized: z.string().nullable(),
  isPrimary: z.boolean(),
});
export type ContactPhoneView = z.infer<typeof ContactPhoneViewSchema>;

export const DuplicateCandidateSchema = z.object({
  id: z.string(),
  fullName: z.string(),
  primaryPhone: z.string().nullable(),
  email: z.string().nullable(),
  leadStatus: z.string(),
  matchReason: z.string(),
});
export type DuplicateCandidateView = z.infer<typeof DuplicateCandidateSchema>;

export const NoteViewSchema = z.object({
  id: z.string(),
  contactId: z.string().nullable(),
  callEventId: z.string().nullable(),
  authorUserId: z.string(),
  authorName: z.string(),
  body: z.string(),
  createdAt: z.string(),
});
export type NoteView = z.infer<typeof NoteViewSchema>;

export const TimelineItemSchema = z.object({
  id: z.string(),
  type: z.string(),
  title: z.string(),
  detail: z.string(),
  actorName: z.string(),
  timestamp: z.string(),
});
export type TimelineItemView = z.infer<typeof TimelineItemSchema>;

export const DealSummaryForContactSchema = z.object({
  id: z.string(),
  title: z.string(),
  status: z.string(),
  amount: z.number(),
  currency: z.string(),
  lastActivityAt: z.string(),
  actualCloseAt: z.string().nullable(),
});

export const ContactSummarySchema = z.object({
  id: z.string(),
  ownerUserId: z.string().nullable(),
  ownerName: z.string(),
  fullName: z.string(),
  primaryPhone: z.string().nullable(),
  primaryPhoneNormalized: z.string().nullable(),
  phoneMasked: z.boolean(),
  email: z.string().nullable(),
  company: z.string().nullable(),
  source: z.string().nullable(),
  leadStatus: z.string(),
  tags: z.array(z.string()),
  customFields: z.record(z.string(), z.string()),
  createdAt: z.string(),
  updatedAt: z.string(),
});
export type ContactSummaryView = z.infer<typeof ContactSummarySchema>;

export const ContactsPageSchema = z.object({
  items: z.array(ContactSummarySchema),
  page: z.number(),
  size: z.number(),
  totalElements: z.number(),
  totalPages: z.number(),
  phoneMaskingApplied: z.boolean(),
});
export type ContactsPageResponse = z.infer<typeof ContactsPageSchema>;

export const ContactDetailSchema = z.object({
  id: z.string(),
  organizationId: z.string(),
  ownerUserId: z.string().nullable(),
  ownerName: z.string(),
  fullName: z.string(),
  primaryPhone: z.string().nullable(),
  primaryPhoneNormalized: z.string().nullable(),
  phoneMasked: z.boolean(),
  email: z.string().nullable(),
  company: z.string().nullable(),
  source: z.string().nullable(),
  leadStatus: z.string(),
  tags: z.array(z.string()),
  customFields: z.record(z.string(), z.string()),
  phones: z.array(ContactPhoneViewSchema),
  duplicateCandidates: z.array(DuplicateCandidateSchema),
  notes: z.array(NoteViewSchema),
  deals: z.array(DealSummaryForContactSchema),
  timeline: z.array(TimelineItemSchema),
  createdAt: z.string(),
  updatedAt: z.string(),
});
export type ContactDetailView = z.infer<typeof ContactDetailSchema>;

export const FollowUpStatusEnum = z.enum(["PENDING", "COMPLETED", "CANCELLED"]);
export type FollowUpStatus = z.infer<typeof FollowUpStatusEnum>;

export const FollowUpViewSchema = z.object({
  id: z.string(),
  contactId: z.string().nullable(),
  contactName: z.string().nullable(),
  callEventId: z.string().nullable(),
  ownerUserId: z.string(),
  ownerName: z.string(),
  title: z.string(),
  notes: z.string().nullable(),
  dueAt: z.string(),
  status: FollowUpStatusEnum,
  overdue: z.boolean(),
  completedAt: z.string().nullable(),
  createdAt: z.string(),
});
export type FollowUpView = z.infer<typeof FollowUpViewSchema>;

export const FollowUpsPageSchema = z.object({
  items: z.array(FollowUpViewSchema),
  page: z.number(),
  size: z.number(),
  totalElements: z.number(),
  totalPages: z.number(),
});
export type FollowUpsPageResponse = z.infer<typeof FollowUpsPageSchema>;

export const OpportunityStatusEnum = z.enum([
  "OPEN",
  "CLOSED_WON",
  "CLOSED_LOST",
  "REOPENED",
]);
export type OpportunityStatus = z.infer<typeof OpportunityStatusEnum>;

export const StatusHistoryViewSchema = z.object({
  id: z.string(),
  previousStatus: z.string().nullable(),
  newStatus: z.string(),
  reason: z.string().nullable(),
  changedByUserId: z.string(),
  changedByName: z.string(),
  changedAt: z.string(),
});
export type StatusHistoryView = z.infer<typeof StatusHistoryViewSchema>;

export const OpportunityListItemSchema = z.object({
  id: z.string(),
  contactId: z.string(),
  contactName: z.string(),
  contactPhone: z.string().nullable(),
  phoneMasked: z.boolean(),
  ownerUserId: z.string(),
  ownerName: z.string(),
  title: z.string(),
  status: OpportunityStatusEnum,
  amount: z.number(),
  currency: z.string(),
  expectedCloseDate: z.string().nullable(),
  actualCloseAt: z.string().nullable(),
  closeReason: z.string().nullable(),
  closeCount: z.number(),
  totalCalls: z.number(),
  totalDurationSeconds: z.number(),
  lastCallAt: z.string().nullable(),
  lastActivityAt: z.string(),
  createdAt: z.string(),
});
export type OpportunityListItem = z.infer<typeof OpportunityListItemSchema>;

export const OpportunitySummaryMetricsSchema = z.object({
  totalClients: z.number(),
  totalDeals: z.number(),
  openDeals: z.number(),
  closedWonDeals: z.number(),
  closedLostDeals: z.number(),
  closedDeals: z.number(),
  reopenedDeals: z.number(),
  conversionRatePercent: z.number(),
  totalPipelineValue: z.number(),
  closedWonValue: z.number(),
  currency: z.string(),
});
export type OpportunitySummaryMetrics = z.infer<typeof OpportunitySummaryMetricsSchema>;

export const OpportunitiesPageSchema = z.object({
  items: z.array(OpportunityListItemSchema),
  page: z.number(),
  size: z.number(),
  totalElements: z.number(),
  totalPages: z.number(),
  dateBasis: z.string(),
  phoneMaskingApplied: z.boolean(),
  summary: OpportunitySummaryMetricsSchema,
});
export type OpportunitiesPageResponse = z.infer<typeof OpportunitiesPageSchema>;

export const OpportunityDetailSchema = z.object({
  id: z.string(),
  contactId: z.string(),
  contactName: z.string(),
  contactPhone: z.string().nullable(),
  phoneMasked: z.boolean(),
  ownerUserId: z.string(),
  ownerName: z.string(),
  title: z.string(),
  status: OpportunityStatusEnum,
  amount: z.number(),
  currency: z.string(),
  expectedCloseDate: z.string().nullable(),
  actualCloseAt: z.string().nullable(),
  closeReason: z.string().nullable(),
  notes: z.string().nullable(),
  closeCount: z.number(),
  lastActivityAt: z.string(),
  createdAt: z.string(),
  history: z.array(StatusHistoryViewSchema),
});
export type OpportunityDetailView = z.infer<typeof OpportunityDetailSchema>;

export async function listLeadStatuses(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  includeInactive = false,
): Promise<LeadStatusView[]> {
  const qs = includeInactive ? "?includeInactive=true" : "";
  const res = await apiRequest(apiBaseUrl, `/api/v1/lead-statuses${qs}`, {
    accessToken,
    organizationId,
    schema: z.array(LeadStatusViewSchema),
  });
  return res.data;
}

export async function createLeadStatus(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  payload: { label: string; code?: string; colorToken?: string; sortOrder?: number },
): Promise<LeadStatusView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/lead-statuses", {
    method: "POST",
    accessToken,
    organizationId,
    body: payload,
    schema: LeadStatusViewSchema,
  });
  return res.data;
}

export async function updateLeadStatus(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  statusId: string,
  payload: { label?: string; colorToken?: string; sortOrder?: number; active?: boolean },
): Promise<LeadStatusView> {
  const res = await apiRequest(apiBaseUrl, `/api/v1/lead-statuses/${statusId}`, {
    method: "PATCH",
    accessToken,
    organizationId,
    body: payload,
    schema: LeadStatusViewSchema,
  });
  return res.data;
}

export async function listContacts(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  params: {
    search?: string;
    ownerUserId?: string;
    leadStatus?: string;
    page?: number;
    size?: number;
    sortBy?: string;
    sortDir?: "asc" | "desc";
  } = {},
): Promise<ContactsPageResponse> {
  const query = new URLSearchParams();
  if (params.search) query.set("search", params.search);
  if (params.ownerUserId) query.set("ownerUserId", params.ownerUserId);
  if (params.leadStatus) query.set("leadStatus", params.leadStatus);
  if (params.page !== undefined) query.set("page", String(params.page));
  if (params.size !== undefined) query.set("size", String(params.size));
  if (params.sortBy) query.set("sortBy", params.sortBy);
  if (params.sortDir) query.set("sortDir", params.sortDir);
  const qs = query.toString();
  const res = await apiRequest(apiBaseUrl, `/api/v1/contacts${qs ? `?${qs}` : ""}`, {
    accessToken,
    organizationId,
    schema: ContactsPageSchema,
  });
  return res.data;
}

export async function createContact(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  payload: {
    fullName: string;
    phones: Array<{ label?: string; phoneNumber: string; isPrimary?: boolean }>;
    email?: string;
    company?: string;
    source?: string;
    leadStatus?: string;
    ownerUserId?: string;
    tags?: string[];
    customFields?: Record<string, string>;
    linkCallEventId?: string;
  },
): Promise<ContactDetailView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/contacts", {
    method: "POST",
    accessToken,
    organizationId,
    body: payload,
    schema: ContactDetailSchema,
  });
  return res.data;
}

export async function getContactDetail(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  contactId: string,
): Promise<ContactDetailView> {
  const res = await apiRequest(apiBaseUrl, `/api/v1/contacts/${contactId}`, {
    accessToken,
    organizationId,
    schema: ContactDetailSchema,
  });
  return res.data;
}

export async function updateContact(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  contactId: string,
  payload: Record<string, unknown>,
): Promise<ContactDetailView> {
  const res = await apiRequest(apiBaseUrl, `/api/v1/contacts/${contactId}`, {
    method: "PATCH",
    accessToken,
    organizationId,
    body: payload,
    schema: ContactDetailSchema,
  });
  return res.data;
}

export async function mergeContacts(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  targetContactId: string,
  payload: { sourceContactId: string; reason?: string },
): Promise<ContactDetailView> {
  const res = await apiRequest(apiBaseUrl, `/api/v1/contacts/${targetContactId}/merge`, {
    method: "POST",
    accessToken,
    organizationId,
    body: payload,
    schema: ContactDetailSchema,
  });
  return res.data;
}

export async function addContactNote(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  contactId: string,
  payload: { body: string; callEventId?: string },
): Promise<NoteView> {
  const res = await apiRequest(apiBaseUrl, `/api/v1/contacts/${contactId}/notes`, {
    method: "POST",
    accessToken,
    organizationId,
    body: payload,
    schema: NoteViewSchema,
  });
  return res.data;
}

export async function linkCallContact(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  callEventId: string,
  contactId: string,
): Promise<void> {
  await apiRequest<void>(apiBaseUrl, `/api/v1/call-events/${callEventId}/contact`, {
    method: "PUT",
    accessToken,
    organizationId,
    body: { contactId },
  });
}

export async function updateCallLeadStatus(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  callEventId: string,
  leadStatus: string,
): Promise<void> {
  await apiRequest<void>(apiBaseUrl, `/api/v1/call-events/${callEventId}/lead-status`, {
    method: "PUT",
    accessToken,
    organizationId,
    body: { leadStatus },
  });
}

export async function listCallNotes(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  callEventId: string,
): Promise<NoteView[]> {
  const res = await apiRequest(apiBaseUrl, `/api/v1/call-events/${callEventId}/notes`, {
    accessToken,
    organizationId,
    schema: z.array(NoteViewSchema),
  });
  return res.data;
}

export async function addCallNote(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  callEventId: string,
  body: string,
): Promise<NoteView> {
  const res = await apiRequest(apiBaseUrl, `/api/v1/call-events/${callEventId}/notes`, {
    method: "POST",
    accessToken,
    organizationId,
    body: { body },
    schema: NoteViewSchema,
  });
  return res.data;
}

export async function listFollowUps(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  params: {
    status?: FollowUpStatus | "";
    ownerUserId?: string;
    contactId?: string;
    dueFrom?: string;
    dueTo?: string;
    overdueOnly?: boolean;
    page?: number;
    size?: number;
  } = {},
): Promise<FollowUpsPageResponse> {
  const query = new URLSearchParams();
  if (params.status) query.set("status", params.status);
  if (params.ownerUserId) query.set("ownerUserId", params.ownerUserId);
  if (params.contactId) query.set("contactId", params.contactId);
  if (params.dueFrom) query.set("dueFrom", params.dueFrom);
  if (params.dueTo) query.set("dueTo", params.dueTo);
  if (params.overdueOnly !== undefined) query.set("overdueOnly", String(params.overdueOnly));
  if (params.page !== undefined) query.set("page", String(params.page));
  if (params.size !== undefined) query.set("size", String(params.size));
  const qs = query.toString();
  const res = await apiRequest(apiBaseUrl, `/api/v1/follow-ups${qs ? `?${qs}` : ""}`, {
    accessToken,
    organizationId,
    schema: FollowUpsPageSchema,
  });
  return res.data;
}

export async function createFollowUp(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  payload: {
    contactId?: string;
    callEventId?: string;
    ownerUserId?: string;
    title: string;
    notes?: string;
    dueAt: string;
  },
): Promise<FollowUpView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/follow-ups", {
    method: "POST",
    accessToken,
    organizationId,
    body: payload,
    schema: FollowUpViewSchema,
  });
  return res.data;
}

export async function updateFollowUp(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  followUpId: string,
  payload: {
    title?: string;
    notes?: string;
    dueAt?: string;
    ownerUserId?: string;
    status?: FollowUpStatus;
  },
): Promise<FollowUpView> {
  const res = await apiRequest(apiBaseUrl, `/api/v1/follow-ups/${followUpId}`, {
    method: "PATCH",
    accessToken,
    organizationId,
    body: payload,
    schema: FollowUpViewSchema,
  });
  return res.data;
}

export async function listOpportunities(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  params: {
    ownerUserId?: string;
    status?: OpportunityStatus | "";
    from?: string;
    to?: string;
    dateBasis?: string;
    search?: string;
    page?: number;
    size?: number;
    sortBy?: string;
    sortDir?: "asc" | "desc";
  } = {},
): Promise<OpportunitiesPageResponse> {
  const query = new URLSearchParams();
  if (params.ownerUserId) query.set("ownerUserId", params.ownerUserId);
  if (params.status) query.set("status", params.status);
  if (params.from) query.set("from", params.from);
  if (params.to) query.set("to", params.to);
  if (params.dateBasis) query.set("dateBasis", params.dateBasis);
  if (params.search) query.set("search", params.search);
  if (params.page !== undefined) query.set("page", String(params.page));
  if (params.size !== undefined) query.set("size", String(params.size));
  if (params.sortBy) query.set("sortBy", params.sortBy);
  if (params.sortDir) query.set("sortDir", params.sortDir);
  const qs = query.toString();
  const res = await apiRequest(apiBaseUrl, `/api/v1/opportunities${qs ? `?${qs}` : ""}`, {
    accessToken,
    organizationId,
    schema: OpportunitiesPageSchema,
  });
  return res.data;
}

export async function createOpportunity(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  payload: {
    contactId: string;
    ownerUserId?: string;
    title: string;
    amount: number;
    currency?: string;
    expectedCloseDate?: string;
    notes?: string;
  },
): Promise<OpportunityDetailView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/opportunities", {
    method: "POST",
    accessToken,
    organizationId,
    body: payload,
    schema: OpportunityDetailSchema,
  });
  return res.data;
}

export async function getOpportunityDetail(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  opportunityId: string,
): Promise<OpportunityDetailView> {
  const res = await apiRequest(apiBaseUrl, `/api/v1/opportunities/${opportunityId}`, {
    accessToken,
    organizationId,
    schema: OpportunityDetailSchema,
  });
  return res.data;
}

export async function closeOpportunity(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  opportunityId: string,
  payload: {
    outcome: "CLOSED_WON" | "CLOSED_LOST";
    closeReason: string;
    amount?: number;
  },
): Promise<OpportunityDetailView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/opportunities/${opportunityId}/close`,
    {
      method: "POST",
      accessToken,
      organizationId,
      body: payload,
      schema: OpportunityDetailSchema,
    },
  );
  return res.data;
}

export async function reopenOpportunity(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  opportunityId: string,
  payload: { reason: string },
): Promise<OpportunityDetailView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/opportunities/${opportunityId}/reopen`,
    {
      method: "POST",
      accessToken,
      organizationId,
      body: payload,
      schema: OpportunityDetailSchema,
    },
  );
  return res.data;
}

// ---------- Phase 5: Reports, Excluded Phone Numbers, Async CSV/XLSX Exports ----------

export const ExcludedNumberViewSchema = z.object({
  id: z.string(),
  phoneOriginal: z.string(),
  phoneNormalized: z.string().nullable(),
  reason: z.string().nullable(),
  createdByUserId: z.string(),
  createdByName: z.string(),
  createdAt: z.string(),
});
export type ExcludedNumberView = z.infer<typeof ExcludedNumberViewSchema>;

export const AggregateMetricsSchema = z.object({
  totalCalls: z.number(),
  connectedCalls: z.number(),
  neverAttendedCount: z.number(),
  notPickedUpByClientCount: z.number(),
  uniqueClients: z.number(),
  totalDurationSeconds: z.number(),
  avgConnectedDurationSeconds: z.number(),
  workingHoursCalls: z.number(),
  workingHoursDurationSeconds: z.number(),
  nonWorkingHoursCalls: z.number(),
  nonWorkingHoursDurationSeconds: z.number(),
});

export const CallTypeSummaryRowSchema = z.object({
  callType: CallTypeEnum,
  count: z.number(),
  totalDurationSeconds: z.number(),
});

export const EmployeeSummaryRowSchema = z.object({
  employeeUserId: z.string(),
  employeeName: z.string(),
  totalCalls: z.number(),
  totalDurationSeconds: z.number(),
  connectedCalls: z.number(),
  avgConnectedDurationSeconds: z.number(),
  neverAttendedCount: z.number(),
  notPickedUpByClientCount: z.number(),
  uniqueClients: z.number(),
  workingHoursCalls: z.number(),
  workingHoursDurationSeconds: z.number(),
  nonWorkingHoursCalls: z.number(),
  nonWorkingHoursDurationSeconds: z.number(),
  incomingCalls: z.number(),
  outgoingCalls: z.number(),
  missedCalls: z.number(),
  rejectedCalls: z.number(),
  blockedCalls: z.number(),
});

export const DayBreakdownRowSchema = z.object({
  date: z.string(),
  totalCalls: z.number(),
  connectedCalls: z.number(),
  totalDurationSeconds: z.number(),
});

export const HourBreakdownRowSchema = z.object({
  hour: z.number(),
  hourLabel: z.string(),
  totalCalls: z.number(),
  connectedCalls: z.number(),
  totalDurationSeconds: z.number(),
});

export const MonthBreakdownRowSchema = z.object({
  month: z.string(),
  totalCalls: z.number(),
  connectedCalls: z.number(),
  totalDurationSeconds: z.number(),
  uniqueClients: z.number(),
});

export const ReportCallItemSchema = z.object({
  callEventId: z.string(),
  eventTimestamp: z.string(),
  callType: CallTypeEnum,
  phoneNumber: z.string(),
  contactName: z.string().nullable(),
  employeeName: z.string(),
});

export const UniqueClientRowSchema = z.object({
  clientKey: z.string(),
  displayName: z.string(),
  phoneNumber: z.string(),
  totalCalls: z.number(),
  connectedCalls: z.number(),
  totalDurationSeconds: z.number(),
  lastCallAt: z.string(),
});

export const SummaryReportResponseSchema = z.object({
  timezone: z.string(),
  workingWindowDescription: z.string(),
  excludedNumbersApplied: z.boolean(),
  excludedCallsOmitted: z.number(),
  phoneMaskingApplied: z.boolean(),
  kpis: AggregateMetricsSchema,
  callTypeBreakdown: z.array(CallTypeSummaryRowSchema),
  employeeSummaries: z.array(EmployeeSummaryRowSchema),
  dayWiseBreakdown: z.array(DayBreakdownRowSchema),
  hourlyBreakdown: z.array(HourBreakdownRowSchema),
  monthlyBreakdown: z.array(MonthBreakdownRowSchema),
  neverAttendedCalls: z.array(ReportCallItemSchema),
  notPickedUpCalls: z.array(ReportCallItemSchema),
  uniqueClientsList: z.array(UniqueClientRowSchema),
});
export type SummaryReportResponse = z.infer<typeof SummaryReportResponseSchema>;

export const CallHistoryItemSchema = z.object({
  id: z.string(),
  eventTimestamp: z.string(),
  callType: CallTypeEnum,
  phoneNumber: z.string(),
  contactName: z.string().nullable(),
  employeeUserId: z.string(),
  employeeName: z.string(),
  durationSeconds: z.number().nullable(),
  source: z.string().nullable(),
  deviceModel: z.string(),
  connected: z.boolean(),
  insideWorkingHours: z.boolean(),
  leadStatus: z.string().nullable(),
  dealStatus: z.string().nullable(),
});

export const CallHistoryReportPageSchema = z.object({
  items: z.array(CallHistoryItemSchema),
  page: z.number(),
  size: z.number(),
  totalElements: z.number(),
  totalPages: z.number(),
  timezone: z.string(),
  excludedCallsOmitted: z.number(),
  phoneMaskingApplied: z.boolean(),
});
export type CallHistoryReportPage = z.infer<typeof CallHistoryReportPageSchema>;

export const ExportJobStatusEnum = z.enum([
  "QUEUED",
  "PROCESSING",
  "COMPLETED",
  "FAILED",
  "EXPIRED",
]);
export const ExportFormatEnum = z.enum(["CSV", "XLSX"]);
export const ExportTypeEnum = z.enum(["CALL_HISTORY_REPORT", "SUMMARY_REPORT"]);

export const ExportJobViewSchema = z.object({
  id: z.string(),
  exportType: ExportTypeEnum,
  format: ExportFormatEnum,
  status: ExportJobStatusEnum,
  rowCount: z.number(),
  fileName: z.string().nullable(),
  requestedByUserId: z.string(),
  requestedByName: z.string(),
  errorCategory: z.string().nullable(),
  errorMessage: z.string().nullable(),
  expiresAt: z.string().nullable(),
  completedAt: z.string().nullable(),
  createdAt: z.string(),
});
export type ExportJobView = z.infer<typeof ExportJobViewSchema>;

export const DownloadUrlViewSchema = z.object({
  downloadUrl: z.string(),
  fileName: z.string().nullable(),
  expiresAt: z.string().nullable(),
});

export interface ReportFilterParams {
  fromDate?: string;
  toDate?: string;
  employeeId?: string;
  callType?: CallType | "";
  excludeNumbers?: boolean;
  page?: number;
  size?: number;
}

function buildReportQueryParams(params: ReportFilterParams): string {
  const query = new URLSearchParams();
  if (params.fromDate) query.set("fromDate", params.fromDate);
  if (params.toDate) query.set("toDate", params.toDate);
  if (params.employeeId) query.set("employeeId", params.employeeId);
  if (params.callType) query.set("callType", params.callType);
  if (params.excludeNumbers !== undefined) {
    query.set("excludeNumbers", String(params.excludeNumbers));
  }
  if (params.page !== undefined) query.set("page", String(params.page));
  if (params.size !== undefined) query.set("size", String(params.size));
  const qs = query.toString();
  return qs ? `?${qs}` : "";
}

export async function fetchSummaryReport(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  params: ReportFilterParams = {},
): Promise<SummaryReportResponse> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/reports/summary${buildReportQueryParams(params)}`,
    {
      accessToken,
      organizationId,
      schema: SummaryReportResponseSchema,
    },
  );
  return res.data;
}

export async function fetchCallHistoryReport(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  params: ReportFilterParams = {},
): Promise<CallHistoryReportPage> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/reports/call-history${buildReportQueryParams(params)}`,
    {
      accessToken,
      organizationId,
      schema: CallHistoryReportPageSchema,
    },
  );
  return res.data;
}

export async function listExcludedNumbers(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<ExcludedNumberView[]> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/reports/excluded-numbers", {
    accessToken,
    organizationId,
    schema: z.array(ExcludedNumberViewSchema),
  });
  return res.data;
}

export async function addExcludedNumber(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  payload: { phoneNumber: string; reason?: string },
): Promise<ExcludedNumberView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/reports/excluded-numbers", {
    method: "POST",
    accessToken,
    organizationId,
    body: payload,
    schema: ExcludedNumberViewSchema,
  });
  return res.data;
}

export async function removeExcludedNumber(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  exclusionId: string,
): Promise<void> {
  await apiRequest<void>(
    apiBaseUrl,
    `/api/v1/reports/excluded-numbers/${exclusionId}`,
    {
      method: "DELETE",
      accessToken,
      organizationId,
    },
  );
}

export async function requestReportExport(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  payload: {
    exportType: "CALL_HISTORY_REPORT" | "SUMMARY_REPORT";
    format: "CSV" | "XLSX";
    fromDate?: string;
    toDate?: string;
    employeeId?: string;
    callType?: CallType | "";
    excludeNumbers?: boolean;
    forceAsync?: boolean;
  },
): Promise<
  | { kind: "immediate"; blob: Blob; fileName: string }
  | { kind: "queued"; job: ExportJobView }
> {
  const correlationId = createCorrelationId();
  const normalizedBase = apiBaseUrl.replace(/\/+$/, "");
  const response = await fetch(`${normalizedBase}/api/v1/exports/reports`, {
    method: "POST",
    headers: {
      Accept: "application/json",
      "Content-Type": "application/json",
      Authorization: `Bearer ${accessToken}`,
      "X-Organization-Id": organizationId,
      "X-Correlation-Id": correlationId,
    },
    body: JSON.stringify({
      ...payload,
      callType: payload.callType || undefined,
      employeeId: payload.employeeId || undefined,
      fromDate: payload.fromDate || undefined,
      toDate: payload.toDate || undefined,
    }),
    credentials: "include",
    cache: "no-store",
  });

  if (response.status === 202) {
    const json: unknown = await response.json();
    return { kind: "queued", job: ExportJobViewSchema.parse(json) };
  }

  if (!response.ok) {
    const rawBody: unknown = await response.json().catch(() => null);
    const parsedError = ApiErrorSchema.safeParse(rawBody);
    if (parsedError.success) {
      throw new ApiClientError(
        parsedError.data.message,
        parsedError.data.code,
        parsedError.data.status,
        parsedError.data.correlationId,
      );
    }
    throw new ApiClientError(
      "Unable to generate report export",
      "EXPORT_FAILED",
      response.status,
      response.headers.get("X-Correlation-Id") ?? correlationId,
    );
  }

  const disposition = response.headers.get("Content-Disposition") ?? "";
  const match = disposition.match(/filename="([^"]+)"/);
  const ext = payload.format.toLowerCase();
  const fileName = match?.[1] ?? `report.${ext}`;
  return { kind: "immediate", blob: await response.blob(), fileName };
}

export async function listExportJobs(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<ExportJobView[]> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/exports", {
    accessToken,
    organizationId,
    schema: z.array(ExportJobViewSchema),
  });
  return res.data;
}

export async function triggerPendingExportProcessing(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<void> {
  await apiRequest<void>(apiBaseUrl, "/api/v1/exports/process-pending", {
    method: "POST",
    accessToken,
    organizationId,
  });
}

export async function downloadQueuedExportBlob(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  jobId: string,
): Promise<{ blob: Blob; fileName: string }> {
  const urlMeta = await apiRequest(
    apiBaseUrl,
    `/api/v1/exports/${jobId}/download-url`,
    {
      method: "POST",
      accessToken,
      organizationId,
      schema: DownloadUrlViewSchema,
    },
  );
  const correlationId = createCorrelationId();
  const normalizedBase = apiBaseUrl.replace(/\/+$/, "");
  const response = await fetch(`${normalizedBase}${urlMeta.data.downloadUrl}`, {
    method: "GET",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "X-Organization-Id": organizationId,
      "X-Correlation-Id": correlationId,
    },
    credentials: "include",
    cache: "no-store",
  });
  if (!response.ok) {
    throw new ApiClientError(
      "Unable to download export file",
      "EXPORT_DOWNLOAD_FAILED",
      response.status,
      correlationId,
    );
  }
  return {
    blob: await response.blob(),
    fileName: urlMeta.data.fileName ?? `export-${jobId}`,
  };
}

// ---------- Phase 6: Call Recordings, Consent Policy & Asynchronous Transcription ----------

export const RecordingSourceTypeEnum = z.enum([
  "USER_UPLOAD",
  "AUTHORIZED_DEVICE_SYNC",
  "ADMIN_IMPORT",
]);
export type RecordingSourceType = z.infer<typeof RecordingSourceTypeEnum>;

export const RecordingStatusEnum = z.enum([
  "PENDING_UPLOAD",
  "AVAILABLE",
  "DELETED",
  "EXPIRED",
]);
export type RecordingStatus = z.infer<typeof RecordingStatusEnum>;

export const RetentionStateEnum = z.enum([
  "ACTIVE",
  "LEGAL_HOLD",
  "PURGE_SCHEDULED",
  "PURGED",
]);
export type RetentionState = z.infer<typeof RetentionStateEnum>;

export const RecordingViewSchema = z.object({
  id: z.string(),
  callEventId: z.string().nullable(),
  ownerUserId: z.string(),
  ownerName: z.string(),
  sourceType: RecordingSourceTypeEnum,
  sourceDeviceId: z.string().nullable(),
  consentAttested: z.boolean(),
  consentNoticeSnapshot: z.string(),
  status: RecordingStatusEnum,
  originalFilename: z.string(),
  contentType: z.string(),
  sizeBytes: z.number(),
  durationSeconds: z.number().nullable(),
  checksumSha256: z.string(),
  retentionState: RetentionStateEnum,
  retainUntil: z.string().nullable(),
  callType: CallTypeEnum.nullable(),
  phoneNumber: z.string().nullable(),
  contactName: z.string().nullable(),
  callTimestamp: z.string().nullable(),
  latestTranscriptionJobId: z.string().nullable(),
  latestTranscriptionStatus: z.string().nullable(),
  transcriptAvailable: z.boolean(),
  aiScore: z.number().nullable(),
  aiInsightStatus: z.string().nullable(),
  createdAt: z.string(),
  updatedAt: z.string(),
});
export type RecordingView = z.infer<typeof RecordingViewSchema>;

export const QuotaSummaryViewSchema = z.object({
  usedBytes: z.number(),
  quotaBytes: z.number(),
  availableCount: z.number(),
  recordingEnabled: z.boolean(),
  recordingConsentNotice: z.string(),
  retentionDays: z.number(),
});
export type QuotaSummaryView = z.infer<typeof QuotaSummaryViewSchema>;

export const RecordingPageResponseSchema = z.object({
  items: z.array(RecordingViewSchema),
  page: z.number(),
  size: z.number(),
  totalElements: z.number(),
  totalPages: z.number(),
  phoneMaskingApplied: z.boolean(),
  quota: QuotaSummaryViewSchema,
});
export type RecordingPageResponse = z.infer<typeof RecordingPageResponseSchema>;

export const UploadSessionViewSchema = z.object({
  recording: RecordingViewSchema,
  uploadUrl: z.string(),
  uploadToken: z.string(),
  expiresAt: z.string(),
});
export type UploadSessionView = z.infer<typeof UploadSessionViewSchema>;

export const PlaybackUrlViewSchema = z.object({
  playbackUrl: z.string(),
  filename: z.string(),
  contentType: z.string(),
  expiresAt: z.string(),
});
export type PlaybackUrlView = z.infer<typeof PlaybackUrlViewSchema>;

export const TranscriptionJobStatusEnum = z.enum([
  "PENDING",
  "QUEUED",
  "PROCESSING",
  "COMPLETED",
  "FAILED",
  "NO_VOICE",
  "CANCELLED",
]);
export type TranscriptionJobStatus = z.infer<typeof TranscriptionJobStatusEnum>;

export const TranscriptionJobViewSchema = z.object({
  id: z.string(),
  recordingId: z.string(),
  originalFilename: z.string(),
  status: TranscriptionJobStatusEnum,
  languageCode: z.string(),
  provider: z.string(),
  modelVersion: z.string().nullable(),
  attemptCount: z.number(),
  maxAttempts: z.number(),
  reprocessOfJobId: z.string().nullable(),
  failureCategory: z.string().nullable(),
  failureMessage: z.string().nullable(),
  requestedByUserId: z.string(),
  requestedByName: z.string(),
  startedAt: z.string().nullable(),
  completedAt: z.string().nullable(),
  createdAt: z.string(),
  updatedAt: z.string(),
});
export type TranscriptionJobView = z.infer<typeof TranscriptionJobViewSchema>;

export const TranscriptSegmentSchema = z.object({
  startSeconds: z.number(),
  endSeconds: z.number(),
  speaker: z.string(),
  text: z.string(),
});

export const TranscriptViewSchema = z.object({
  id: z.string(),
  recordingId: z.string(),
  transcriptionJobId: z.string(),
  transcriptText: z.string(),
  segments: z.array(TranscriptSegmentSchema),
  detectedLanguage: z.string(),
  provider: z.string(),
  modelVersion: z.string(),
  confidenceScore: z.number().nullable(),
  aiGenerated: z.boolean(),
  contentLabel: z.string(),
  createdAt: z.string(),
});
export type TranscriptView = z.infer<typeof TranscriptViewSchema>;

export async function listRecordings(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  params: {
    ownerUserId?: string;
    callEventId?: string;
    status?: RecordingStatus | "";
    page?: number;
    size?: number;
  } = {},
): Promise<RecordingPageResponse> {
  const query = new URLSearchParams();
  if (params.ownerUserId) query.set("ownerUserId", params.ownerUserId);
  if (params.callEventId) query.set("callEventId", params.callEventId);
  if (params.status) query.set("status", params.status);
  if (params.page !== undefined) query.set("page", String(params.page));
  if (params.size !== undefined) query.set("size", String(params.size));
  const qs = query.toString();
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/recordings${qs ? `?${qs}` : ""}`,
    {
      accessToken,
      organizationId,
      schema: RecordingPageResponseSchema,
    },
  );
  return res.data;
}

export async function getRecordingQuota(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<QuotaSummaryView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/recordings/quota", {
    accessToken,
    organizationId,
    schema: QuotaSummaryViewSchema,
  });
  return res.data;
}

export async function createRecordingUploadSession(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  payload: {
    callEventId?: string;
    ownerUserId?: string;
    sourceType?: RecordingSourceType;
    sourceDeviceId?: string;
    consentAttested: boolean;
    filename: string;
    contentType: string;
    sizeBytes: number;
    durationSeconds?: number;
    checksumSha256: string;
  },
): Promise<UploadSessionView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/recordings/upload-session", {
    method: "POST",
    accessToken,
    organizationId,
    body: payload,
    schema: UploadSessionViewSchema,
  });
  return res.data;
}

export async function uploadRecordingBytes(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  uploadUrl: string,
  payload: ArrayBuffer | Uint8Array,
): Promise<void> {
  const correlationId = createCorrelationId();
  const normalizedBase = apiBaseUrl.replace(/\/+$/, "");
  const bodyBytes = payload instanceof Uint8Array ? payload : new Uint8Array(payload);
  const response = await fetch(`${normalizedBase}${uploadUrl}`, {
    method: "PUT",
    headers: {
      "Content-Type": "application/octet-stream",
      Authorization: `Bearer ${accessToken}`,
      "X-Organization-Id": organizationId,
      "X-Correlation-Id": correlationId,
    },
    body: bodyBytes.slice().buffer,
    credentials: "include",
    cache: "no-store",
  });
  if (!response.ok) {
    const rawBody: unknown = await response.json().catch(() => null);
    const parsedError = ApiErrorSchema.safeParse(rawBody);
    if (parsedError.success) {
      throw new ApiClientError(
        parsedError.data.message,
        parsedError.data.code,
        parsedError.data.status,
        parsedError.data.correlationId,
      );
    }
    throw new ApiClientError(
      "Unable to upload audio payload",
      "RECORDING_UPLOAD_FAILED",
      response.status,
      correlationId,
    );
  }
}

export async function completeRecordingUpload(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  recordingId: string,
  uploadToken?: string,
): Promise<RecordingView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/recordings/${recordingId}/complete`,
    {
      method: "POST",
      accessToken,
      organizationId,
      body: uploadToken ? { uploadToken } : {},
      schema: RecordingViewSchema,
    },
  );
  return res.data;
}

export async function fetchRecordingPlaybackBlob(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  recordingId: string,
): Promise<{ blob: Blob; filename: string; contentType: string; expiresAt: string }> {
  const meta = await apiRequest(
    apiBaseUrl,
    `/api/v1/recordings/${recordingId}/playback-url`,
    {
      method: "POST",
      accessToken,
      organizationId,
      schema: PlaybackUrlViewSchema,
    },
  );
  const correlationId = createCorrelationId();
  const normalizedBase = apiBaseUrl.replace(/\/+$/, "");
  const response = await fetch(`${normalizedBase}${meta.data.playbackUrl}`, {
    method: "GET",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "X-Organization-Id": organizationId,
      "X-Correlation-Id": correlationId,
    },
    credentials: "include",
    cache: "no-store",
  });
  if (!response.ok) {
    throw new ApiClientError(
      "Unable to stream authorized audio recording",
      "RECORDING_STREAM_FAILED",
      response.status,
      correlationId,
    );
  }
  return {
    blob: await response.blob(),
    filename: meta.data.filename,
    contentType: meta.data.contentType,
    expiresAt: meta.data.expiresAt,
  };
}

export async function updateRecordingRetention(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  recordingId: string,
  payload: { retentionState: RetentionState; retainUntil?: string },
): Promise<RecordingView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/recordings/${recordingId}/retention`,
    {
      method: "PATCH",
      accessToken,
      organizationId,
      body: payload,
      schema: RecordingViewSchema,
    },
  );
  return res.data;
}

export async function deleteRecording(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  recordingId: string,
  reason?: string,
): Promise<void> {
  const qs = reason ? `?reason=${encodeURIComponent(reason)}` : "";
  await apiRequest<void>(
    apiBaseUrl,
    `/api/v1/recordings/${recordingId}${qs}`,
    {
      method: "DELETE",
      accessToken,
      organizationId,
    },
  );
}

export async function startTranscriptionJob(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  recordingId: string,
  payload: { languageCode?: string; reprocess?: boolean } = {},
): Promise<TranscriptionJobView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/recordings/${recordingId}/transcription-jobs`,
    {
      method: "POST",
      accessToken,
      organizationId,
      body: payload,
      schema: TranscriptionJobViewSchema,
    },
  );
  return res.data;
}

export async function listTranscriptionJobs(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  recordingId?: string,
): Promise<TranscriptionJobView[]> {
  const qs = recordingId ? `?recordingId=${encodeURIComponent(recordingId)}` : "";
  const res = await apiRequest(apiBaseUrl, `/api/v1/transcription-jobs${qs}`, {
    accessToken,
    organizationId,
    schema: z.array(TranscriptionJobViewSchema),
  });
  return res.data;
}

export async function retryTranscriptionJob(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  jobId: string,
): Promise<TranscriptionJobView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/transcription-jobs/${jobId}/retry`,
    {
      method: "POST",
      accessToken,
      organizationId,
      schema: TranscriptionJobViewSchema,
    },
  );
  return res.data;
}

export async function cancelTranscriptionJob(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  jobId: string,
): Promise<TranscriptionJobView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/transcription-jobs/${jobId}/cancel`,
    {
      method: "POST",
      accessToken,
      organizationId,
      schema: TranscriptionJobViewSchema,
    },
  );
  return res.data;
}

export async function processPendingTranscriptions(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<void> {
  await apiRequest<void>(apiBaseUrl, "/api/v1/transcription-jobs/process-pending", {
    method: "POST",
    accessToken,
    organizationId,
  });
}

export async function fetchTranscriptForRecording(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  recordingId: string,
): Promise<TranscriptView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/recordings/${recordingId}/transcript`,
    {
      accessToken,
      organizationId,
      schema: TranscriptViewSchema,
    },
  );
  return res.data;
}

// ---------- Phase 7: AI Call Summaries, Extracted Insights & Human-Approved Follow-ups ----------

export const AiInsightStatusEnum = z.enum(["PENDING", "COMPLETED", "FAILED"]);
export type AiInsightStatus = z.infer<typeof AiInsightStatusEnum>;

export const AiInsightViewSchema = z.object({
  id: z.string(),
  recordingId: z.string(),
  transcriptionJobId: z.string(),
  transcriptId: z.string(),
  status: AiInsightStatusEnum,
  summary: z.string().nullable(),
  conversationPurpose: z.string().nullable(),
  customerIntent: z.string().nullable(),
  keyTopics: z.array(z.string()),
  objections: z.array(z.string()),
  commitments: z.array(z.string()),
  suggestedNextSteps: z.array(z.string()),
  score: z.number().nullable(),
  provider: z.string(),
  modelVersion: z.string(),
  promptTemplateVersion: z.string(),
  schemaVersion: z.string(),
  validationPassed: z.boolean(),
  failureCategory: z.string().nullable(),
  failureMessage: z.string().nullable(),
  flaggedInaccurate: z.boolean(),
  flagReason: z.string().nullable(),
  flaggedAt: z.string().nullable(),
  aiGenerated: z.boolean(),
  contentLabel: z.string(),
  createdAt: z.string(),
  updatedAt: z.string(),
});
export type AiInsightView = z.infer<typeof AiInsightViewSchema>;

export async function fetchAiInsightsForRecording(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  recordingId: string,
): Promise<AiInsightView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/recordings/${recordingId}/insights`,
    {
      accessToken,
      organizationId,
      schema: AiInsightViewSchema,
    },
  );
  return res.data;
}

export async function generateAiInsights(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  recordingId: string,
): Promise<AiInsightView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/recordings/${recordingId}/insights/generate`,
    {
      method: "POST",
      accessToken,
      organizationId,
      schema: AiInsightViewSchema,
    },
  );
  return res.data;
}

export async function flagAiInsightInaccuracy(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  recordingId: string,
  input: { flagged: boolean; reason?: string },
): Promise<AiInsightView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/recordings/${recordingId}/insights/flag`,
    {
      method: "POST",
      accessToken,
      organizationId,
      body: input,
      schema: AiInsightViewSchema,
    },
  );
  return res.data;
}

export async function applyAiFollowUpSuggestion(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  recordingId: string,
  input: { suggestionIndex?: number; dueAt: string; overrideTitle?: string },
): Promise<FollowUpView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/recordings/${recordingId}/insights/apply-follow-up`,
    {
      method: "POST",
      accessToken,
      organizationId,
      body: input,
      schema: FollowUpViewSchema,
    },
  );
  return res.data;
}

// ---------- Phase 8: Integrations, Signed Webhooks & CRM Connectors ----------

export const IntegrationConnectorTypeEnum = z.enum([
  "CUSTOM_WEBHOOK",
  "ZOHO_CRM_FLOW",
  "ZAPIER",
  "PABBLY_CONNECT",
  "MAKE",
  "LEADSQUARED",
  "ODOO",
  "B2B_BRICKS",
]);
export type IntegrationConnectorType = z.infer<
  typeof IntegrationConnectorTypeEnum
>;

export const IntegrationStatusEnum = z.enum([
  "ACTIVE",
  "PAUSED",
  "FAILED",
  "DISCONNECTED",
]);
export type IntegrationStatus = z.infer<typeof IntegrationStatusEnum>;

export const WebhookDeliveryStatusEnum = z.enum([
  "QUEUED",
  "SENDING",
  "DELIVERED",
  "RETRY_SCHEDULED",
  "FAILED",
  "DEAD_LETTER",
]);
export type WebhookDeliveryStatus = z.infer<typeof WebhookDeliveryStatusEnum>;

export const IntegrationHealthCountersSchema = z.object({
  activeConnections: z.number(),
  pausedConnections: z.number(),
  deliveredLast24h: z.number(),
  failedLast24h: z.number(),
  inQueueCount: z.number(),
});
export type IntegrationHealthCounters = z.infer<
  typeof IntegrationHealthCountersSchema
>;

export const CatalogEntrySchema = z.object({
  connectorType: IntegrationConnectorTypeEnum,
  displayName: z.string(),
  category: z.string(),
  availability: z.string(),
  priority: z.string(),
  description: z.string(),
  setupInstructions: z.string(),
  supportsAuthHeader: z.boolean(),
});
export type CatalogEntry = z.infer<typeof CatalogEntrySchema>;

export const EventDescriptorSchema = z.object({
  eventType: z.string(),
  description: z.string(),
  samplePayloadJson: z.string(),
});
export type EventDescriptor = z.infer<typeof EventDescriptorSchema>;

export const CatalogAndHealthResponseSchema = z.object({
  health: IntegrationHealthCountersSchema,
  catalog: z.array(CatalogEntrySchema),
  supportedEvents: z.array(EventDescriptorSchema),
  schemaVersion: z.string(),
  verificationGuideMarkdown: z.string(),
});
export type CatalogAndHealthResponse = z.infer<
  typeof CatalogAndHealthResponseSchema
>;

export const IntegrationViewSchema = z.object({
  id: z.string(),
  name: z.string(),
  connectorType: IntegrationConnectorTypeEnum,
  status: IntegrationStatusEnum,
  endpointUrl: z.string(),
  subscribedEvents: z.array(z.string()),
  signingSecretMasked: z.string(),
  authHeaderName: z.string().nullable(),
  authTokenMasked: z.string().nullable(),
  config: z.record(z.string(), z.string()),
  lastTestedAt: z.string().nullable(),
  lastTestStatus: z.string().nullable(),
  lastTestMessage: z.string().nullable(),
  lastDeliveryAt: z.string().nullable(),
  lastDeliveryStatus: z.string().nullable(),
  createdAt: z.string(),
  updatedAt: z.string(),
});
export type IntegrationView = z.infer<typeof IntegrationViewSchema>;

export const CreatedIntegrationViewSchema = z.object({
  integration: IntegrationViewSchema,
  signingSecret: z.string(),
});
export type CreatedIntegrationView = z.infer<
  typeof CreatedIntegrationViewSchema
>;

export const TestIntegrationResultSchema = z.object({
  integration: IntegrationViewSchema,
  success: z.boolean(),
  httpStatus: z.number().nullable(),
  latencyMs: z.number(),
  responseCategory: z.string(),
  safeDiagnostic: z.string(),
});
export type TestIntegrationResult = z.infer<typeof TestIntegrationResultSchema>;

export const WebhookDeliveryViewSchema = z.object({
  id: z.string(),
  integrationId: z.string(),
  integrationName: z.string(),
  connectorType: IntegrationConnectorTypeEnum,
  webhookEventId: z.string(),
  eventType: z.string(),
  status: WebhookDeliveryStatusEnum,
  attemptCount: z.number(),
  maxAttempts: z.number(),
  nextAttemptAt: z.string(),
  lastAttemptAt: z.string().nullable(),
  lastHttpStatus: z.number().nullable(),
  lastLatencyMs: z.number().nullable(),
  responseCategory: z.string().nullable(),
  safeErrorMessage: z.string().nullable(),
  replayedFromDeliveryId: z.string().nullable(),
  replayCount: z.number(),
  deliveredAt: z.string().nullable(),
  createdAt: z.string(),
  updatedAt: z.string(),
});
export type WebhookDeliveryView = z.infer<typeof WebhookDeliveryViewSchema>;

export const DeliveryPageResponseSchema = z.object({
  items: z.array(WebhookDeliveryViewSchema),
  page: z.number(),
  size: z.number(),
  totalElements: z.number(),
  totalPages: z.number(),
});
export type DeliveryPageResponse = z.infer<typeof DeliveryPageResponseSchema>;

export const DeliveryAttemptViewSchema = z.object({
  id: z.string(),
  attemptNumber: z.number(),
  replay: z.boolean(),
  httpStatus: z.number().nullable(),
  latencyMs: z.number().nullable(),
  responseCategory: z.string(),
  safeDiagnostic: z.string().nullable(),
  attemptedAt: z.string(),
});
export type DeliveryAttemptView = z.infer<typeof DeliveryAttemptViewSchema>;

export const DeliveryDetailViewSchema = z.object({
  delivery: WebhookDeliveryViewSchema,
  schemaVersion: z.string(),
  payloadJson: z.string(),
  attempts: z.array(DeliveryAttemptViewSchema),
});
export type DeliveryDetailView = z.infer<typeof DeliveryDetailViewSchema>;

export async function fetchIntegrationCatalogAndHealth(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<CatalogAndHealthResponse> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/integrations/catalog", {
    accessToken,
    organizationId,
    schema: CatalogAndHealthResponseSchema,
  });
  return res.data;
}

export async function listIntegrations(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<IntegrationView[]> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/integrations", {
    accessToken,
    organizationId,
    schema: z.array(IntegrationViewSchema),
  });
  return res.data;
}

export async function createIntegration(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  input: {
    name: string;
    connectorType: IntegrationConnectorType;
    endpointUrl: string;
    subscribedEvents: string[];
    authHeaderName?: string;
    authToken?: string;
    config?: Record<string, string>;
  },
): Promise<CreatedIntegrationView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/integrations", {
    method: "POST",
    accessToken,
    organizationId,
    body: input,
    schema: CreatedIntegrationViewSchema,
  });
  return res.data;
}

export async function updateIntegration(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  integrationId: string,
  input: {
    name?: string;
    endpointUrl?: string;
    subscribedEvents?: string[];
    authHeaderName?: string;
    authToken?: string;
    config?: Record<string, string>;
  },
): Promise<IntegrationView> {
  const res = await apiRequest(apiBaseUrl, `/api/v1/integrations/${integrationId}`, {
    method: "PATCH",
    accessToken,
    organizationId,
    body: input,
    schema: IntegrationViewSchema,
  });
  return res.data;
}

export async function pauseIntegration(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  integrationId: string,
): Promise<IntegrationView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/integrations/${integrationId}/pause`,
    {
      method: "POST",
      accessToken,
      organizationId,
      schema: IntegrationViewSchema,
    },
  );
  return res.data;
}

export async function resumeIntegration(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  integrationId: string,
): Promise<IntegrationView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/integrations/${integrationId}/resume`,
    {
      method: "POST",
      accessToken,
      organizationId,
      schema: IntegrationViewSchema,
    },
  );
  return res.data;
}

export async function rotateIntegrationSecret(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  integrationId: string,
): Promise<CreatedIntegrationView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/integrations/${integrationId}/rotate-secret`,
    {
      method: "POST",
      accessToken,
      organizationId,
      schema: CreatedIntegrationViewSchema,
    },
  );
  return res.data;
}

export async function testIntegration(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  integrationId: string,
): Promise<TestIntegrationResult> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/integrations/${integrationId}/test`,
    {
      method: "POST",
      accessToken,
      organizationId,
      schema: TestIntegrationResultSchema,
    },
  );
  return res.data;
}

export async function disconnectIntegration(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  integrationId: string,
): Promise<void> {
  await apiRequest<void>(apiBaseUrl, `/api/v1/integrations/${integrationId}`, {
    method: "DELETE",
    accessToken,
    organizationId,
  });
}

export async function listWebhookDeliveries(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  filters: {
    integrationId?: string;
    status?: WebhookDeliveryStatus;
    eventType?: string;
    page?: number;
    size?: number;
  } = {},
): Promise<DeliveryPageResponse> {
  const params = new URLSearchParams();
  if (filters.integrationId) params.set("integrationId", filters.integrationId);
  if (filters.status) params.set("status", filters.status);
  if (filters.eventType) params.set("eventType", filters.eventType);
  if (filters.page !== undefined) params.set("page", String(filters.page));
  if (filters.size !== undefined) params.set("size", String(filters.size));
  const qs = params.toString() ? `?${params.toString()}` : "";
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/integrations/deliveries${qs}`,
    {
      accessToken,
      organizationId,
      schema: DeliveryPageResponseSchema,
    },
  );
  return res.data;
}

export async function getWebhookDeliveryDetail(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  deliveryId: string,
): Promise<DeliveryDetailView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/integrations/deliveries/${deliveryId}`,
    {
      accessToken,
      organizationId,
      schema: DeliveryDetailViewSchema,
    },
  );
  return res.data;
}

export async function replayWebhookDelivery(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  deliveryId: string,
): Promise<WebhookDeliveryView> {
  const res = await apiRequest(
    apiBaseUrl,
    `/api/v1/integrations/deliveries/${deliveryId}/replay`,
    {
      method: "POST",
      accessToken,
      organizationId,
      schema: WebhookDeliveryViewSchema,
    },
  );
  return res.data;
}

export async function processPendingWebhookDeliveries(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<void> {
  await apiRequest<void>(
    apiBaseUrl,
    "/api/v1/integrations/deliveries/process-pending",
    {
      method: "POST",
      accessToken,
      organizationId,
    },
  );
}

// ---------- Phase 9: Subscriptions, Razorpay/Mock Checkouts, Payments & GST Invoices ----------

export const BillingCycleEnum = z.enum(["MONTHLY", "ANNUAL"]);
export type BillingCycle = z.infer<typeof BillingCycleEnum>;

export const SubscriptionStatusEnum = z.enum([
  "TRIALING",
  "ACTIVE",
  "PAST_DUE",
  "CANCELLED",
  "EXPIRED",
]);
export type SubscriptionStatus = z.infer<typeof SubscriptionStatusEnum>;

export const CheckoutTypeEnum = z.enum([
  "PLAN_CHANGE",
  "ADDON_PURCHASE",
  "SEAT_ADDON",
]);
export type CheckoutType = z.infer<typeof CheckoutTypeEnum>;

export const CheckoutSessionStatusEnum = z.enum([
  "CREATED",
  "PAID",
  "FAILED",
  "EXPIRED",
]);
export type CheckoutSessionStatus = z.infer<typeof CheckoutSessionStatusEnum>;

export const PaymentStatusEnum = z.enum([
  "CREATED",
  "PENDING",
  "PAID",
  "FAILED",
  "REFUNDED",
  "PARTIALLY_REFUNDED",
]);
export type PaymentStatus = z.infer<typeof PaymentStatusEnum>;

export const InvoiceStatusEnum = z.enum(["ISSUED", "PAID", "VOID", "REFUNDED"]);
export type InvoiceStatus = z.infer<typeof InvoiceStatusEnum>;

export const SubscriptionViewSchema = z.object({
  id: z.string(),
  planCode: z.string(),
  billingCycle: BillingCycleEnum,
  status: SubscriptionStatusEnum,
  seatLimit: z.number(),
  usedSeats: z.number(),
  baseStorageBytes: z.number(),
  addonStorageBytes: z.number(),
  totalStorageBytes: z.number(),
  usedStorageBytes: z.number(),
  baseTranscriptionMinutes: z.number(),
  addonTranscriptionMinutes: z.number(),
  totalTranscriptionMinutes: z.number(),
  usedTranscriptionMinutes: z.number(),
  currentPeriodStart: z.string(),
  currentPeriodEnd: z.string(),
  graceUntil: z.string().nullable(),
  cancelAtPeriodEnd: z.boolean(),
  cancelledAt: z.string().nullable(),
});
export type SubscriptionView = z.infer<typeof SubscriptionViewSchema>;

export const PlanViewSchema = z.object({
  code: z.string(),
  displayName: z.string(),
  description: z.string(),
  monthlyPricePerSeatPaise: z.number(),
  annualPricePerSeatPaise: z.number(),
  currency: z.string(),
  includedSeats: z.number(),
  includedStorageBytes: z.number(),
  includedTranscriptionMinutes: z.number(),
  currentPlan: z.boolean(),
  selectable: z.boolean(),
});
export type PlanView = z.infer<typeof PlanViewSchema>;

export const AddonViewSchema = z.object({
  code: z.string(),
  displayName: z.string(),
  description: z.string(),
  addonType: z.string(),
  monthlyPricePaise: z.number(),
  currency: z.string(),
  storageDeltaBytes: z.number(),
  transcriptionMinutesDelta: z.number(),
});
export type AddonView = z.infer<typeof AddonViewSchema>;

export const BillingOverviewResponseSchema = z.object({
  subscription: SubscriptionViewSchema,
  availablePlans: z.array(PlanViewSchema),
  availableAddons: z.array(AddonViewSchema),
  activeProvider: z.string(),
  sellerLegalName: z.string(),
  sellerGstin: z.string(),
  sellerState: z.string(),
});
export type BillingOverviewResponse = z.infer<
  typeof BillingOverviewResponseSchema
>;

export const CheckoutSessionViewSchema = z.object({
  id: z.string(),
  checkoutType: CheckoutTypeEnum,
  targetPlanCode: z.string().nullable(),
  targetBillingCycle: BillingCycleEnum.nullable(),
  targetSeatCount: z.number().nullable(),
  addonCode: z.string().nullable(),
  addonQuantity: z.number(),
  subtotalPaise: z.number(),
  cgstPaise: z.number(),
  sgstPaise: z.number(),
  igstPaise: z.number(),
  taxTotalPaise: z.number(),
  totalPaise: z.number(),
  currency: z.string(),
  provider: z.string(),
  providerOrderId: z.string(),
  providerKeyId: z.string(),
  checkoutMode: z.string(),
  status: CheckoutSessionStatusEnum,
  expiresAt: z.string(),
});
export type CheckoutSessionView = z.infer<typeof CheckoutSessionViewSchema>;

export const PaymentTransactionViewSchema = z.object({
  id: z.string(),
  checkoutSessionId: z.string().nullable(),
  provider: z.string(),
  providerPaymentId: z.string(),
  providerOrderId: z.string().nullable(),
  amountPaise: z.number(),
  refundedPaise: z.number(),
  currency: z.string(),
  paymentMethod: z.string().nullable(),
  status: PaymentStatusEnum,
  failureCode: z.string().nullable(),
  failureReason: z.string().nullable(),
  paidAt: z.string().nullable(),
  createdAt: z.string(),
});
export type PaymentTransactionView = z.infer<
  typeof PaymentTransactionViewSchema
>;

export const InvoiceViewSchema = z.object({
  id: z.string(),
  paymentTransactionId: z.string().nullable(),
  invoiceNumber: z.string(),
  status: InvoiceStatusEnum,
  sellerLegalName: z.string(),
  sellerGstin: z.string(),
  sellerState: z.string(),
  buyerName: z.string(),
  buyerGstin: z.string().nullable(),
  buyerState: z.string().nullable(),
  lineDescription: z.string(),
  sacCode: z.string(),
  currency: z.string(),
  subtotalPaise: z.number(),
  cgstRateBps: z.number(),
  cgstPaise: z.number(),
  sgstRateBps: z.number(),
  sgstPaise: z.number(),
  igstRateBps: z.number(),
  igstPaise: z.number(),
  taxTotalPaise: z.number(),
  totalPaise: z.number(),
  paymentMethod: z.string().nullable(),
  issuedAt: z.string(),
});
export type InvoiceView = z.infer<typeof InvoiceViewSchema>;

export const InvoiceDownloadUrlViewSchema = z.object({
  downloadUrl: z.string(),
  filename: z.string(),
  expiresAt: z.string(),
});
export type InvoiceDownloadUrlView = z.infer<
  typeof InvoiceDownloadUrlViewSchema
>;

export async function fetchBillingOverview(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<BillingOverviewResponse> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/billing/subscription", {
    accessToken,
    organizationId,
    schema: BillingOverviewResponseSchema,
  });
  return res.data;
}

export async function createBillingCheckout(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  input: {
    checkoutType: CheckoutType;
    planCode?: string;
    billingCycle?: BillingCycle;
    seatCount?: number;
    addonCode?: string;
    quantity?: number;
  },
): Promise<CheckoutSessionView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/billing/checkout", {
    method: "POST",
    accessToken,
    organizationId,
    body: input,
    schema: CheckoutSessionViewSchema,
  });
  return res.data;
}

export async function cancelBillingSubscription(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  reason?: string,
): Promise<SubscriptionView> {
  const res = await apiRequest(
    apiBaseUrl,
    "/api/v1/billing/subscription/cancel",
    {
      method: "POST",
      accessToken,
      organizationId,
      body: reason ? { reason } : {},
      schema: SubscriptionViewSchema,
    },
  );
  return res.data;
}

export async function listBillingPayments(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<PaymentTransactionView[]> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/billing/payments", {
    accessToken,
    organizationId,
    schema: z.array(PaymentTransactionViewSchema),
  });
  return res.data;
}

export async function listBillingInvoices(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<InvoiceView[]> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/billing/invoices", {
    accessToken,
    organizationId,
    schema: z.array(InvoiceViewSchema),
  });
  return res.data;
}

export async function downloadInvoicePdfBlob(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  invoiceId: string,
): Promise<{ blob: Blob; filename: string }> {
  const urlRes = await apiRequest(
    apiBaseUrl,
    `/api/v1/billing/invoices/${invoiceId}/download-url`,
    {
      method: "POST",
      accessToken,
      organizationId,
      schema: InvoiceDownloadUrlViewSchema,
    },
  );
  const correlationId = createCorrelationId();
  const normalizedBase = apiBaseUrl.replace(/\/+$/, "");
  const response = await fetch(`${normalizedBase}${urlRes.data.downloadUrl}`, {
    method: "GET",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "X-Organization-Id": organizationId,
      "X-Correlation-Id": correlationId,
    },
    credentials: "include",
    cache: "no-store",
  });
  if (!response.ok) {
    throw new ApiClientError(
      "Unable to download GST invoice PDF",
      "INVOICE_DOWNLOAD_FAILED",
      response.status,
      correlationId,
    );
  }
  return { blob: await response.blob(), filename: urlRes.data.filename };
}

export const PoolStatsViewSchema = z.object({
  provider: z.string(),
  activeConnections: z.number(),
  idleConnections: z.number(),
  totalConnections: z.number(),
  maxPoolSize: z.number(),
});

export const SlaTargetsViewSchema = z.object({
  availabilityTargetPercent: z.string(),
  rpoHours: z.number(),
  rtoHours: z.number(),
  targetApiP95Ms: z.number(),
  targetReportP95Ms: z.number(),
});

export const QueueStatsViewSchema = z.object({
  queuedExports: z.number(),
  queuedTranscriptions: z.number(),
  pendingWebhookDeliveries: z.number(),
  deadLetterWebhookDeliveries: z.number(),
  legalHoldRecordings: z.number(),
});

export const RetentionPolicyViewSchema = z.object({
  callRetentionDays: z.number(),
  recordingRetentionDays: z.number(),
  exportRetentionDays: z.number(),
  webhookRetentionDays: z.number(),
  auditRetentionDays: z.number(),
  invoiceRetentionDays: z.number(),
  invoicesStatutoryLocked: z.boolean(),
});

export const RetentionRunViewSchema = z.object({
  id: z.string(),
  triggerMode: z.string(),
  purgedRecordings: z.number(),
  purgedTranscripts: z.number(),
  purgedInsights: z.number(),
  purgedExports: z.number(),
  purgedWebhookDeliveries: z.number(),
  purgedWebhookEvents: z.number(),
  skippedLegalHoldRecordings: z.number(),
  durationMs: z.number(),
  executedAt: z.string(),
});

export const OpsDiagnosticsViewSchema = z.object({
  serviceStatus: z.string(),
  databaseHealthy: z.boolean(),
  databaseLatencyMs: z.number(),
  storageProvider: z.string(),
  rateLimitProvider: z.string(),
  poolStats: PoolStatsViewSchema,
  slaTargets: SlaTargetsViewSchema,
  queueStats: QueueStatsViewSchema,
  retentionPolicy: RetentionPolicyViewSchema,
  recentPurgeRuns: z.array(RetentionRunViewSchema),
  capturedAtUtc: z.string(),
});

export const RetentionSweepResultSchema = z.object({
  runId: z.string(),
  organizationId: z.string(),
  triggerMode: z.string(),
  dryRun: z.boolean(),
  purgedRecordings: z.number(),
  purgedTranscripts: z.number(),
  purgedInsights: z.number(),
  purgedExports: z.number(),
  purgedWebhookDeliveries: z.number(),
  purgedWebhookEvents: z.number(),
  skippedLegalHoldRecordings: z.number(),
  invoicesPreservedUnderStatutoryHold: z.boolean(),
  durationMs: z.number(),
  executedAt: z.string(),
});

export type RetentionPolicyView = z.infer<typeof RetentionPolicyViewSchema>;
export type OpsDiagnosticsView = z.infer<typeof OpsDiagnosticsViewSchema>;
export type RetentionSweepResult = z.infer<typeof RetentionSweepResultSchema>;

export async function fetchOpsDiagnostics(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
): Promise<OpsDiagnosticsView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/ops/diagnostics", {
    accessToken,
    organizationId,
    schema: OpsDiagnosticsViewSchema,
  });
  return res.data;
}

export async function updateRetentionPolicy(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  payload: {
    callRetentionDays: number;
    recordingRetentionDays: number;
    exportRetentionDays: number;
    webhookRetentionDays: number;
    auditRetentionDays: number;
  },
): Promise<RetentionPolicyView> {
  const res = await apiRequest(apiBaseUrl, "/api/v1/ops/retention-policy", {
    method: "PUT",
    accessToken,
    organizationId,
    body: payload,
    schema: RetentionPolicyViewSchema,
  });
  return res.data;
}

export async function runRetentionSweep(
  apiBaseUrl: string,
  accessToken: string,
  organizationId: string,
  dryRun: boolean,
): Promise<RetentionSweepResult> {
  const query = dryRun ? "?dryRun=true" : "?dryRun=false";
  const res = await apiRequest(apiBaseUrl, `/api/v1/ops/retention/sweep${query}`, {
    method: "POST",
    accessToken,
    organizationId,
    schema: RetentionSweepResultSchema,
  });
  return res.data;
}

export async function computeSha256Hex(buffer: ArrayBuffer): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", buffer);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}
