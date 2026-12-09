import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import CallLogsPage from "../page";
import * as apiClient from "@/lib/api-client";

const replaceMock = vi.fn();
const pushMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: replaceMock, push: pushMock }),
  usePathname: () => "/calls",
}));

let mockCapabilities = ["calls.read.own", "calls.export"];

const createAuthState = () => ({
  status: "authenticated" as const,
  accessToken: "jwt-1",
  user: {
    userId: "u-1",
    email: "emp@example.com",
    fullName: "Emp User",
    emailVerified: true,
    activeOrganizationId: "org-1",
    activeRole: "EMPLOYEE" as const,
    capabilities: mockCapabilities,
    memberships: [
      {
        membershipId: "m-1",
        organizationId: "org-1",
        organizationName: "Acme Corp",
        organizationCode: "ORG-ABC123",
        timezone: "Asia/Kolkata",
        role: "EMPLOYEE" as const,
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
  hasCapability: (cap: string) => mockCapabilities.includes(cap),
});

vi.mock("@/lib/auth-context", () => ({
  useAuth: () => createAuthState(),
}));

describe("CallLogsPage", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    mockCapabilities = ["calls.read.own", "calls.export"];
    vi.spyOn(apiClient, "listDevices").mockResolvedValue([]);
    vi.spyOn(apiClient, "listMembers").mockResolvedValue([]);
  });

  it("renders unpaired device empty state when no device has synchronized yet", async () => {
    vi.spyOn(apiClient, "fetchCallEvents").mockResolvedValue({
      items: [],
      page: 0,
      size: 25,
      totalElements: 0,
      totalPages: 0,
      hasEnrolledDevice: false,
      phoneMaskingApplied: false,
    });

    render(<CallLogsPage />);

    expect(
      await screen.findByText("No Android device has synchronized yet."),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Pair Android Device" })).toHaveAttribute(
      "href",
      "/org/devices",
    );
  });

  it("renders filtered empty state when devices exist but no calls match filters", async () => {
    vi.spyOn(apiClient, "fetchCallEvents").mockResolvedValue({
      items: [],
      page: 0,
      size: 25,
      totalElements: 0,
      totalPages: 0,
      hasEnrolledDevice: true,
      phoneMaskingApplied: false,
    });

    render(<CallLogsPage />);

    expect(
      await screen.findByText("No calls match your selected date range or filters."),
    ).toBeInTheDocument();
  });

  it("renders masked numbers, supports toggling columns off, and restores layout on Reset Layout", async () => {
    vi.spyOn(apiClient, "fetchCallEvents").mockResolvedValue({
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
          employeeUserId: "u-1",
          employeeName: "Emp User",
          durationSeconds: 75,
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
    });

    render(<CallLogsPage />);

    expect(await screen.findByText("******3210")).toBeInTheDocument();
    expect(
      screen.getByText(/Phone masking enabled for your role/),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Columns/i }));
    const phoneCheckbox = screen.getByLabelText("Phone Number");
    fireEvent.click(phoneCheckbox);

    await waitFor(() => {
      expect(screen.queryByText("******3210")).not.toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole("button", { name: /Reset Layout/i }));

    expect(await screen.findByText("******3210")).toBeInTheDocument();
  });

  it("renders permission denied message when user lacks call read capabilities", async () => {
    mockCapabilities = [];
    const fetchSpy = vi.spyOn(apiClient, "fetchCallEvents");

    render(<CallLogsPage />);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent(
      /Permission Denied: Your role does not include access to Call Logs\./,
    );
    expect(fetchSpy).not.toHaveBeenCalled();
  });
});
