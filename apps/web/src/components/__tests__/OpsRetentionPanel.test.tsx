import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { OpsRetentionPanel } from "../OpsRetentionPanel";

const sampleDiagnostics = {
  serviceStatus: "UP",
  databaseHealthy: true,
  databaseLatencyMs: 3,
  storageProvider: "local",
  rateLimitProvider: "memory",
  poolStats: {
    provider: "HikariCP",
    activeConnections: 1,
    idleConnections: 4,
    totalConnections: 5,
    maxPoolSize: 20,
  },
  slaTargets: {
    availabilityTargetPercent: "99.5",
    rpoHours: 24,
    rtoHours: 4,
    targetApiP95Ms: 500,
    targetReportP95Ms: 2000,
  },
  queueStats: {
    queuedExports: 2,
    queuedTranscriptions: 1,
    pendingWebhookDeliveries: 3,
    deadLetterWebhookDeliveries: 0,
    legalHoldRecordings: 4,
  },
  retentionPolicy: {
    callRetentionDays: 1095,
    recordingRetentionDays: 180,
    exportRetentionDays: 7,
    webhookRetentionDays: 90,
    auditRetentionDays: 365,
    invoiceRetentionDays: 2920,
    invoicesStatutoryLocked: true,
  },
  recentPurgeRuns: [],
  capturedAtUtc: "2026-12-10T14:00:00Z",
};

describe("OpsRetentionPanel", () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("displays diagnostics, enforces permission gate, and previews dry-run sweep", async () => {
    const fetchMock = vi
      .spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response(JSON.stringify(sampleDiagnostics), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            runId: "run-1",
            organizationId: "org-1",
            triggerMode: "DRY_RUN",
            dryRun: true,
            purgedRecordings: 2,
            purgedTranscripts: 2,
            purgedInsights: 1,
            purgedExports: 3,
            purgedWebhookDeliveries: 5,
            purgedWebhookEvents: 5,
            skippedLegalHoldRecordings: 4,
            invoicesPreservedUnderStatutoryHold: true,
            durationMs: 12,
            executedAt: "2026-12-10T14:05:00Z",
          }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify(sampleDiagnostics), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      );

    render(
      <OpsRetentionPanel
        apiBaseUrl="http://localhost:8080"
        accessToken="jwt"
        organizationId="org-1"
        canManageSettings={true}
      />,
    );

    expect(await screen.findByText(/99\.5% Uptime/i)).toBeInTheDocument();
    expect(screen.getByText(/4 recordings under LEGAL_HOLD/i)).toBeInTheDocument();
    expect(screen.getByText(/GST Invoices Locked: 2920 days/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Preview Sweep \(Dry-Run\)/i }));

    await waitFor(() => {
      expect(
        screen.getByText(/Dry-run completed: 2 recordings and 3 exports eligible/i),
      ).toBeInTheDocument();
    });
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });

  it("blocks non-admin callers with explicit permission notice", () => {
    render(
      <OpsRetentionPanel
        apiBaseUrl="http://localhost:8080"
        accessToken="jwt"
        organizationId="org-1"
        canManageSettings={false}
      />,
    );

    expect(
      screen.getByText(/Only organization Owners and Admins/i),
    ).toBeInTheDocument();
  });
});
