"use client";

import { useCallback, useEffect, useState } from "react";
import { AppShell } from "@/components/AppShell";
import { ErrorAlert, type ErrorAlertState, toErrorAlert } from "@/components/ErrorAlert";
import {
  type AuditLogPage,
  fetchAuditLogs,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";
import { formatInOrgTimezone } from "@/lib/format";

export default function AuditLogsPage() {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const activeMembership = user?.memberships.find((m) => m.organizationId === orgId);
  const orgTimezone = activeMembership?.timezone ?? "Asia/Kolkata";
  const canReadAudit = hasCapability("audit.read");

  const [data, setData] = useState<AuditLogPage | null>(null);
  const [page, setPage] = useState(0);
  const [actionFilter, setActionFilter] = useState("");
  const [resourceTypeFilter, setResourceTypeFilter] = useState("");
  const [expandedRowIds, setExpandedRowIds] = useState<Record<string, boolean>>({});
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<ErrorAlertState | null>(null);

  const loadLogs = useCallback(async () => {
    if (!accessToken || !orgId || !canReadAudit) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const result = await fetchAuditLogs(apiBaseUrl, accessToken, orgId, {
        page,
        size: 20,
        action: actionFilter.trim() || undefined,
        resourceType: resourceTypeFilter.trim() || undefined,
      });
      setData(result);
    } catch (err) {
      setError(toErrorAlert(err, "Unable to load audit logs"));
    } finally {
      setLoading(false);
    }
  }, [accessToken, actionFilter, apiBaseUrl, canReadAudit, orgId, page, resourceTypeFilter]);

  useEffect(() => {
    void loadLogs();
  }, [loadLogs]);

  if (!loading && !canReadAudit) {
    return (
      <AppShell>
        <div
          role="alert"
          className="rounded-xl border border-amber-300 bg-amber-50 p-6 text-sm text-amber-950"
        >
          <strong>Permission Denied:</strong> Your role does not include audit log access.
        </div>
      </AppShell>
    );
  }

  return (
    <AppShell>
      <div className="space-y-6">
        <div className="flex flex-wrap items-end justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-slate-900">Audit Logs</h1>
            <p className="mt-1 text-sm text-slate-600">
              Append-only security and organization activity history ({orgTimezone}).
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-3">
            <div className="flex items-center gap-2">
              <label htmlFor="audit-action-filter" className="text-xs font-medium text-slate-600">
                Action
              </label>
              <input
                id="audit-action-filter"
                name="actionFilter"
                type="text"
                placeholder="e.g., ORG_SETTINGS_UPDATED"
                value={actionFilter}
                onChange={(e) => {
                  setPage(0);
                  setActionFilter(e.target.value);
                }}
                className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm text-slate-900"
              />
            </div>
            <div className="flex items-center gap-2">
              <label htmlFor="audit-resource-filter" className="text-xs font-medium text-slate-600">
                Resource Type
              </label>
              <input
                id="audit-resource-filter"
                name="resourceTypeFilter"
                type="text"
                placeholder="e.g., Organization, Membership"
                value={resourceTypeFilter}
                onChange={(e) => {
                  setPage(0);
                  setResourceTypeFilter(e.target.value);
                }}
                className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm text-slate-900"
              />
            </div>
            {(actionFilter || resourceTypeFilter) && (
              <button
                type="button"
                onClick={() => {
                  setActionFilter("");
                  setResourceTypeFilter("");
                  setPage(0);
                }}
                className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
              >
                Clear
              </button>
            )}
          </div>
        </div>

        <ErrorAlert error={error} onDismiss={() => setError(null)} />

        <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
          {loading ? (
            <div role="status" className="p-6 text-sm text-slate-600">
              Loading audit records...
            </div>
          ) : !data || data.items.length === 0 ? (
            <div className="p-6 text-sm text-slate-600">
              No matching audit records found.
            </div>
          ) : (
            <>
              <table className="w-full text-left text-xs">
                <thead className="border-b border-slate-200 bg-slate-50 uppercase text-slate-600">
                  <tr>
                    <th className="px-4 py-3">Timestamp ({orgTimezone})</th>
                    <th className="px-4 py-3">Actor</th>
                    <th className="px-4 py-3">Action</th>
                    <th className="px-4 py-3">Resource</th>
                    <th className="px-4 py-3">Metadata</th>
                    <th className="px-4 py-3">Correlation ID</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200">
                  {data.items.map((item) => {
                    const expanded = Boolean(expandedRowIds[item.id]);
                    const isLongJson = item.metadataJson.length > 90;
                    return (
                      <tr key={item.id}>
                        <td
                          className="whitespace-nowrap px-4 py-3 text-slate-700"
                          title={`UTC: ${item.createdAt}`}
                        >
                          <div>{formatInOrgTimezone(item.createdAt, orgTimezone)}</div>
                          <div className="font-mono text-[10px] text-slate-400">
                            {item.createdAt}
                          </div>
                        </td>
                        <td className="px-4 py-3 text-slate-800">{item.actorEmail ?? "System"}</td>
                        <td className="px-4 py-3 font-semibold text-slate-900">{item.action}</td>
                        <td className="px-4 py-3 text-slate-700">
                          {item.resourceType} {item.resourceId ? `(${item.resourceId.slice(0, 8)}...)` : ""}
                        </td>
                        <td className="max-w-sm px-4 py-3 font-mono text-slate-600">
                          <div className={expanded ? "break-all whitespace-pre-wrap" : "truncate"}>
                            {item.metadataJson}
                          </div>
                          {isLongJson && (
                            <button
                              type="button"
                              onClick={() =>
                                setExpandedRowIds((prev) => ({
                                  ...prev,
                                  [item.id]: !prev[item.id],
                                }))
                              }
                              className="mt-1 text-[11px] font-sans font-medium text-indigo-700 underline hover:text-indigo-900"
                            >
                              {expanded ? "Collapse JSON" : "View Full JSON"}
                            </button>
                          )}
                        </td>
                        <td className="px-4 py-3 font-mono text-slate-500">{item.correlationId ?? "—"}</td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
              <div className="flex items-center justify-between border-t border-slate-200 px-4 py-3 text-xs text-slate-600">
                <span>
                  Page {data.page + 1} of {Math.max(1, data.totalPages)} ({data.totalElements} events)
                </span>
                <div className="flex gap-2">
                  <button
                    type="button"
                    disabled={page === 0}
                    onClick={() => setPage((p) => Math.max(0, p - 1))}
                    className="rounded border border-slate-300 px-2.5 py-1 disabled:opacity-40"
                  >
                    Previous
                  </button>
                  <button
                    type="button"
                    disabled={page + 1 >= data.totalPages}
                    onClick={() => setPage((p) => p + 1)}
                    className="rounded border border-slate-300 px-2.5 py-1 disabled:opacity-40"
                  >
                    Next
                  </button>
                </div>
              </div>
            </>
          )}
        </div>
      </div>
    </AppShell>
  );
}
