import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import ReportsPage from "../page";
import * as apiClient from "@/lib/api-client";

const replaceMock = vi.fn();
const pushMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: replaceMock, push: pushMock }),
  usePathname: () => "/reports",
}));

let mockCapabilities = ["reports.read", "exports.create", "settings.manage", "calls.read.organization"];
const hasCapabilityFn = (cap: string) => mockCapabilities.includes(cap);

const stableAuthState = {
  status: "authenticated" as const,
  accessToken: "jwt-1",
  user: {
    userId: "owner-1",
    email: "owner@example.com",
    fullName: "Owner User",
    emailVerified: true,
    activeOrganizationId: "org-1",
    activeRole: "OWNER" as const,
    capabilities: mockCapabilities,
    memberships: [
      {
        membershipId: "m-1",
        organizationId: "org-1",
        organizationName: "Acme Corp",
        organizationCode: "ORG-ABC123",
        timezone: "Asia/Kolkata",
        role: "OWNER" as const,
        capabilities: mockCapabilities,
        teamId: null,
      },
    ],
  },
  apiBaseUrl: "http://localhost:8080",
  applySession: vi.fn(),
  login: vi.fn(),
  register: vi.fn(),
  logout: vi.fn().mockResolvedValue(undefined),
  selectOrganization: vi.fn(),
  reloadSession: vi.fn(),
  hasCapability: hasCapabilityFn,
};

vi.mock("@/lib/auth-context", () => ({
  useAuth: () => stableAuthState,
}));

describe("ReportsPage", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    mockCapabilities = [
      "reports.read",
      "exports.create",
      "settings.manage",
      "calls.read.organization",
    ];
    vi.spyOn(apiClient, "listMembers").mockResolvedValue([]);
    vi.spyOn(apiClient, "listExcludedNumbers").mockResolvedValue([]);
    vi.spyOn(apiClient, "listExportJobs").mockResolvedValue([]);
    vi.spyOn(apiClient, "fetchCallHistoryReport").mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
      timezone: "Asia/Kolkata",
      excludedCallsOmitted: 1,
      phoneMaskingApplied: false,
    });
  });

  it("renders summary KPIs, employee table, and queues async XLSX export", async () => {
    vi.spyOn(apiClient, "fetchSummaryReport").mockResolvedValue({
      timezone: "Asia/Kolkata",
      workingWindowDescription: "09:30–18:30 (Asia/Kolkata, 60 min break, 480 min net shift)",
      excludedNumbersApplied: true,
      excludedCallsOmitted: 1,
      phoneMaskingApplied: false,
      kpis: {
        totalCalls: 5,
        connectedCalls: 3,
        neverAttendedCount: 1,
        notPickedUpByClientCount: 1,
        uniqueClients: 4,
        totalDurationSeconds: 240,
        avgConnectedDurationSeconds: 80,
        workingHoursCalls: 4,
        workingHoursDurationSeconds: 220,
        nonWorkingHoursCalls: 1,
        nonWorkingHoursDurationSeconds: 20,
      },
      callTypeBreakdown: [
        { callType: "INCOMING", count: 3, totalDurationSeconds: 180 },
        { callType: "OUTGOING", count: 2, totalDurationSeconds: 60 },
      ],
      employeeSummaries: [
        {
          employeeUserId: "emp-1",
          employeeName: "Riya Rep",
          totalCalls: 5,
          totalDurationSeconds: 240,
          connectedCalls: 3,
          avgConnectedDurationSeconds: 80,
          neverAttendedCount: 1,
          notPickedUpByClientCount: 1,
          uniqueClients: 4,
          workingHoursCalls: 4,
          workingHoursDurationSeconds: 220,
          nonWorkingHoursCalls: 1,
          nonWorkingHoursDurationSeconds: 20,
          incomingCalls: 3,
          outgoingCalls: 2,
          missedCalls: 0,
          rejectedCalls: 0,
          blockedCalls: 0,
        },
      ],
      dayWiseBreakdown: [],
      hourlyBreakdown: [],
      monthlyBreakdown: [],
      neverAttendedCalls: [],
      notPickedUpCalls: [],
      uniqueClientsList: [],
    });

    const exportSpy = vi.spyOn(apiClient, "requestReportExport").mockResolvedValue({
      kind: "queued",
      job: {
        id: "job-1",
        exportType: "CALL_HISTORY_REPORT",
        format: "XLSX",
        status: "QUEUED",
        rowCount: 0,
        fileName: null,
        requestedByUserId: "owner-1",
        requestedByName: "Owner User",
        errorCategory: null,
        errorMessage: null,
        expiresAt: null,
        completedAt: null,
        createdAt: "2026-12-09T10:00:00Z",
      },
    });

    render(<ReportsPage />);

    expect(await screen.findByText("Riya Rep")).toBeInTheDocument();
    expect(screen.getAllByText("01:20")).toHaveLength(2);
    expect(screen.getByText(/1 excluded calls omitted/)).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Export XLSX/i }));

    await waitFor(() => {
      expect(exportSpy).toHaveBeenCalledWith(
        "http://localhost:8080",
        "jwt-1",
        "org-1",
        expect.objectContaining({ format: "XLSX" }),
      );
    });
    expect(
      await screen.findByText(/Async export queued \(XLSX • QUEUED\)/),
    ).toBeInTheDocument();
  });

  it("shows permission denied when role lacks reports.read", async () => {
    mockCapabilities = [];
    render(<ReportsPage />);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent(
      /Permission Denied: Your role does not include Reports access\./,
    );
  });
});
