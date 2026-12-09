import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import OpportunitiesPage from "../page";
import * as apiClient from "@/lib/api-client";

const replaceMock = vi.fn();
const pushMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: replaceMock, push: pushMock }),
  usePathname: () => "/opportunities",
}));

let mockCapabilities = ["opportunities.manage", "contacts.manage"];
const hasCapabilityFn = (cap: string) => mockCapabilities.includes(cap);

const stableAuthState = {
  status: "authenticated" as const,
  accessToken: "jwt-1",
  user: {
    userId: "emp-1",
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
  hasCapability: hasCapabilityFn,
};

vi.mock("@/lib/auth-context", () => ({
  useAuth: () => stableAuthState,
}));

describe("OpportunitiesPage", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    mockCapabilities = ["opportunities.manage", "contacts.manage"];
    vi.spyOn(apiClient, "listContacts").mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      totalElements: 0,
      totalPages: 0,
      phoneMaskingApplied: false,
    });
  });

  it("renders summary metrics, allows closing a deal, and reopens closed deals", async () => {
    vi.spyOn(apiClient, "listOpportunities").mockResolvedValue({
      items: [
        {
          id: "opp-1",
          contactId: "c-1",
          contactName: "Aarav Mehta",
          contactPhone: "******3210",
          phoneMasked: true,
          ownerUserId: "emp-1",
          ownerName: "Emp User",
          title: "Enterprise Tier",
          status: "CLOSED_WON",
          amount: 50000,
          currency: "INR",
          expectedCloseDate: null,
          actualCloseAt: "2026-12-09T10:00:00Z",
          closeReason: "PO received",
          closeCount: 1,
          totalCalls: 4,
          totalDurationSeconds: 320,
          lastCallAt: "2026-12-09T09:30:00Z",
          lastActivityAt: "2026-12-09T10:00:00Z",
          createdAt: "2026-12-08T09:00:00Z",
        },
      ],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
      dateBasis: "lastActivityAt",
      phoneMaskingApplied: true,
      summary: {
        totalClients: 1,
        totalDeals: 1,
        openDeals: 0,
        closedWonDeals: 1,
        closedLostDeals: 0,
        closedDeals: 1,
        reopenedDeals: 0,
        conversionRatePercent: 100,
        totalPipelineValue: 50000,
        closedWonValue: 50000,
        currency: "INR",
      },
    });

    const reopenSpy = vi.spyOn(apiClient, "reopenOpportunity").mockResolvedValue({
      id: "opp-1",
      contactId: "c-1",
      contactName: "Aarav Mehta",
      contactPhone: "******3210",
      phoneMasked: true,
      ownerUserId: "emp-1",
      ownerName: "Emp User",
      title: "Enterprise Tier",
      status: "REOPENED",
      amount: 50000,
      currency: "INR",
      expectedCloseDate: null,
      actualCloseAt: "2026-12-09T10:00:00Z",
      closeReason: "PO received",
      notes: null,
      closeCount: 1,
      lastActivityAt: "2026-12-09T11:00:00Z",
      createdAt: "2026-12-08T09:00:00Z",
      history: [],
    });

    render(<OpportunitiesPage />);

    expect(await screen.findByText("Enterprise Tier")).toBeInTheDocument();
    expect(screen.getByText(/100% conv\./)).toBeInTheDocument();
    expect(screen.getByText(/4 calls \(05:20\)/)).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Reopen Deal" }));
    fireEvent.change(screen.getByPlaceholderText("Reason for reopening..."), {
      target: { value: "Upsell additional seats" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Confirm Reopen" }));

    await waitFor(() => {
      expect(reopenSpy).toHaveBeenCalledWith(
        "http://localhost:8080",
        "jwt-1",
        "org-1",
        "opp-1",
        { reason: "Upsell additional seats" },
      );
    });
  });

  it("shows permission denied when lacking opportunities.manage", async () => {
    mockCapabilities = [];
    render(<OpportunitiesPage />);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent(
      /Permission Denied: Your role does not include Opportunities access\./,
    );
  });
});
