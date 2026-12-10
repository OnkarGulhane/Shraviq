"use client";

import { useCallback, useEffect, useState } from "react";
import { AppShell } from "@/components/AppShell";
import {
  ApiClientError,
  type CatalogAndHealthResponse,
  type DeliveryDetailView,
  type IntegrationConnectorType,
  type IntegrationView,
  type WebhookDeliveryStatus,
  type WebhookDeliveryView,
  createIntegration,
  disconnectIntegration,
  fetchIntegrationCatalogAndHealth,
  getWebhookDeliveryDetail,
  listIntegrations,
  listWebhookDeliveries,
  pauseIntegration,
  processPendingWebhookDeliveries,
  replayWebhookDelivery,
  resumeIntegration,
  rotateIntegrationSecret,
  testIntegration,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";
import { formatInOrgTimezone } from "@/lib/format";

type IntegrationsTab = "connections" | "deliveries" | "developers";

const ALL_R02_EVENTS = [
  "call.created",
  "call.updated",
  "lead.status_changed",
  "followup.created",
  "opportunity.status_changed",
  "transcript.completed",
];

export default function IntegrationsPage() {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const activeOrg = user?.memberships.find((m) => m.organizationId === orgId);
  const orgTimezone = activeOrg?.timezone ?? "Asia/Kolkata";

  const canManageIntegrations = hasCapability("integrations.manage");

  const [tab, setTab] = useState<IntegrationsTab>("connections");
  const [catalogData, setCatalogData] =
    useState<CatalogAndHealthResponse | null>(null);
  const [integrations, setIntegrations] = useState<IntegrationView[]>([]);
  const [deliveries, setDeliveries] = useState<WebhookDeliveryView[]>([]);
  const [deliveryStatusFilter, setDeliveryStatusFilter] = useState<
    WebhookDeliveryStatus | ""
  >("");
  const [selectedDelivery, setSelectedDelivery] =
    useState<DeliveryDetailView | null>(null);

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [revealedSecretBanner, setRevealedSecretBanner] = useState<{
    integrationName: string;
    signingSecret: string;
  } | null>(null);

  // Create form state (UC-08, INT-002, TBD-016)
  const [showCreateForm, setShowCreateForm] = useState(false);
  const [connectorType, setConnectorType] =
    useState<IntegrationConnectorType>("ZOHO_CRM_FLOW");
  const [name, setName] = useState("");
  const [endpointUrl, setEndpointUrl] = useState("");
  const [subscribedEvents, setSubscribedEvents] =
    useState<string[]>(ALL_R02_EVENTS);
  const [authHeaderName, setAuthHeaderName] = useState("");
  const [authToken, setAuthToken] = useState("");
  const [zohoModule, setZohoModule] = useState("Leads");
  const [submitting, setSubmitting] = useState(false);

  const loadWorkspace = useCallback(async () => {
    if (!accessToken || !orgId || !canManageIntegrations) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const [catalogRes, integrationsRes, deliveriesRes] = await Promise.all([
        fetchIntegrationCatalogAndHealth(apiBaseUrl, accessToken, orgId),
        listIntegrations(apiBaseUrl, accessToken, orgId),
        listWebhookDeliveries(apiBaseUrl, accessToken, orgId, {
          status: deliveryStatusFilter || undefined,
          page: 0,
          size: 25,
        }),
      ]);
      setCatalogData(catalogRes);
      setIntegrations(integrationsRes);
      setDeliveries(deliveriesRes.items);
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Unable to load integrations workspace",
      );
    } finally {
      setLoading(false);
    }
  }, [
    accessToken,
    apiBaseUrl,
    canManageIntegrations,
    deliveryStatusFilter,
    orgId,
  ]);

  useEffect(() => {
    void loadWorkspace();
  }, [loadWorkspace]);

  const toggleEvent = (eventType: string) => {
    setSubscribedEvents((prev) =>
      prev.includes(eventType)
        ? prev.filter((item) => item !== eventType)
        : [...prev, eventType],
    );
  };

  const handlePrefillFromCatalog = (type: IntegrationConnectorType, displayName: string) => {
    setConnectorType(type);
    if (!name.trim()) {
      setName(displayName);
    }
    setShowCreateForm(true);
    setTab("connections");
  };

  const handleCreateIntegration = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId) return;
    setError(null);
    setFeedback(null);
    setSubmitting(true);
    try {
      const config: Record<string, string> = {};
      if (connectorType === "ZOHO_CRM_FLOW" && zohoModule.trim()) {
        config.module = zohoModule.trim();
      }
      const created = await createIntegration(apiBaseUrl, accessToken, orgId, {
        name: name.trim(),
        connectorType,
        endpointUrl: endpointUrl.trim(),
        subscribedEvents,
        authHeaderName: authHeaderName.trim() || undefined,
        authToken: authToken.trim() || undefined,
        config,
      });
      setRevealedSecretBanner({
        integrationName: created.integration.name,
        signingSecret: created.signingSecret,
      });
      setFeedback(
        `Connected "${created.integration.name}". Copy the one-time signing secret below now.`,
      );
      setName("");
      setEndpointUrl("");
      setAuthHeaderName("");
      setAuthToken("");
      setShowCreateForm(false);
      await loadWorkspace();
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Unable to create integration",
      );
    } finally {
      setSubmitting(false);
    }
  };

  const handleTest = async (item: IntegrationView) => {
    if (!accessToken || !orgId) return;
    setError(null);
    setFeedback(null);
    try {
      const res = await testIntegration(apiBaseUrl, accessToken, orgId, item.id);
      setFeedback(
        res.success
          ? `Test passed for "${item.name}" (HTTP ${res.httpStatus ?? 200} • ${res.latencyMs}ms).`
          : `Test failed for "${item.name}": ${res.safeDiagnostic}`,
      );
      await loadWorkspace();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Test probe failed",
      );
    }
  };

  const handlePauseOrResume = async (item: IntegrationView) => {
    if (!accessToken || !orgId) return;
    setError(null);
    try {
      if (item.status === "PAUSED") {
        await resumeIntegration(apiBaseUrl, accessToken, orgId, item.id);
        setFeedback(`Resumed "${item.name}".`);
      } else {
        await pauseIntegration(apiBaseUrl, accessToken, orgId, item.id);
        setFeedback(`Paused "${item.name}".`);
      }
      await loadWorkspace();
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Unable to change integration status",
      );
    }
  };

  const handleRotateSecret = async (item: IntegrationView) => {
    if (!accessToken || !orgId) return;
    setError(null);
    try {
      const rotated = await rotateIntegrationSecret(
        apiBaseUrl,
        accessToken,
        orgId,
        item.id,
      );
      setRevealedSecretBanner({
        integrationName: rotated.integration.name,
        signingSecret: rotated.signingSecret,
      });
      setFeedback(
        `Rotated signing secret for "${item.name}". Copy the new secret immediately.`,
      );
      await loadWorkspace();
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Unable to rotate signing secret",
      );
    }
  };

  const handleDisconnect = async (item: IntegrationView) => {
    if (!accessToken || !orgId) return;
    setError(null);
    try {
      await disconnectIntegration(apiBaseUrl, accessToken, orgId, item.id);
      setFeedback(`Disconnected "${item.name}". Delivery history preserved.`);
      await loadWorkspace();
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Unable to disconnect integration",
      );
    }
  };

  const handleInspectDelivery = async (deliveryId: string) => {
    if (!accessToken || !orgId) return;
    setError(null);
    try {
      const detail = await getWebhookDeliveryDetail(
        apiBaseUrl,
        accessToken,
        orgId,
        deliveryId,
      );
      setSelectedDelivery(detail);
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Unable to inspect webhook delivery",
      );
    }
  };

  const handleReplay = async (deliveryId: string) => {
    if (!accessToken || !orgId) return;
    setError(null);
    try {
      const replayed = await replayWebhookDelivery(
        apiBaseUrl,
        accessToken,
        orgId,
        deliveryId,
      );
      setFeedback(
        `Replay queued (${replayed.id.slice(0, 8)}...) preserving prior failure logs.`,
      );
      await loadWorkspace();
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Unable to replay failed delivery",
      );
    }
  };

  const handleProcessQueue = async () => {
    if (!accessToken || !orgId) return;
    setError(null);
    try {
      await processPendingWebhookDeliveries(apiBaseUrl, accessToken, orgId);
      setFeedback("Pending webhook deliveries processed.");
      await loadWorkspace();
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Unable to dispatch queued webhooks",
      );
    }
  };

  if (!canManageIntegrations) {
    return (
      <AppShell>
        <div
          role="alert"
          className="rounded-xl border border-red-200 bg-red-50 p-6 text-sm text-red-800"
        >
          Permission Denied: Your role does not include Integrations management
          access.
        </div>
      </AppShell>
    );
  }

  return (
    <AppShell>
      <div className="space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-slate-900">
              Integrations &amp; Signed Webhooks
            </h1>
            <p className="mt-1 text-sm text-slate-600">
              Connect Zoho CRM (via Zoho Flow), automation webhooks, or custom
              SSRF-hardened HTTPS endpoints with HMAC-SHA256 verification.
            </p>
          </div>
          <button
            type="button"
            onClick={() => {
              setShowCreateForm((prev) => !prev);
              setTab("connections");
            }}
            className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-semibold text-white hover:bg-slate-800"
          >
            {showCreateForm ? "Close Form" : "New Integration"}
          </button>
        </div>

        {/* 4 Connection Health Counters (INT-012) */}
        <div className="grid grid-cols-2 gap-4 md:grid-cols-4">
          <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
            <div className="text-xs font-medium text-slate-500">
              Active Connections
            </div>
            <div className="mt-1 text-2xl font-bold text-slate-900">
              {catalogData?.health.activeConnections ?? 0}
            </div>
          </div>
          <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
            <div className="text-xs font-medium text-slate-500">
              Delivered (24h)
            </div>
            <div className="mt-1 text-2xl font-bold text-emerald-700">
              {catalogData?.health.deliveredLast24h ?? 0}
            </div>
          </div>
          <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
            <div className="text-xs font-medium text-slate-500">
              Failed (24h)
            </div>
            <div className="mt-1 text-2xl font-bold text-red-700">
              {catalogData?.health.failedLast24h ?? 0}
            </div>
          </div>
          <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
            <div className="text-xs font-medium text-slate-500">In Queue</div>
            <div className="mt-1 text-2xl font-bold text-amber-700">
              {catalogData?.health.inQueueCount ?? 0}
            </div>
          </div>
        </div>

        {error && (
          <div
            role="alert"
            className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
          >
            {error}
          </div>
        )}

        {feedback && (
          <div className="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800">
            {feedback}
          </div>
        )}

        {revealedSecretBanner && (
          <div
            aria-label="One-time webhook signing secret"
            className="rounded-xl border border-amber-300 bg-amber-50 p-4 text-sm text-amber-950"
          >
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <strong>
                  Signing Secret for {revealedSecretBanner.integrationName}
                </strong>{" "}
                (shown once only — stored encrypted at rest):
              </div>
              <button
                type="button"
                onClick={() => setRevealedSecretBanner(null)}
                className="rounded border border-amber-400 px-2.5 py-0.5 text-xs font-medium hover:bg-amber-100"
              >
                Dismiss
              </button>
            </div>
            <code className="mt-2 block break-all rounded bg-white px-3 py-2 font-mono text-xs text-slate-900">
              {revealedSecretBanner.signingSecret}
            </code>
          </div>
        )}

        {/* Navigation Tabs (screen-inventory-and-flows §2.7) */}
        <div
          role="tablist"
          aria-label="Integrations sections"
          className="flex gap-2 border-b border-slate-200"
        >
          {(
            [
              ["connections", "Connections"],
              ["deliveries", "Delivery Log"],
              ["developers", "Developers / API Reference"],
            ] as const
          ).map(([key, label]) => (
            <button
              key={key}
              type="button"
              role="tab"
              aria-selected={tab === key}
              onClick={() => setTab(key)}
              className={`border-b-2 px-4 py-2 text-sm font-semibold ${
                tab === key
                  ? "border-slate-900 text-slate-900"
                  : "border-transparent text-slate-500 hover:text-slate-800"
              }`}
            >
              {label}
            </button>
          ))}
        </div>

        {tab === "connections" && (
          <div className="space-y-6">
            {showCreateForm && (
              <form
                onSubmit={(e) => void handleCreateIntegration(e)}
                className="space-y-4 rounded-xl border border-slate-200 bg-white p-6 shadow-sm"
              >
                <h2 className="text-base font-bold text-slate-900">
                  Configure Signed Webhook / CRM Connector
                </h2>
                <div className="grid gap-4 md:grid-cols-2">
                  <div>
                    <label
                      htmlFor="connector-type"
                      className="block text-xs font-medium text-slate-700"
                    >
                      Connector Type
                    </label>
                    <select
                      id="connector-type"
                      value={connectorType}
                      onChange={(e) =>
                        setConnectorType(
                          e.target.value as IntegrationConnectorType,
                        )
                      }
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                    >
                      {(catalogData?.catalog ?? []).map((entry) => (
                        <option
                          key={entry.connectorType}
                          value={entry.connectorType}
                        >
                          {entry.displayName} ({entry.priority} •{" "}
                          {entry.availability})
                        </option>
                      ))}
                    </select>
                  </div>
                  <div>
                    <label
                      htmlFor="integration-name"
                      className="block text-xs font-medium text-slate-700"
                    >
                      Connection Name
                    </label>
                    <input
                      id="integration-name"
                      type="text"
                      required
                      value={name}
                      onChange={(e) => setName(e.target.value)}
                      placeholder="e.g. Zoho CRM Lead Sync"
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                    />
                  </div>
                  <div className="md:col-span-2">
                    <label
                      htmlFor="endpoint-url"
                      className="block text-xs font-medium text-slate-700"
                    >
                      HTTPS Endpoint URL (SSRF-validated)
                    </label>
                    <input
                      id="endpoint-url"
                      type="url"
                      required
                      value={endpointUrl}
                      onChange={(e) => setEndpointUrl(e.target.value)}
                      placeholder="https://flow.zoho.com/webhook/..."
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                    />
                  </div>
                  <div>
                    <label
                      htmlFor="auth-header-name"
                      className="block text-xs font-medium text-slate-700"
                    >
                      Optional Auth Header Name
                    </label>
                    <input
                      id="auth-header-name"
                      type="text"
                      value={authHeaderName}
                      onChange={(e) => setAuthHeaderName(e.target.value)}
                      placeholder="X-Zoho-Flow-Key or Authorization"
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                    />
                  </div>
                  <div>
                    <label
                      htmlFor="auth-token"
                      className="block text-xs font-medium text-slate-700"
                    >
                      Optional Auth Token (Encrypted at Rest)
                    </label>
                    <input
                      id="auth-token"
                      type="password"
                      value={authToken}
                      onChange={(e) => setAuthToken(e.target.value)}
                      placeholder="Bearer or API secret"
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                    />
                  </div>
                  {connectorType === "ZOHO_CRM_FLOW" && (
                    <div>
                      <label
                        htmlFor="zoho-module"
                        className="block text-xs font-medium text-slate-700"
                      >
                        Target Zoho CRM Module
                      </label>
                      <input
                        id="zoho-module"
                        type="text"
                        value={zohoModule}
                        onChange={(e) => setZohoModule(e.target.value)}
                        className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                      />
                    </div>
                  )}
                </div>

                <div>
                  <span className="block text-xs font-medium text-slate-700">
                    Subscribed Canonical Events (R-02)
                  </span>
                  <div className="mt-2 flex flex-wrap gap-3">
                    {ALL_R02_EVENTS.map((ev) => (
                      <label
                        key={ev}
                        className="flex items-center gap-1.5 text-xs text-slate-800"
                      >
                        <input
                          type="checkbox"
                          checked={subscribedEvents.includes(ev)}
                          onChange={() => toggleEvent(ev)}
                        />
                        <code>{ev}</code>
                      </label>
                    ))}
                  </div>
                </div>

                <div className="flex justify-end gap-2">
                  <button
                    type="submit"
                    disabled={submitting || subscribedEvents.length === 0}
                    className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-semibold text-white hover:bg-slate-800 disabled:opacity-50"
                  >
                    {submitting ? "Saving..." : "Save Connection"}
                  </button>
                </div>
              </form>
            )}

            {/* Active / Configured Connections */}
            <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
              <div className="border-b border-slate-200 px-5 py-3">
                <h2 className="text-sm font-bold text-slate-900">
                  Configured Connections ({integrations.length})
                </h2>
              </div>
              {loading ? (
                <div className="p-6 text-sm text-slate-500">
                  Loading connections...
                </div>
              ) : integrations.length === 0 ? (
                <div className="p-6 text-sm text-slate-500">
                  No integrations configured yet. Choose a connector from the
                  catalog below or click New Integration.
                </div>
              ) : (
                <table className="min-w-full divide-y divide-slate-200 text-left text-xs">
                  <thead className="bg-slate-50 font-semibold text-slate-700">
                    <tr>
                      <th className="px-4 py-3">Name &amp; Connector</th>
                      <th className="px-4 py-3">HTTPS Endpoint</th>
                      <th className="px-4 py-3">Secret &amp; Events</th>
                      <th className="px-4 py-3">Status &amp; Probe</th>
                      <th className="px-4 py-3 text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 text-slate-700">
                    {integrations.map((item) => (
                      <tr key={item.id}>
                        <td className="px-4 py-3">
                          <div className="font-semibold text-slate-900">
                            {item.name}
                          </div>
                          <div className="text-[11px] text-slate-500">
                            {item.connectorType}
                          </div>
                        </td>
                        <td className="max-w-xs truncate px-4 py-3 font-mono text-[11px]">
                          {item.endpointUrl}
                        </td>
                        <td className="px-4 py-3">
                          <div className="font-mono text-[11px]">
                            Secret: {item.signingSecretMasked}
                          </div>
                          {item.authTokenMasked && (
                            <div className="font-mono text-[11px] text-slate-500">
                              {item.authHeaderName}: {item.authTokenMasked}
                            </div>
                          )}
                          <div className="mt-1 text-[11px] text-slate-500">
                            {item.subscribedEvents.length} events
                          </div>
                        </td>
                        <td className="px-4 py-3">
                          <span className="inline-block rounded bg-slate-100 px-2 py-0.5 font-semibold text-slate-800">
                            {item.status}
                          </span>
                          {item.lastTestStatus && (
                            <div className="mt-1 text-[11px] text-slate-500">
                              Test: {item.lastTestStatus}
                            </div>
                          )}
                        </td>
                        <td className="whitespace-nowrap px-4 py-3 text-right">
                          {item.status !== "DISCONNECTED" && (
                            <div className="inline-flex flex-wrap justify-end gap-1.5">
                              <button
                                type="button"
                                onClick={() => void handleTest(item)}
                                className="rounded border border-slate-300 px-2 py-1 font-medium text-slate-700 hover:bg-slate-100"
                              >
                                Test
                              </button>
                              <button
                                type="button"
                                onClick={() => void handleRotateSecret(item)}
                                className="rounded border border-slate-300 px-2 py-1 font-medium text-slate-700 hover:bg-slate-100"
                              >
                                Rotate Secret
                              </button>
                              <button
                                type="button"
                                onClick={() => void handlePauseOrResume(item)}
                                className="rounded border border-slate-300 px-2 py-1 font-medium text-slate-700 hover:bg-slate-100"
                              >
                                {item.status === "PAUSED" ? "Resume" : "Pause"}
                              </button>
                              <button
                                type="button"
                                onClick={() => void handleDisconnect(item)}
                                className="rounded border border-red-300 px-2 py-1 font-medium text-red-700 hover:bg-red-50"
                              >
                                Disconnect
                              </button>
                            </div>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </div>

            {/* Integration Catalog Grid (INT-001, INT-014, TBD-016) */}
            <div className="space-y-3">
              <h2 className="text-sm font-bold text-slate-900">
                Connector Catalog
              </h2>
              <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-4">
                {(catalogData?.catalog ?? []).map((entry) => (
                  <div
                    key={entry.connectorType}
                    className="flex flex-col justify-between rounded-xl border border-slate-200 bg-white p-4 shadow-sm"
                  >
                    <div>
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-xs font-bold text-slate-900">
                          {entry.displayName}
                        </span>
                        <span className="rounded bg-indigo-50 px-2 py-0.5 text-[10px] font-semibold text-indigo-800">
                          {entry.priority} • {entry.availability}
                        </span>
                      </div>
                      <p className="mt-2 text-xs text-slate-600">
                        {entry.description}
                      </p>
                      <p className="mt-2 text-[11px] text-slate-500">
                        {entry.setupInstructions}
                      </p>
                    </div>
                    <button
                      type="button"
                      onClick={() =>
                        handlePrefillFromCatalog(
                          entry.connectorType,
                          entry.displayName,
                        )
                      }
                      className="mt-4 w-full rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-semibold text-slate-800 hover:bg-slate-50"
                    >
                      Configure {entry.displayName}
                    </button>
                  </div>
                ))}
              </div>
            </div>
          </div>
        )}

        {tab === "deliveries" && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
              <label className="flex items-center gap-2 text-xs text-slate-700">
                <span>Filter Status:</span>
                <select
                  value={deliveryStatusFilter}
                  onChange={(e) =>
                    setDeliveryStatusFilter(
                      e.target.value as WebhookDeliveryStatus | "",
                    )
                  }
                  className="rounded border border-slate-300 px-2.5 py-1 text-xs"
                >
                  <option value="">All Statuses</option>
                  <option value="QUEUED">QUEUED</option>
                  <option value="DELIVERED">DELIVERED</option>
                  <option value="RETRY_SCHEDULED">RETRY_SCHEDULED</option>
                  <option value="FAILED">FAILED</option>
                  <option value="DEAD_LETTER">DEAD_LETTER</option>
                </select>
              </label>
              <button
                type="button"
                onClick={() => void handleProcessQueue()}
                className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-semibold text-slate-800 hover:bg-slate-50"
              >
                Dispatch Pending Queue
              </button>
            </div>

            <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
              {deliveries.length === 0 ? (
                <div className="p-6 text-sm text-slate-500">
                  No webhook deliveries matching current filters.
                </div>
              ) : (
                <table className="min-w-full divide-y divide-slate-200 text-left text-xs">
                  <thead className="bg-slate-50 font-semibold text-slate-700">
                    <tr>
                      <th className="px-4 py-3">Created</th>
                      <th className="px-4 py-3">Event &amp; Connection</th>
                      <th className="px-4 py-3">Status</th>
                      <th className="px-4 py-3">Attempts / HTTP</th>
                      <th className="px-4 py-3">Diagnostics</th>
                      <th className="px-4 py-3 text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 text-slate-700">
                    {deliveries.map((d) => (
                      <tr key={d.id}>
                        <td className="whitespace-nowrap px-4 py-3">
                          {formatInOrgTimezone(d.createdAt, orgTimezone)}
                        </td>
                        <td className="px-4 py-3">
                          <code className="font-semibold text-slate-900">
                            {d.eventType}
                          </code>
                          <div className="text-[11px] text-slate-500">
                            {d.integrationName}
                          </div>
                        </td>
                        <td className="px-4 py-3">
                          <span className="inline-block rounded bg-slate-100 px-2 py-0.5 font-semibold text-slate-800">
                            {d.status}
                          </span>
                        </td>
                        <td className="px-4 py-3 font-mono text-[11px]">
                          {d.attemptCount}/{d.maxAttempts} • HTTP{" "}
                          {d.lastHttpStatus ?? "—"} (
                          {d.lastLatencyMs !== null
                            ? `${d.lastLatencyMs}ms`
                            : "—"}
                          )
                        </td>
                        <td className="max-w-xs truncate px-4 py-3 text-[11px] text-slate-600">
                          {d.safeErrorMessage ?? d.responseCategory ?? "—"}
                        </td>
                        <td className="whitespace-nowrap px-4 py-3 text-right">
                          <div className="inline-flex gap-1.5">
                            <button
                              type="button"
                              onClick={() => void handleInspectDelivery(d.id)}
                              className="rounded border border-slate-300 px-2 py-1 font-medium text-slate-700 hover:bg-slate-100"
                            >
                              Inspect
                            </button>
                            {(d.status === "FAILED" ||
                              d.status === "DEAD_LETTER") && (
                              <button
                                type="button"
                                onClick={() => void handleReplay(d.id)}
                                className="rounded bg-amber-400 px-2 py-1 font-semibold text-slate-950 hover:bg-amber-300"
                              >
                                Replay
                              </button>
                            )}
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </div>

            {selectedDelivery && (
              <section
                aria-label="Delivery detail inspector"
                className="space-y-4 rounded-xl border border-slate-200 bg-white p-6 shadow-sm"
              >
                <div className="flex items-center justify-between">
                  <h3 className="text-sm font-bold text-slate-900">
                    Delivery Attempt History ({selectedDelivery.delivery.eventType})
                  </h3>
                  <button
                    type="button"
                    onClick={() => setSelectedDelivery(null)}
                    className="rounded border border-slate-300 px-3 py-1 text-xs"
                  >
                    Close
                  </button>
                </div>
                <pre className="overflow-x-auto rounded bg-slate-50 p-3 text-xs text-slate-800">
                  {selectedDelivery.payloadJson}
                </pre>
                <ul className="space-y-1 text-xs text-slate-700">
                  {selectedDelivery.attempts.map((a) => (
                    <li key={a.id} className="rounded bg-slate-50 px-3 py-2">
                      Attempt #{a.attemptNumber}
                      {a.replay ? " (Replay)" : ""} • {a.responseCategory} •
                      HTTP {a.httpStatus ?? "—"} • {a.latencyMs ?? 0}ms —{" "}
                      {a.safeDiagnostic}
                    </li>
                  ))}
                </ul>
              </section>
            )}
          </div>
        )}

        {tab === "developers" && (
          <div className="space-y-6">
            <div className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
              <div className="flex items-center justify-between">
                <h2 className="text-base font-bold text-slate-900">
                  HMAC-SHA256 Signature Verification (INT-007)
                </h2>
                <span className="rounded bg-slate-100 px-2 py-0.5 font-mono text-xs text-slate-800">
                  Schema {catalogData?.schemaVersion ?? "2026-12-01"}
                </span>
              </div>
              <pre className="mt-3 whitespace-pre-wrap rounded-lg bg-slate-900 p-4 text-xs text-slate-100">
                {catalogData?.verificationGuideMarkdown}
              </pre>
            </div>

            <div className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
              <h2 className="text-base font-bold text-slate-900">
                Canonical Business Events (R-02)
              </h2>
              <div className="mt-4 grid gap-4 md:grid-cols-2">
                {(catalogData?.supportedEvents ?? []).map((ev) => (
                  <div
                    key={ev.eventType}
                    className="rounded-lg border border-slate-200 bg-slate-50 p-4"
                  >
                    <code className="text-xs font-bold text-indigo-800">
                      {ev.eventType}
                    </code>
                    <p className="mt-1 text-xs text-slate-600">
                      {ev.description}
                    </p>
                    <pre className="mt-2 overflow-x-auto rounded bg-white p-2 text-[11px] text-slate-800">
                      {ev.samplePayloadJson}
                    </pre>
                  </div>
                ))}
              </div>
            </div>
          </div>
        )}
      </div>
    </AppShell>
  );
}
