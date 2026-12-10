import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import IntegrationsPage from "../page";
import * as apiClient from "@/lib/api-client";

const replaceMock = vi.fn();
const pushMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: replaceMock, push: pushMock }),
  usePathname: () => "/integrations",
}));

let mockCapabilities = ["integrations.manage"];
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

const sampleIntegration: apiClient.IntegrationView = {
  id: "int-1",
  name: "Zoho Flow Primary",
  connectorType: "ZOHO_CRM_FLOW",
  status: "ACTIVE",
  endpointUrl: "https://hooks.zoho.example.com/flow/trigger",
  subscribedEvents: ["call.created", "followup.created"],
  signingSecretMasked: "••••abcd",
  authHeaderName: "X-Zoho-Flow-Key",
  authTokenMasked: "••••1234",
  config: { module: "Leads" },
  lastTestedAt: "2026-12-10T10:00:00Z",
  lastTestStatus: "SUCCESS",
  lastTestMessage: "Delivered HTTP 200",
  lastDeliveryAt: null,
  lastDeliveryStatus: null,
  createdAt: "2026-12-10T09:50:00Z",
  updatedAt: "2026-12-10T10:00:00Z",
};

const sampleDelivery: apiClient.WebhookDeliveryView = {
  id: "del-1",
  integrationId: "int-1",
  integrationName: "Zoho Flow Primary",
  connectorType: "ZOHO_CRM_FLOW",
  webhookEventId: "evt-1",
  eventType: "followup.created",
  status: "FAILED",
  attemptCount: 1,
  maxAttempts: 5,
  nextAttemptAt: "2026-12-10T10:05:00Z",
  lastAttemptAt: "2026-12-10T10:01:00Z",
  lastHttpStatus: 422,
  lastLatencyMs: 25,
  responseCategory: "HTTP_4XX",
  safeErrorMessage: "Receiver rejected webhook payload (HTTP 422)",
  replayedFromDeliveryId: null,
  replayCount: 0,
  deliveredAt: null,
  createdAt: "2026-12-10T10:01:00Z",
  updatedAt: "2026-12-10T10:01:00Z",
};

describe("IntegrationsPage", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    mockCapabilities = ["integrations.manage"];

    vi.spyOn(apiClient, "fetchIntegrationCatalogAndHealth").mockResolvedValue({
      health: {
        activeConnections: 1,
        pausedConnections: 0,
        deliveredLast24h: 12,
        failedLast24h: 1,
        inQueueCount: 0,
      },
      catalog: [
        {
          connectorType: "ZOHO_CRM_FLOW",
          displayName: "Zoho CRM (via Zoho Flow)",
          category: "CRM",
          availability: "ACTIVE",
          priority: "P1",
          description: "Primary prebuilt CRM connector",
          setupInstructions: "Paste Zoho Flow HTTPS URL",
          supportsAuthHeader: true,
        },
        {
          connectorType: "CUSTOM_WEBHOOK",
          displayName: "Custom Signed HTTPS Webhook",
          category: "CUSTOM",
          availability: "ACTIVE",
          priority: "P0",
          description: "Send signed HTTPS events",
          setupInstructions: "Paste HTTPS URL",
          supportsAuthHeader: false,
        },
      ],
      supportedEvents: [
        {
          eventType: "followup.created",
          description: "Emitted when a CRM Follow-up task is created.",
          samplePayloadJson: '{"eventType":"followup.created"}',
        },
      ],
      schemaVersion: "2026-12-01",
      verificationGuideMarkdown: "Verify X-CallOS-Signature header via HMAC-SHA256.",
    });

    vi.spyOn(apiClient, "listIntegrations").mockResolvedValue([sampleIntegration]);
    vi.spyOn(apiClient, "listWebhookDeliveries").mockResolvedValue({
      items: [sampleDelivery],
      page: 0,
      size: 25,
      totalElements: 1,
      totalPages: 1,
    });
  });

  it("renders health counters, creates connection revealing secret once, and replays failed deliveries", async () => {
    const createSpy = vi.spyOn(apiClient, "createIntegration").mockResolvedValue({
      integration: { ...sampleIntegration, id: "int-new", name: "Hub Hook" },
      signingSecret: "whsec_one_time_plaintext_value",
    });
    const replaySpy = vi.spyOn(apiClient, "replayWebhookDelivery").mockResolvedValue({
      ...sampleDelivery,
      id: "del-replay-1",
      status: "QUEUED",
      replayedFromDeliveryId: "del-1",
    });

    render(<IntegrationsPage />);

    expect(await screen.findByText("Zoho Flow Primary")).toBeInTheDocument();
    expect(screen.getByText(/••••abcd/)).toBeInTheDocument();
    expect(screen.getByText("12")).toBeInTheDocument();

    // Open New Integration form and create one
    fireEvent.click(screen.getByRole("button", { name: /New Integration/i }));
    fireEvent.change(screen.getByLabelText(/Connection Name/i), {
      target: { value: "Hub Hook" },
    });
    fireEvent.change(screen.getByLabelText(/HTTPS Endpoint URL/i), {
      target: { value: "https://hooks.example.com/crm" },
    });
    fireEvent.click(screen.getByRole("button", { name: /Save Connection/i }));

    await waitFor(() => {
      expect(createSpy).toHaveBeenCalledWith(
        "http://localhost:8080",
        "jwt-1",
        "org-1",
        expect.objectContaining({
          name: "Hub Hook",
          endpointUrl: "https://hooks.example.com/crm",
        }),
      );
    });
    expect(
      await screen.findByText("whsec_one_time_plaintext_value"),
    ).toBeInTheDocument();

    // Switch to Delivery Log and replay FAILED delivery
    fireEvent.click(screen.getByRole("tab", { name: /Delivery Log/i }));
    expect(await screen.findByText("followup.created")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /^Replay$/i }));

    await waitFor(() => {
      expect(replaySpy).toHaveBeenCalledWith(
        "http://localhost:8080",
        "jwt-1",
        "org-1",
        "del-1",
      );
    });

    // Switch to Developers tab
    fireEvent.click(
      screen.getByRole("tab", { name: /Developers \/ API Reference/i }),
    );
    expect(
      await screen.findByText(/HMAC-SHA256 Signature Verification/i),
    ).toBeInTheDocument();
  });

  it("denies access when role lacks integrations.manage capability", async () => {
    mockCapabilities = [];
    render(<IntegrationsPage />);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent(
      /Permission Denied: Your role does not include Integrations management access\./,
    );
  });
});
