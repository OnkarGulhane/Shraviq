import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { AppShell } from "../AppShell";

const replaceMock = vi.fn();
const pushMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: replaceMock, push: pushMock }),
  usePathname: () => "/dashboard",
}));

const mockAuthState = {
  status: "authenticated" as const,
  accessToken: "jwt-1",
  user: {
    userId: "u-1",
    email: "emp@example.com",
    fullName: "Emp User",
    emailVerified: true,
    activeOrganizationId: "org-1",
    activeRole: "EMPLOYEE" as const,
    capabilities: [
      "calls.read.own",
      "contacts.manage",
      "followups.manage",
      "opportunities.manage",
      "reports.read",
      "recordings.read",
      "transcripts.read",
    ],
    memberships: [
      {
        membershipId: "m-1",
        organizationId: "org-1",
        organizationName: "Acme Corp",
        organizationCode: "ORG-ABC123",
        timezone: "Asia/Kolkata",
        role: "EMPLOYEE" as const,
        capabilities: [
          "calls.read.own",
          "contacts.manage",
          "followups.manage",
          "opportunities.manage",
          "reports.read",
        ],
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
  hasCapability: (cap: string) => mockAuthState.user.capabilities.includes(cap),
};

vi.mock("@/lib/auth-context", () => ({
  useAuth: () => mockAuthState,
}));

describe("AppShell", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("shows Call Logs and Devices for Employee while hiding Audit Logs and Employees", () => {
    render(
      <AppShell>
        <div>Dashboard Body</div>
      </AppShell>,
    );

    expect(screen.getByText("Dashboard Body")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Dashboard/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Call Logs/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Contacts/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Follow-ups/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Deals/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Reports/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Recordings/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Devices/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Teams/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Settings/i })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /Audit Logs/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /Employees/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /Integrations/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /Billing/i })).not.toBeInTheDocument();
  });
});
