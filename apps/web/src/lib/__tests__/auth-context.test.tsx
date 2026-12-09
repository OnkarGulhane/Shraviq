import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { AuthProvider, useAuth } from "../auth-context";

function AuthTestProbe() {
  const { status, user, login, logout, hasCapability } = useAuth();
  return (
    <div>
      <span data-testid="auth-status">{status}</span>
      <span data-testid="user-email">{user?.email ?? "none"}</span>
      <span data-testid="can-audit">{String(hasCapability("audit.read"))}</span>
      <button
        type="button"
        onClick={() => void login("owner@example.com", "SecretPass1")}
      >
        Trigger Login
      </button>
      <button type="button" onClick={() => void logout()}>
        Trigger Logout
      </button>
    </div>
  );
}

describe("AuthProvider", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it("bootstraps unauthenticated on 401 refresh, logs in cleanly in memory, and logs out", async () => {
    const fetchMock = vi
      .spyOn(globalThis, "fetch")
      // 1. Initial silent refresh fails -> unauthenticated
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            code: "INVALID_SESSION",
            message: "Refresh session is missing",
            status: 401,
            correlationId: "c1",
            timestampUtc: "2026-12-09T08:00:00Z",
          }),
          { status: 401, headers: { "Content-Type": "application/json" } },
        ),
      )
      // 2. Login succeeds
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            accessToken: "mem-jwt-1",
            user: {
              userId: "u-1",
              email: "owner@example.com",
              fullName: "Owner",
              emailVerified: true,
              activeOrganizationId: "org-1",
              activeRole: "OWNER",
              capabilities: ["audit.read"],
              memberships: [
                {
                  membershipId: "m-1",
                  organizationId: "org-1",
                  organizationName: "Acme",
                  organizationCode: "ORG-111AAA",
                  timezone: "Asia/Kolkata",
                  role: "OWNER",
                  capabilities: ["audit.read"],
                  teamId: null,
                },
              ],
            },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      // 3. Logout succeeds
      .mockResolvedValueOnce(new Response(null, { status: 204 }));

    render(
      <AuthProvider>
        <AuthTestProbe />
      </AuthProvider>,
    );

    await waitFor(() => {
      expect(screen.getByTestId("auth-status")).toHaveTextContent("unauthenticated");
    });

    fireEvent.click(screen.getByRole("button", { name: "Trigger Login" }));

    await waitFor(() => {
      expect(screen.getByTestId("auth-status")).toHaveTextContent("authenticated");
    });
    expect(screen.getByTestId("user-email")).toHaveTextContent("owner@example.com");
    expect(screen.getByTestId("can-audit")).toHaveTextContent("true");

    fireEvent.click(screen.getByRole("button", { name: "Trigger Logout" }));

    await waitFor(() => {
      expect(screen.getByTestId("auth-status")).toHaveTextContent("unauthenticated");
    });
    expect(screen.getByTestId("user-email")).toHaveTextContent("none");
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });
});
