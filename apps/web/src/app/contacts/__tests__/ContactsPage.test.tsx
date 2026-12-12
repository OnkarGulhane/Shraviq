import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import ContactsPage from "../page";
import * as apiClient from "@/lib/api-client";

const replaceMock = vi.fn();
const pushMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: replaceMock, push: pushMock }),
  usePathname: () => "/contacts",
}));

let mockCapabilities = ["contacts.manage", "settings.manage", "calls.read.organization"];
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

describe("ContactsPage", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    mockCapabilities = ["contacts.manage", "settings.manage", "calls.read.organization"];
    vi.spyOn(apiClient, "listMembers").mockResolvedValue([]);
    vi.spyOn(apiClient, "listLeadStatuses").mockResolvedValue([
      {
        id: "ls-1",
        code: "NEW",
        label: "New",
        colorToken: "sky",
        sortOrder: 1,
        isDefault: true,
        active: true,
      },
    ]);
  });

  it("renders empty state when no contacts exist", async () => {
    vi.spyOn(apiClient, "listContacts").mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
      phoneMaskingApplied: false,
    });

    render(<ContactsPage />);

    expect(await screen.findByText("No contacts created yet.")).toBeInTheDocument();
  });

  it("opens contact profile showing potential duplicates and executes audited merge", async () => {
    vi.spyOn(apiClient, "listContacts").mockResolvedValue({
      items: [
        {
          id: "c-1",
          ownerUserId: "owner-1",
          ownerName: "Owner User",
          fullName: "Aarav Mehta",
          primaryPhone: "+919876543210",
          primaryPhoneNormalized: "+919876543210",
          phoneMasked: false,
          email: "aarav@client.test",
          company: "Mehta Corp",
          source: null,
          leadStatus: "NEW",
          tags: ["vip"],
          customFields: {},
          createdAt: "2026-12-09T09:00:00Z",
          updatedAt: "2026-12-09T09:00:00Z",
        },
      ],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
      phoneMaskingApplied: false,
    });

    const baseDetail = {
      id: "c-1",
      organizationId: "org-1",
      ownerUserId: "owner-1",
      ownerName: "Owner User",
      fullName: "Aarav Mehta",
      primaryPhone: "+919876543210",
      primaryPhoneNormalized: "+919876543210",
      phoneMasked: false,
      email: "aarav@client.test",
      company: "Mehta Corp",
      source: null,
      leadStatus: "NEW",
      tags: ["vip"],
      customFields: {},
      phones: [
        {
          id: "ph-1",
          label: "MOBILE",
          phoneNumber: "+919876543210",
          phoneNormalized: "+919876543210",
          isPrimary: true,
        },
      ],
      duplicateCandidates: [
        {
          id: "c-dup",
          fullName: "Aarav M Duplicate",
          primaryPhone: "+919876543210",
          email: null,
          leadStatus: "NEW",
          matchReason: "PHONE_MATCH",
        },
      ],
      notes: [],
      deals: [],
      timeline: [],
      createdAt: "2026-12-09T09:00:00Z",
      updatedAt: "2026-12-09T09:00:00Z",
    };

    vi.spyOn(apiClient, "getContactDetail").mockResolvedValue(baseDetail);
    const mergeSpy = vi.spyOn(apiClient, "mergeContacts").mockResolvedValue({
      ...baseDetail,
      duplicateCandidates: [],
    });

    render(<ContactsPage />);

    fireEvent.click(await screen.findByText("Aarav Mehta"));

    expect(
      await screen.findByText("Potential Duplicate Contacts Detected (1)"),
    ).toBeInTheDocument();
    fireEvent.click(
      screen.getByRole("button", { name: "Merge Into This Contact" }),
    );
    fireEvent.click(await screen.findByRole("button", { name: "Confirm Merge" }));

    await waitFor(() => {
      expect(mergeSpy).toHaveBeenCalledWith(
        "http://localhost:8080",
        "jwt-1",
        "org-1",
        "c-1",
        expect.objectContaining({ sourceContactId: "c-dup" }),
      );
    });
  });

  it("shows permission denied when user lacks contacts.manage", async () => {
    mockCapabilities = [];
    const listSpy = vi.spyOn(apiClient, "listContacts");

    render(<ContactsPage />);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent(
      /Permission Denied: Your role does not include CRM contact access\./,
    );
    expect(listSpy).not.toHaveBeenCalled();
  });
});
