import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import FollowUpsPage from "../page";
import * as apiClient from "@/lib/api-client";

const replaceMock = vi.fn();
const pushMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: replaceMock, push: pushMock }),
  usePathname: () => "/follow-ups",
}));

let mockCapabilities = ["followups.manage", "contacts.manage"];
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

describe("FollowUpsPage", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    mockCapabilities = ["followups.manage", "contacts.manage"];
    vi.spyOn(apiClient, "listContacts").mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      totalElements: 0,
      totalPages: 0,
      phoneMaskingApplied: false,
    });
  });

  it("renders overdue follow-up and marks it completed", async () => {
    vi.spyOn(apiClient, "listFollowUps").mockResolvedValue({
      items: [
        {
          id: "fu-1",
          contactId: "c-1",
          contactName: "Aarav Mehta",
          callEventId: null,
          ownerUserId: "emp-1",
          ownerName: "Emp User",
          title: "Send final pricing",
          notes: null,
          dueAt: "2026-12-08T09:00:00Z",
          status: "PENDING",
          overdue: true,
          completedAt: null,
          createdAt: "2026-12-07T09:00:00Z",
        },
      ],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
    });
    const updateSpy = vi.spyOn(apiClient, "updateFollowUp").mockResolvedValue({
      id: "fu-1",
      contactId: "c-1",
      contactName: "Aarav Mehta",
      callEventId: null,
      ownerUserId: "emp-1",
      ownerName: "Emp User",
      title: "Send final pricing",
      notes: null,
      dueAt: "2026-12-08T09:00:00Z",
      status: "COMPLETED",
      overdue: false,
      completedAt: "2026-12-09T10:00:00Z",
      createdAt: "2026-12-07T09:00:00Z",
    });

    render(<FollowUpsPage />);

    expect(await screen.findByText("Send final pricing")).toBeInTheDocument();
    expect(screen.getByText("Overdue")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Mark Done" }));

    await waitFor(() => {
      expect(updateSpy).toHaveBeenCalledWith(
        "http://localhost:8080",
        "jwt-1",
        "org-1",
        "fu-1",
        { status: "COMPLETED" },
      );
    });
  });

  it("shows permission denied when lacking followups.manage", async () => {
    mockCapabilities = [];
    render(<FollowUpsPage />);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent(
      /Permission Denied: Your role does not include Follow-ups access\./,
    );
  });
});
