"use client";

import { useCallback, useEffect, useState } from "react";
import { AppShell } from "@/components/AppShell";
import {
  ApiClientError,
  type AuditLogPage,
  fetchAuditLogs,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";

export default function AuditLogsPage() {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const canReadAudit = hasCapability("audit.read");

  const [data, setData] = useState<AuditLogPage | null>(null);
  const [page, setPage] = useState(0);
  const [actionFilter, setActionFilter] = useState("");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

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
        action: actionFilter || undefined,
      });
      setData(result);
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to load audit logs",
      );
    } finally {
      setLoading(false);
    }
  }, [accessToken, actionFilter, apiBaseUrl, canReadAudit, orgId, page]);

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
          <strong>Permission Denied:</strong> Your role does not include <code>audit.read</code> access.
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
              Append-only security and organization activity history.
            </p>
          </div>
          <div className="flex items-center gap-2">
            <label htmlFor="audit-action-filter" className="text-xs font-medium text-slate-600">
              Action Filter
            </label>
            <input
              id="audit-action-filter"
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
        </div>

        {error && (
          <div
            role="alert"
            className="rounded-lg border border-red-200 bg-red-50 px-4 py-2 text-sm text-red-900"
          >
            {error}
          </div>
        )}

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
                    <th className="px-4 py-3">Timestamp (UTC)</th>
                    <th className="px-4 py-3">Actor</th>
                    <th className="px-4 py-3">Action</th>
                    <th className="px-4 py-3">Resource</th>
                    <th className="px-4 py-3">Metadata</th>
                    <th className="px-4 py-3">Correlation ID</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200">
                  {data.items.map((item) => (
                    <tr key={item.id}>
                      <td className="px-4 py-3 font-mono text-slate-700">{item.createdAt}</td>
                      <td className="px-4 py-3 text-slate-800">{item.actorEmail ?? "System"}</td>
                      <td className="px-4 py-3 font-semibold text-slate-900">{item.action}</td>
                      <td className="px-4 py-3 text-slate-700">
                        {item.resourceType} {item.resourceId ? `(${item.resourceId.slice(0, 8)}...)` : ""}
                      </td>
                      <td className="px-4 py-3 font-mono text-slate-600">{item.metadataJson}</td>
                      <td className="px-4 py-3 font-mono text-slate-500">{item.correlationId ?? "—"}</td>
                    </tr>
                  ))}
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
