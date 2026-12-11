import { beforeEach, describe, expect, it, vi } from "vitest";
import {
  ApiClientError,
  addCallAmendment,
  addExcludedNumber,
  apiRequest,
  applyAiFollowUpSuggestion,
  cancelBillingSubscription,
  closeOpportunity,
  completeRecordingUpload,
  createBillingCheckout,
  createContact,
  createFollowUp,
  createIntegration,
  createPairingToken,
  createRecordingUploadSession,
  disconnectIntegration,
  downloadInvoicePdfBlob,
  exportCallLogsCsvBlob,
  fetchAiInsightsForRecording,
  fetchBillingOverview,
  fetchCallEvents,
  fetchIntegrationCatalogAndHealth,
  fetchOpsDiagnostics,
  fetchSummaryReport,
  fetchSystemHealth,
  fetchTranscriptForRecording,
  flagAiInsightInaccuracy,
  generateAiInsights,
  listBillingInvoices,
  listBillingPayments,
  listIntegrations,
  listRecordings,
  listWebhookDeliveries,
  mergeContacts,
  pauseIntegration,
  refreshSession,
  reopenOpportunity,
  replayWebhookDelivery,
  requestReportExport,
  resumeIntegration,
  revokeDevice,
  rotateIntegrationSecret,
  runRetentionSweep,
  startTranscriptionJob,
  testIntegration,
  updateRetentionPolicy,
  uploadRecordingBytes,
} from "../api-client";

async function readBlobText(blob: Blob): Promise<string> {
  if (typeof (blob as { text?: unknown }).text === "function") {
    return (blob as { text: () => Promise<string> }).text();
  }
  return new Promise<string>((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result ?? ""));
    reader.onerror = () => reject(reader.error);
    reader.readAsText(blob);
  });
}

