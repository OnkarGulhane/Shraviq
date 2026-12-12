import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import DevicesPage from "../page";
import * as apiClient from "@/lib/api-client";

const replaceMock = vi.fn();
const pushMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: replaceMock, push: pushMock }),
  usePathname: () => "/org/devices",
}));

let mockCapabilities = ["devices.manage", "members.manage", "calls.read.org"];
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

describe("DevicesPage", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    mockCapabilities = ["devices.manage", "members.manage", "calls.read.org"];
    vi.spyOn(apiClient, "listMembers").mockResolvedValue([]);
  });

  it("renders enrolled devices with honest recording capability status and revokes upon confirmation", async () => {
    const listDevicesSpy = vi.spyOn(apiClient, "listDevices").mockResolvedValue([
      {
        id: "dev-1",
        organizationId: "org-1",
        userId: "emp-1",
        employeeName: "Riya Rep",
        employeeEmail: "riya@example.com",
        appDeviceId: "android-uuid-1",
        model: "Pixel 8",
        osVersion: "15",
        appVersion: "1.0.0",
        recordingCapable: false,
        capabilityNotes: "Android 10+ OS restricts third-party call recording",
        status: "ACTIVE",
        lastSeenAt: "2026-12-09T09:00:00Z",
        lastSyncAt: "2026-12-09T09:00:00Z",
        lastSyncErrorCategory: null,
        lastSyncErrorMessage: null,
        revokedAt: null,
        createdAt: "2026-12-08T09:00:00Z",
      },
    ]);
    const revokeSpy = vi.spyOn(apiClient, "revokeDevice").mockResolvedValue({
      id: "dev-1",
      organizationId: "org-1",
      userId: "emp-1",
      employeeName: "Riya Rep",
      employeeEmail: "riya@example.com",
      appDeviceId: "android-uuid-1",
      model: "Pixel 8",
      osVersion: "15",
      appVersion: "1.0.0",
      recordingCapable: false,
      capabilityNotes: "Android 10+ OS restricts third-party call recording",
      status: "REVOKED",
      lastSeenAt: "2026-12-09T09:00:00Z",
      lastSyncAt: "2026-12-09T09:00:00Z",
      lastSyncErrorCategory: null,
      lastSyncErrorMessage: null,
      revokedAt: "2026-12-09T09:30:00Z",
      createdAt: "2026-12-08T09:00:00Z",
    });
    render(<DevicesPage />);

    expect(await screen.findByText("Pixel 8")).toBeInTheDocument();
    expect(
      screen.getByText("Metadata Only (Recording Unavailable)"),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Revoke" }));
    fireEvent.click(await screen.findByRole("button", { name: "Revoke Device" }));

    await waitFor(() => {
      expect(revokeSpy).toHaveBeenCalledWith(
        "http://localhost:8080",
        "jwt-1",
        "org-1",
        "dev-1",
      );
      expect(listDevicesSpy).toHaveBeenCalledTimes(2);
    });
  });

  it("generates and displays a single-use pairing code", async () => {
    vi.spyOn(apiClient, "listDevices").mockResolvedValue([]);
    vi.spyOn(apiClient, "createPairingToken").mockResolvedValue({
      id: "pt-1",
      pairingToken: "PAIR-776655",
      organizationCode: "ORG-ABC123",
      organizationName: "Acme Corp",
      targetUserId: "owner-1",
      expiresAt: "2026-12-09T10:30:00Z",
    });

    render(<DevicesPage />);

    fireEvent.click(screen.getByRole("button", { name: "Generate Pairing Code" }));

    expect(await screen.findByText("PAIR-776655")).toBeInTheDocument();
    expect(
      screen.getByText(/Single-Use Pairing Code \(Org: ORG-ABC123\)/),
    ).toBeInTheDocument();
  });

  it("shows permission denied when role lacks device capabilities", async () => {
    mockCapabilities = [];
    const listSpy = vi.spyOn(apiClient, "listDevices");

    render(<DevicesPage />);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent(
      /Permission Denied: Your role does not include device access\./,
    );
    expect(listSpy).not.toHaveBeenCalled();
  });
});
