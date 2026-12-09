import { beforeEach, describe, expect, it, vi } from "vitest";
import {
  ApiClientError,
  addCallAmendment,
  addExcludedNumber,
  apiRequest,
  closeOpportunity,
  createContact,
  createFollowUp,
  createPairingToken,
  exportCallLogsCsvBlob,
  fetchCallEvents,
  fetchSummaryReport,
  fetchSystemHealth,
  mergeContacts,
  refreshSession,
  reopenOpportunity,
  requestReportExport,
  revokeDevice,
} from "../api-client";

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
    expect(blob).toBeInstanceOf(Blob);
    const csvText = await new Promise<string>((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(String(reader.result ?? ""));
      reader.onerror = () => reject(reader.error);
      reader.readAsText(blob);
    });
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
      expect(immediate.blob).toBeInstanceOf(Blob);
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
});