describe("api-client", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it("normalizes trailing slashes and forwards correlation ID header", async () => {
    const fetchMock = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({
          status: "UP",
          service: "callos-api",
          environment: "staging",
          database: "UP",
          timestampUtc: "2026-12-09T07:00:00Z",
        }),
        {
          status: 200,
          headers: { "Content-Type": "application/json" },
        },
      ),
    );

    const result = await fetchSystemHealth("https://api.example.com///");

    expect(fetchMock).toHaveBeenCalledWith(
      "https://api.example.com/api/v1/system/health",
      expect.objectContaining({
        method: "GET",
        credentials: "include",
        cache: "no-store",
      }),
    );
    expect(result.health.status).toBe("UP");
    expect(result.correlationId).toBeTruthy();
  });

  it("sends Bearer token, X-Organization-Id, and X-Requested-With headers when requested", async () => {
    const fetchMock = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(null, { status: 204 }),
    );

    await apiRequest("http://localhost:8080", "/api/v1/auth/logout", {
      method: "POST",
      accessToken: "jwt-123",
      organizationId: "org-abc",
      includeCsrfHeader: true,
    });

    expect(fetchMock).toHaveBeenCalledWith(
      "http://localhost:8080/api/v1/auth/logout",
      expect.objectContaining({
        method: "POST",
        credentials: "include",
        headers: expect.objectContaining({
          Authorization: "Bearer jwt-123",
          "X-Organization-Id": "org-abc",
          "X-Requested-With": "callos-web",
        }),
      }),
    );
  });

  it("validates refresh session responses with Zod schema", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({
          accessToken: "new-jwt",
          user: {
            userId: "u-1",
            email: "owner@example.com",
            fullName: "Owner",
            emailVerified: true,
            activeOrganizationId: "org-1",
            activeRole: "OWNER",
            capabilities: ["audit.read", "members.manage"],
            memberships: [
              {
                membershipId: "m-1",
                organizationId: "org-1",
                organizationName: "Acme",
                organizationCode: "ORG-ABC123",
                timezone: "Asia/Kolkata",
                role: "OWNER",
                capabilities: ["audit.read", "members.manage"],
                teamId: null,
              },
            ],
          },
        }),
        { status: 200, headers: { "Content-Type": "application/json" } },
      ),
    );

    const session = await refreshSession("http://localhost:8080");
    expect(session.accessToken).toBe("new-jwt");
    expect(session.user.activeRole).toBe("OWNER");
  });

  it("throws structured ApiClientError when backend returns ApiErrorResponse", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({
          code: "DATABASE_UNAVAILABLE",
          message: "Primary database dependency is unavailable",
          status: 503,
          correlationId: "corr-503",
          timestampUtc: "2026-12-09T07:00:00Z",
        }),
        { status: 503, headers: { "Content-Type": "application/json" } },
      ),
    );

    await expect(fetchSystemHealth("http://localhost:8080")).rejects.toMatchObject({
      name: "ApiClientError",
      code: "DATABASE_UNAVAILABLE",
      status: 503,
      correlationId: "corr-503",
      message: "Primary database dependency is unavailable",
    });
  });

  it("falls back to API_UNREACHABLE when error response body is non-JSON", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response("Bad Gateway", {
        status: 502,
        headers: { "X-Correlation-Id": "corr-502" },
      }),
    );

    await expect(fetchSystemHealth("http://localhost:8080")).rejects.toEqual(
      new ApiClientError(
        "Unable to verify backend API health",
        "API_UNREACHABLE",
        502,
        "corr-502",
      ),
    );
  });

  it("serializes call-event filter parameters and parses CallLogsPageSchema", async () => {
    const fetchMock = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({
          items: [
            {
              id: "call-1",
              eventTimestamp: "2026-12-09T09:15:00Z",
              callType: "INCOMING",
              phoneNumber: "******3210",
              phoneNormalized: null,
              phoneMasked: true,
              contactId: null,
              contactName: null,
              employeeUserId: "emp-1",
              employeeName: "Riya Rep",
              durationSeconds: 142,
              source: "SIM1",
              deviceId: "dev-1",
              deviceModel: "Pixel 8",
              recordingAvailable: false,
              leadStatus: null,
              nextFollowUpAt: null,
              notesPreview: null,
              dealStatus: null,
            },
          ],
          page: 0,
          size: 25,
          totalElements: 1,
          totalPages: 1,
          hasEnrolledDevice: true,
          phoneMaskingApplied: true,
        }),
        { status: 200, headers: { "Content-Type": "application/json" } },
      ),
    );

    const page = await fetchCallEvents("http://localhost:8080", "jwt-emp", "org-1", {
      search: "3210",
      callType: "INCOMING",
      recordingAvailable: false,
      page: 0,
      size: 25,
      sortBy: "eventTimestamp",
      sortDir: "desc",
    });

    const calledUrl = fetchMock.mock.calls[0]?.[0] as string;
    const url = new URL(calledUrl);
    expect(url.pathname).toBe("/api/v1/call-events");
    expect(url.searchParams.get("search")).toBe("3210");
    expect(url.searchParams.get("callType")).toBe("INCOMING");
    expect(url.searchParams.get("recordingAvailable")).toBe("false");
    expect(url.searchParams.get("page")).toBe("0");
    expect(url.searchParams.get("size")).toBe("25");
    expect(url.searchParams.get("sortBy")).toBe("eventTimestamp");
    expect(url.searchParams.get("sortDir")).toBe("desc");
    expect(page.phoneMaskingApplied).toBe(true);
    expect(page.items[0]?.phoneNumber).toBe("******3210");
  });

  it("exports call logs CSV blob and maps non-JSON export errors to EXPORT_FAILED", async () => {
    const fetchMock = vi.spyOn(globalThis, "fetch").mockResolvedValueOnce(
      new Response("Call Event ID,Phone Number\ncall-1,+919876543210\n", {
        status: 200,
        headers: { "Content-Type": "text/csv" },
      }),
    );

    const blob = await exportCallLogsCsvBlob(
      "http://localhost:8080///",
      "jwt-owner",
      "org-1",
      { callType: "OUTGOING" },
    );

    expect(fetchMock).toHaveBeenCalledWith(
      "http://localhost:8080/api/v1/call-events/export?callType=OUTGOING",
      expect.objectContaining({
        method: "GET",
        headers: expect.objectContaining({
          Authorization: "Bearer jwt-owner",
          "X-Organization-Id": "org-1",
        }),
      }),
    );
    expect(blob.size).toBeGreaterThan(0);
    expect(blob.type).toContain("text/csv");
    const csvText = await readBlobText(blob);
    expect(csvText).toContain("+919876543210");

    fetchMock.mockResolvedValueOnce(
      new Response("Service Unavailable", {
        status: 503,
        headers: { "X-Correlation-Id": "corr-exp" },
      }),
    );

    await expect(
      exportCallLogsCsvBlob("http://localhost:8080", "jwt-owner", "org-1"),
    ).rejects.toEqual(
      new ApiClientError("Unable to export call logs", "EXPORT_FAILED", 503, "corr-exp"),
    );
  });

  it("creates device pairing token, revokes device, and submits call amendment", async () => {
    const fetchMock = vi.spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            id: "pt-1",
            pairingToken: "PAIR-998877",
            organizationCode: "ORG-ACME12",
            organizationName: "Acme Sales",
            targetUserId: "emp-1",
            expiresAt: "2026-12-09T10:30:00Z",
          }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            id: "dev-1",
            organizationId: "org-1",
            userId: "emp-1",
            employeeName: "Riya Rep",
            employeeEmail: "riya@acme.test",
            appDeviceId: "android-uuid-1",
            model: "Samsung SM-S921B",
            osVersion: "Android 15 (API 35)",
            appVersion: "1.0.0",
            recordingCapable: false,
            capabilityNotes: "Android 10+ restricts third-party call recording",
            status: "REVOKED",
            lastSeenAt: "2026-12-09T09:00:00Z",
            lastSyncAt: "2026-12-09T09:00:00Z",
            lastSyncErrorCategory: null,
            lastSyncErrorMessage: null,
            revokedAt: "2026-12-09T09:30:00Z",
            createdAt: "2026-12-08T09:00:00Z",
          }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            id: "amd-1",
            fieldName: "durationSeconds",
            previousValue: "142",
            amendedValue: "180",
            reason: "Adjusted after carrier billing verification",
            amendedByUserId: "owner-1",
            amendedByName: "Owner",
            createdAt: "2026-12-09T09:45:00Z",
          }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      );

    const token = await createPairingToken("http://localhost:8080", "jwt-owner", "org-1", "emp-1");
    expect(token.pairingToken).toBe("PAIR-998877");
    expect(fetchMock).toHaveBeenNthCalledWith(
      1,
      "http://localhost:8080/api/v1/devices/pairing-tokens",
      expect.objectContaining({
        method: "POST",
        body: JSON.stringify({ targetUserId: "emp-1" }),
      }),
    );

    const revoked = await revokeDevice("http://localhost:8080", "jwt-owner", "org-1", "dev-1");
    expect(revoked.status).toBe("REVOKED");
    expect(fetchMock).toHaveBeenNthCalledWith(
      2,
      "http://localhost:8080/api/v1/devices/dev-1/revoke",
      expect.objectContaining({ method: "POST" }),
    );

    const amendment = await addCallAmendment(
      "http://localhost:8080",
      "jwt-owner",
      "org-1",
      "call-1",
      {
        fieldName: "durationSeconds",
        amendedValue: "180",
        reason: "Adjusted after carrier billing verification",
      },
    );
    expect(amendment.amendedValue).toBe("180");
    expect(fetchMock).toHaveBeenNthCalledWith(
      3,
      "http://localhost:8080/api/v1/call-events/call-1/amendments",
      expect.objectContaining({ method: "POST" }),
    );
  });

  it("handles Phase 4 CRM contact creation, merge, follow-up, close deal, and reopen deal", async () => {
    const sampleContact = {
      id: "c-1",
      organizationId: "org-1",
      ownerUserId: "u-1",
      ownerName: "Owner",
      fullName: "Aarav Mehta",
      primaryPhone: "+919876543210",
      primaryPhoneNormalized: "+919876543210",
      phoneMasked: false,
      email: "aarav@test.com",
      company: "Mehta Corp",
      source: "ANDROID",
      leadStatus: "INTERESTED",
      tags: ["vip"],
      customFields: {},
      phones: [
        {
          id: "p-1",
          label: "MOBILE",
          phoneNumber: "+919876543210",
          phoneNormalized: "+919876543210",
          isPrimary: true,
        },
      ],
      duplicateCandidates: [],
      notes: [],
      deals: [],
      timeline: [],
      createdAt: "2026-12-09T09:00:00Z",
      updatedAt: "2026-12-09T09:00:00Z",
    };

    const sampleDeal = {
      id: "opp-1",
      contactId: "c-1",
      contactName: "Aarav Mehta",
      contactPhone: "+919876543210",
      phoneMasked: false,
      ownerUserId: "u-1",
      ownerName: "Owner",
      title: "Enterprise Tier",
      status: "CLOSED_WON" as const,
      amount: 50000,
      currency: "INR",
      expectedCloseDate: null,
      actualCloseAt: "2026-12-09T10:00:00Z",
      closeReason: "PO received",
      notes: null,
      closeCount: 1,
      lastActivityAt: "2026-12-09T10:00:00Z",
      createdAt: "2026-12-09T09:00:00Z",
      history: [],
    };

    const fetchMock = vi
      .spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response(JSON.stringify(sampleContact), {
          status: 201,
          headers: { "Content-Type": "application/json" },
        }),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify(sampleContact), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            id: "fu-1",
            contactId: "c-1",
            contactName: "Aarav Mehta",
            callEventId: null,
            ownerUserId: "u-1",
            ownerName: "Owner",
            title: "Send contract",
            notes: null,
            dueAt: "2026-12-10T09:00:00Z",
            status: "PENDING",
            overdue: false,
            completedAt: null,
            createdAt: "2026-12-09T09:10:00Z",
          }),
          { status: 201, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify(sampleDeal), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ ...sampleDeal, status: "REOPENED" }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      );

    const created = await createContact("http://localhost:8080", "jwt", "org-1", {
      fullName: "Aarav Mehta",
      phones: [{ label: "MOBILE", phoneNumber: "+919876543210", isPrimary: true }],
    });
    expect(created.id).toBe("c-1");

    await mergeContacts("http://localhost:8080", "jwt", "org-1", "c-1", {
      sourceContactId: "c-2",
      reason: "Duplicate",
    });
    expect(fetchMock).toHaveBeenNthCalledWith(
      2,
      "http://localhost:8080/api/v1/contacts/c-1/merge",
      expect.objectContaining({ method: "POST" }),
    );

    const fu = await createFollowUp("http://localhost:8080", "jwt", "org-1", {
      contactId: "c-1",
      title: "Send contract",
      dueAt: "2026-12-10T09:00:00Z",
    });
    expect(fu.status).toBe("PENDING");

    const closed = await closeOpportunity(
      "http://localhost:8080",
      "jwt",
      "org-1",
      "opp-1",
      { outcome: "CLOSED_WON", closeReason: "PO received" },
    );
    expect(closed.closeCount).toBe(1);

    const reopened = await reopenOpportunity(
      "http://localhost:8080",
      "jwt",
      "org-1",
      "opp-1",
      { reason: "Add seats" },
    );
    expect(reopened.status).toBe("REOPENED");
  });

  it("fetches summary reports with date, employee, callType, and excludeNumbers filters", async () => {
    const fetchMock = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({
          timezone: "Asia/Kolkata",
          workingWindowDescription: "09:30-18:30 (Asia/Kolkata)",
          excludedNumbersApplied: true,
          excludedCallsOmitted: 2,
          phoneMaskingApplied: false,
          kpis: {
            totalCalls: 4,
            connectedCalls: 3,
            neverAttendedCount: 1,
            notPickedUpByClientCount: 0,
            uniqueClients: 3,
            totalDurationSeconds: 180,
            avgConnectedDurationSeconds: 60,
            workingHoursCalls: 3,
            workingHoursDurationSeconds: 150,
            nonWorkingHoursCalls: 1,
            nonWorkingHoursDurationSeconds: 30,
          },
          callTypeBreakdown: [
            { callType: "INCOMING", count: 2, totalDurationSeconds: 120 },
          ],
          employeeSummaries: [],
          dayWiseBreakdown: [
            {
              date: "2026-12-09",
              totalCalls: 4,
              connectedCalls: 3,
              totalDurationSeconds: 180,
            },
          ],
          hourlyBreakdown: [],
          monthlyBreakdown: [],
          neverAttendedCalls: [],
          notPickedUpCalls: [],
          uniqueClientsList: [],
        }),
        { status: 200, headers: { "Content-Type": "application/json" } },
      ),
    );

    const summary = await fetchSummaryReport(
      "http://localhost:8080",
      "jwt",
      "org-1",
      {
        fromDate: "2026-12-01",
        toDate: "2026-12-09",
        excludeNumbers: true,
      },
    );

    expect(fetchMock).toHaveBeenCalledWith(
      "http://localhost:8080/api/v1/reports/summary?fromDate=2026-12-01&toDate=2026-12-09&excludeNumbers=true",
      expect.objectContaining({ method: "GET" }),
    );
    expect(summary.excludedCallsOmitted).toBe(2);
    expect(summary.kpis.connectedCalls).toBe(3);
  });

  it("submits excluded phone numbers for Owner/Admin management", async () => {
    const fetchMock = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({
          id: "excl-1",
          phoneOriginal: "+919800000099",
          phoneNormalized: "+919800000099",
          reason: "Internal QA handset",
          createdByUserId: "user-owner",
          createdByName: "Asha Owner",
          createdAt: "2026-12-09T09:00:00Z",
        }),
        { status: 200, headers: { "Content-Type": "application/json" } },
      ),
    );

    const created = await addExcludedNumber(
      "http://localhost:8080",
      "jwt",
      "org-1",
      { phoneNumber: "+919800000099", reason: "Internal QA handset" },
    );

    expect(fetchMock).toHaveBeenCalledWith(
      "http://localhost:8080/api/v1/reports/excluded-numbers",
      expect.objectContaining({ method: "POST" }),
    );
    expect(created.phoneNormalized).toBe("+919800000099");
  });

  it("handles immediate Blob (200) and async queued ExportJob (202) report export responses", async () => {
    const fetchMock = vi
      .spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response("timestamp,callType\n2026-12-09,INCOMING\n", {
          status: 200,
          headers: {
            "Content-Type": "text/csv",
            "Content-Disposition": 'attachment; filename="call-history.csv"',
          },
        }),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            id: "job-1",
            exportType: "CALL_HISTORY_REPORT",
            format: "XLSX",
            status: "QUEUED",
            rowCount: 1500,
            fileName: null,
            requestedByUserId: "user-1",
            requestedByName: "Asha Owner",
            errorCategory: null,
            errorMessage: null,
            expiresAt: null,
            completedAt: null,
            createdAt: "2026-12-09T09:05:00Z",
          }),
          { status: 202, headers: { "Content-Type": "application/json" } },
        ),
      );

    const immediate = await requestReportExport(
      "http://localhost:8080",
      "jwt",
      "org-1",
      {
        exportType: "CALL_HISTORY_REPORT",
        format: "CSV",
        excludeNumbers: true,
      },
    );

    expect(immediate.kind).toBe("immediate");
    if (immediate.kind === "immediate") {
      expect(immediate.fileName).toBe("call-history.csv");
      expect(immediate.blob.size).toBeGreaterThan(0);
      expect(immediate.blob.type).toContain("text/csv");
      expect(await readBlobText(immediate.blob)).toContain("INCOMING");
    }

    const queued = await requestReportExport(
      "http://localhost:8080",
      "jwt",
      "org-1",
      {
        exportType: "CALL_HISTORY_REPORT",
        format: "XLSX",
        forceAsync: true,
      },
    );

    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(queued.kind).toBe("queued");
    if (queued.kind === "queued") {
      expect(queued.job.status).toBe("QUEUED");
      expect(queued.job.format).toBe("XLSX");
    }
  });

  it("handles Phase 6 recording upload sessions, listing, and verbatim transcripts", async () => {
    const sampleRecording = {
      id: "rec-1",
      callEventId: "call-1",
      ownerUserId: "emp-1",
      ownerName: "Riya Rep",
      sourceType: "USER_UPLOAD",
      sourceDeviceId: null,
      consentAttested: true,
      consentNoticeSnapshot: "Consent confirmed",
      status: "PENDING_UPLOAD",
      originalFilename: "demo.wav",
      contentType: "audio/wav",
      sizeBytes: 16,
      durationSeconds: 12,
      checksumSha256: "a".repeat(64),
      retentionState: "ACTIVE",
      retainUntil: null,
      callType: "INCOMING",
      phoneNumber: "9876543210",
      contactName: "Acme Lead",
      callTimestamp: "2026-12-10T09:00:00Z",
      latestTranscriptionJobId: null,
      latestTranscriptionStatus: null,
      transcriptAvailable: false,
      aiScore: null,
      aiInsightStatus: null,
      createdAt: "2026-12-10T09:05:00Z",
      updatedAt: "2026-12-10T09:05:00Z",
    };

    const fetchMock = vi
      .spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            recording: sampleRecording,
            uploadUrl: "/api/v1/recordings/rec-1/upload?token=tok1",
            uploadToken: "tok1",
            expiresAt: "2026-12-10T09:20:00Z",
          }),
          { status: 201, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(new Response(null, { status: 204 }))
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({ ...sampleRecording, status: "AVAILABLE" }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            items: [{ ...sampleRecording, status: "AVAILABLE", transcriptAvailable: true }],
            page: 0,
            size: 20,
            totalElements: 1,
            totalPages: 1,
            phoneMaskingApplied: false,
            quota: {
              usedBytes: 16,
              quotaBytes: 1048576,
              availableCount: 1,
              recordingEnabled: true,
              recordingConsentNotice: "Consent confirmed",
              retentionDays: 180,
            },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            id: "job-1",
            recordingId: "rec-1",
            originalFilename: "demo.wav",
            status: "QUEUED",
            languageCode: "en",
            provider: "mock",
            modelVersion: null,
            attemptCount: 0,
            maxAttempts: 3,
            reprocessOfJobId: null,
            failureCategory: null,
            failureMessage: null,
            requestedByUserId: "emp-1",
            requestedByName: "Riya Rep",
            startedAt: null,
            completedAt: null,
            createdAt: "2026-12-10T09:06:00Z",
            updatedAt: "2026-12-10T09:06:00Z",
          }),
          { status: 201, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            id: "tr-1",
            recordingId: "rec-1",
            transcriptionJobId: "job-1",
            transcriptText: "Rep: Hello demo",
            segments: [{ startSeconds: 0.0, endSeconds: 2.5, speaker: "Rep", text: "Hello demo" }],
            detectedLanguage: "en",
            provider: "mock",
            modelVersion: "mock-stt-v1",
            confidenceScore: 0.95,
            aiGenerated: false,
            contentLabel: "VERBATIM_TRANSCRIPT",
            createdAt: "2026-12-10T09:06:05Z",
          }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      );

    const session = await createRecordingUploadSession("http://localhost:8080", "jwt", "org-1", {
      callEventId: "call-1",
      consentAttested: true,
      filename: "demo.wav",
      contentType: "audio/wav",
      sizeBytes: 16,
      checksumSha256: "a".repeat(64),
    });
    expect(session.recording.status).toBe("PENDING_UPLOAD");

    await uploadRecordingBytes("http://localhost:8080", "jwt", "org-1", session.uploadUrl, new Uint8Array(16));
    const completed = await completeRecordingUpload(
      "http://localhost:8080",
      "jwt",
      "org-1",
      "rec-1",
      session.uploadToken,
    );
    expect(completed.status).toBe("AVAILABLE");

    const page = await listRecordings("http://localhost:8080", "jwt", "org-1", { status: "AVAILABLE" });
    expect(page.totalElements).toBe(1);

    const job = await startTranscriptionJob("http://localhost:8080", "jwt", "org-1", "rec-1", {
      languageCode: "en",
    });
    expect(job.status).toBe("QUEUED");

    const transcript = await fetchTranscriptForRecording("http://localhost:8080", "jwt", "org-1", "rec-1");
    expect(transcript.aiGenerated).toBe(false);
    expect(transcript.contentLabel).toBe("VERBATIM_TRANSCRIPT");
    expect(transcript.segments[0]?.text).toBe("Hello demo");
    expect(fetchMock).toHaveBeenCalledTimes(6);
  });

  it("supports Phase 7 AI insights retrieval, inaccuracy flagging, and human-approved follow-up creation", async () => {
    const sampleInsight = {
      id: "ins-1",
      recordingId: "rec-1",
      transcriptionJobId: "job-1",
      transcriptId: "tr-1",
      status: "COMPLETED",
      summary: "Customer asked for enterprise annual pricing breakdown.",
      conversationPurpose: "Commercial pricing qualification",
      customerIntent: "High buying intent",
      keyTopics: ["Pricing", "Annual contract"],
      objections: ["Procurement timeline"],
      commitments: ["Rep committed to send pricing today"],
      suggestedNextSteps: ["Send enterprise pricing sheet"],
      score: 88,
      provider: "mock",
      modelVersion: "mock-insights-v1",
      promptTemplateVersion: "callos-insights-v1",
      schemaVersion: "1.0",
      validationPassed: true,
      failureCategory: null,
      failureMessage: null,
      flaggedInaccurate: false,
      flagReason: null,
      flaggedAt: null,
      aiGenerated: true,
      contentLabel: "AI_GENERATED_INTERPRETATION",
      createdAt: "2026-12-10T09:06:10Z",
      updatedAt: "2026-12-10T09:06:10Z",
    };

    const fetchMock = vi
      .spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response(JSON.stringify(sampleInsight), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify(sampleInsight), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            ...sampleInsight,
            flaggedInaccurate: true,
            flagReason: "Wrong discount tier",
            flaggedAt: "2026-12-10T09:07:00Z",
          }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            id: "fu-1",
            contactId: "c-1",
            contactName: "Acme Lead",
            callEventId: "call-1",
            ownerUserId: "emp-1",
            ownerName: "Riya Rep",
            title: "Send enterprise pricing sheet",
            notes: "Human-approved from AI Call Insights",
            dueAt: "2026-12-11T10:00:00Z",
            status: "PENDING",
            overdue: false,
            completedAt: null,
            createdAt: "2026-12-10T09:08:00Z",
          }),
          { status: 201, headers: { "Content-Type": "application/json" } },
        ),
      );

    const fetched = await fetchAiInsightsForRecording("http://localhost:8080", "jwt", "org-1", "rec-1");
    expect(fetched.aiGenerated).toBe(true);
    expect(fetched.contentLabel).toBe("AI_GENERATED_INTERPRETATION");
    expect(fetched.score).toBe(88);

    const generated = await generateAiInsights("http://localhost:8080", "jwt", "org-1", "rec-1");
    expect(generated.status).toBe("COMPLETED");

    const flagged = await flagAiInsightInaccuracy("http://localhost:8080", "jwt", "org-1", "rec-1", {
      flagged: true,
      reason: "Wrong discount tier",
    });
    expect(flagged.flaggedInaccurate).toBe(true);

    const createdFollowUp = await applyAiFollowUpSuggestion("http://localhost:8080", "jwt", "org-1", "rec-1", {
      suggestionIndex: 0,
      dueAt: "2026-12-11T10:00:00Z",
    });
    expect(createdFollowUp.title).toBe("Send enterprise pricing sheet");
    expect(fetchMock).toHaveBeenCalledTimes(4);
  });

  it("supports Phase 8 integrations catalog, webhook lifecycle, secret rotation, and delivery replay", async () => {
    const sampleIntegration = {
      id: "int-1",
      name: "Zoho Flow",
      connectorType: "ZOHO_CRM_FLOW",
      status: "ACTIVE",
      endpointUrl: "https://hooks.zoho.example.com/flow/1",
      subscribedEvents: ["call.created", "followup.created"],
      signingSecretMasked: "••••abcd",
      authHeaderName: "X-Zoho-Flow-Key",
      authTokenMasked: "••••9876",
      config: { module: "Leads" },
      lastTestedAt: null,
      lastTestStatus: null,
      lastTestMessage: null,
      lastDeliveryAt: null,
      lastDeliveryStatus: null,
      createdAt: "2026-12-10T10:00:00Z",
      updatedAt: "2026-12-10T10:00:00Z",
    };

    const sampleDelivery = {
      id: "del-1",
      integrationId: "int-1",
      integrationName: "Zoho Flow",
      connectorType: "ZOHO_CRM_FLOW",
      webhookEventId: "evt-1",
      eventType: "call.created",
      status: "FAILED",
      attemptCount: 1,
      maxAttempts: 5,
      nextAttemptAt: "2026-12-10T10:05:00Z",
      lastAttemptAt: "2026-12-10T10:01:00Z",
      lastHttpStatus: 422,
      lastLatencyMs: 18,
      responseCategory: "HTTP_4XX",
      safeErrorMessage: "Rejected HTTP 422",
      replayedFromDeliveryId: null,
      replayCount: 0,
      deliveredAt: null,
      createdAt: "2026-12-10T10:01:00Z",
      updatedAt: "2026-12-10T10:01:00Z",
    };

    const fetchMock = vi
      .spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            health: {
              activeConnections: 1,
              pausedConnections: 0,
              deliveredLast24h: 10,
              failedLast24h: 1,
              inQueueCount: 0,
            },
            catalog: [],
            supportedEvents: [],
            schemaVersion: "2026-12-01",
            verificationGuideMarkdown: "Verify signature",
          }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({ integration: sampleIntegration, signingSecret: "whsec_secret_1" }),
          { status: 201, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify([sampleIntegration]), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            integration: sampleIntegration,
            success: true,
            httpStatus: 200,
            latencyMs: 15,
            responseCategory: "DELIVERED",
            safeDiagnostic: "Delivered HTTP 200",
          }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({ integration: sampleIntegration, signingSecret: "whsec_rotated_2" }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ ...sampleIntegration, status: "PAUSED" }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify(sampleIntegration), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({ items: [sampleDelivery], page: 0, size: 20, totalElements: 1, totalPages: 1 }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            ...sampleDelivery,
            id: "del-2",
            status: "QUEUED",
            replayedFromDeliveryId: "del-1",
          }),
          { status: 201, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(new Response(null, { status: 204 }));

    const cat = await fetchIntegrationCatalogAndHealth("http://localhost:8080", "jwt", "org-1");
    expect(cat.health.deliveredLast24h).toBe(10);

    const created = await createIntegration("http://localhost:8080", "jwt", "org-1", {
      name: "Zoho Flow",
      connectorType: "ZOHO_CRM_FLOW",
      endpointUrl: "https://hooks.zoho.example.com/flow/1",
      subscribedEvents: ["call.created", "followup.created"],
    });
    expect(created.signingSecret).toBe("whsec_secret_1");

    expect(await listIntegrations("http://localhost:8080", "jwt", "org-1")).toHaveLength(1);
    expect((await testIntegration("http://localhost:8080", "jwt", "org-1", "int-1")).success).toBe(true);
    expect((await rotateIntegrationSecret("http://localhost:8080", "jwt", "org-1", "int-1")).signingSecret).toBe(
      "whsec_rotated_2",
    );
    expect((await pauseIntegration("http://localhost:8080", "jwt", "org-1", "int-1")).status).toBe("PAUSED");
    expect((await resumeIntegration("http://localhost:8080", "jwt", "org-1", "int-1")).status).toBe("ACTIVE");
    expect(
      (await listWebhookDeliveries("http://localhost:8080", "jwt", "org-1", { status: "FAILED" })).items,
    ).toHaveLength(1);
    expect((await replayWebhookDelivery("http://localhost:8080", "jwt", "org-1", "del-1")).replayedFromDeliveryId).toBe(
      "del-1",
    );
    await disconnectIntegration("http://localhost:8080", "jwt", "org-1", "int-1");
    expect(fetchMock).toHaveBeenCalledTimes(10);
  });

  it("supports Phase 9 billing overview, checkout creation, invoices, PDF download, and cancellation", async () => {
    const sampleSub = {
      id: "sub-1",
      planCode: "STARTER",
      billingCycle: "MONTHLY",
      status: "ACTIVE",
      seatLimit: 3,
      usedSeats: 2,
      baseStorageBytes: 5368709120,
      addonStorageBytes: 0,
      totalStorageBytes: 5368709120,
      usedStorageBytes: 128,
      baseTranscriptionMinutes: 300,
      addonTranscriptionMinutes: 0,
      totalTranscriptionMinutes: 300,
      usedTranscriptionMinutes: 4,
      currentPeriodStart: "2026-12-01T00:00:00Z",
      currentPeriodEnd: "2026-12-31T00:00:00Z",
      graceUntil: null,
      cancelAtPeriodEnd: false,
      cancelledAt: null,
    };
    const sampleInvoice = {
      id: "inv-1",
      paymentTransactionId: "tx-1",
      invoiceNumber: "INV-202612-000001",
      status: "PAID",
      sellerLegalName: "Shraviq CallOS Technologies Pvt. Ltd.",
      sellerGstin: "27AABCS1429B1ZS",
      sellerState: "Maharashtra",
      buyerName: "Acme Corp",
      buyerGstin: null,
      buyerState: "Maharashtra",
      lineDescription: "CallOS STARTER Plan",
      sacCode: "998314",
      currency: "INR",
      subtotalPaise: 99800,
      cgstRateBps: 900,
      cgstPaise: 8982,
      sgstRateBps: 900,
      sgstPaise: 8982,
      igstRateBps: 0,
      igstPaise: 0,
      taxTotalPaise: 17964,
      totalPaise: 117764,
      paymentMethod: "UPI",
      issuedAt: "2026-12-10T10:00:00Z",
    };

    const fetchMock = vi
      .spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            subscription: sampleSub,
            availablePlans: [],
            availableAddons: [],
            activeProvider: "mock",
            sellerLegalName: "Shraviq CallOS Technologies Pvt. Ltd.",
            sellerGstin: "27AABCS1429B1ZS",
            sellerState: "Maharashtra",
          }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            id: "chk-1",
            checkoutType: "PLAN_CHANGE",
            targetPlanCode: "GROWTH",
            targetBillingCycle: "MONTHLY",
            targetSeatCount: 3,
            addonCode: null,
            addonQuantity: 1,
            subtotalPaise: 299700,
            cgstPaise: 26973,
            sgstPaise: 26973,
            igstPaise: 0,
            taxTotalPaise: 53946,
            totalPaise: 353646,
            currency: "INR",
            provider: "mock",
            providerOrderId: "order_mock_1",
            providerKeyId: "rzp_test_mock_key",
            checkoutMode: "MOCK_SANDBOX",
            status: "CREATED",
            expiresAt: "2026-12-10T11:00:00Z",
          }),
          { status: 201, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify([
            {
              id: "tx-1",
              checkoutSessionId: "chk-1",
              provider: "mock",
              providerPaymentId: "pay_mock_1",
              providerOrderId: "order_mock_1",
              amountPaise: 353646,
              refundedPaise: 0,
              currency: "INR",
              paymentMethod: "UPI",
              status: "PAID",
              failureCode: null,
              failureReason: null,
              paidAt: "2026-12-10T10:05:00Z",
              createdAt: "2026-12-10T10:05:00Z",
            },
          ]),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify([sampleInvoice]), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            downloadUrl: "/api/v1/billing/invoices/inv-1/download?token=tok1",
            filename: "INV-202612-000001.pdf",
            expiresAt: "2026-12-10T10:15:00Z",
          }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(new Uint8Array([37, 80, 68, 70]), {
          status: 200,
          headers: {
            "Content-Type": "application/pdf",
            "Content-Disposition": 'inline; filename="INV-202612-000001.pdf"',
          },
        }),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ ...sampleSub, cancelAtPeriodEnd: true }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      );

    const ov = await fetchBillingOverview("http://localhost:8080", "jwt", "org-1");
    expect(ov.subscription.planCode).toBe("STARTER");

    const chk = await createBillingCheckout("http://localhost:8080", "jwt", "org-1", {
      checkoutType: "PLAN_CHANGE",
      planCode: "GROWTH",
      billingCycle: "MONTHLY",
      seatCount: 3,
    });
    expect(chk.totalPaise).toBe(353646);

    const payments = await listBillingPayments("http://localhost:8080", "jwt", "org-1");
    expect(payments[0]?.status).toBe("PAID");

    const invoices = await listBillingInvoices("http://localhost:8080", "jwt", "org-1");
    expect(invoices[0]?.invoiceNumber).toBe("INV-202612-000001");

    const pdf = await downloadInvoicePdfBlob("http://localhost:8080", "jwt", "org-1", "inv-1");
    expect(pdf.filename).toBe("INV-202612-000001.pdf");

    const cancelled = await cancelBillingSubscription("http://localhost:8080", "jwt", "org-1", "Done");
    expect(cancelled.cancelAtPeriodEnd).toBe(true);
    expect(fetchMock).toHaveBeenCalledTimes(7);
  });

  it("validates Phase 10 operational diagnostics, retention policy, and purge sweep payloads", async () => {
    const samplePolicy = {
      callRetentionDays: 1095,
      recordingRetentionDays: 180,
      exportRetentionDays: 7,
      webhookRetentionDays: 90,
      auditRetentionDays: 365,
      invoiceRetentionDays: 2920,
      invoicesStatutoryLocked: true,
    };
    const fetchMock = vi
      .spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            serviceStatus: "UP",
            databaseHealthy: true,
            databaseLatencyMs: 2,
            storageProvider: "local",
            rateLimitProvider: "jdbc",
            poolStats: {
              provider: "HikariCP",
              activeConnections: 1,
              idleConnections: 4,
              totalConnections: 5,
              maxPoolSize: 20,
            },
            slaTargets: {
              availabilityTargetPercent: "99.5",
              rpoHours: 24,
              rtoHours: 4,
              targetApiP95Ms: 500,
              targetReportP95Ms: 2000,
            },
            queueStats: {
              queuedExports: 0,
              queuedTranscriptions: 0,
              pendingWebhookDeliveries: 0,
              deadLetterWebhookDeliveries: 0,
              legalHoldRecordings: 1,
            },
            retentionPolicy: samplePolicy,
            recentPurgeRuns: [],
            capturedAtUtc: "2026-12-10T14:10:00Z",
          }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ ...samplePolicy, recordingRetentionDays: 90 }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            runId: "run-10",
            organizationId: "org-1",
            triggerMode: "DRY_RUN",
            dryRun: true,
            purgedRecordings: 1,
            purgedTranscripts: 1,
            purgedInsights: 0,
            purgedExports: 0,
            purgedWebhookDeliveries: 0,
            purgedWebhookEvents: 0,
            skippedLegalHoldRecordings: 1,
            invoicesPreservedUnderStatutoryHold: true,
            durationMs: 9,
            executedAt: "2026-12-10T14:11:00Z",
          }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      );

    const diag = await fetchOpsDiagnostics("http://localhost:8080", "jwt", "org-1");
    expect(diag.slaTargets.availabilityTargetPercent).toBe("99.5");
    expect(diag.rateLimitProvider).toBe("jdbc");

    const updated = await updateRetentionPolicy("http://localhost:8080", "jwt", "org-1", {
      callRetentionDays: 1095,
      recordingRetentionDays: 90,
      exportRetentionDays: 7,
      webhookRetentionDays: 90,
      auditRetentionDays: 365,
    });
    expect(updated.recordingRetentionDays).toBe(90);

    const sweep = await runRetentionSweep("http://localhost:8080", "jwt", "org-1", true);
    expect(sweep.dryRun).toBe(true);
    expect(sweep.invoicesPreservedUnderStatutoryHold).toBe(true);
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });
});
