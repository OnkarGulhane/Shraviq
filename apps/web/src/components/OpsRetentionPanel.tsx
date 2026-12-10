"use client";

import { useCallback, useEffect, useState } from "react";
import {
  ApiClientError,
  type OpsDiagnosticsView,
  type RetentionSweepResult,
  fetchOpsDiagnostics,
  runRetentionSweep,
  updateRetentionPolicy,
} from "@/lib/api-client";

interface OpsRetentionPanelProps {
  apiBaseUrl: string;
  accessToken: string | null;
  organizationId: string | null;
  canManageSettings: boolean;
}

export function OpsRetentionPanel({
  apiBaseUrl,
  accessToken,
  organizationId,
  canManageSettings,
}: OpsRetentionPanelProps) {
  const [diagnostics, setDiagnostics] = useState<OpsDiagnosticsView | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [savingPolicy, setSavingPolicy] = useState(false);
  const [runningSweep, setRunningSweep] = useState(false);
  const [confirmLivePurge, setConfirmLivePurge] = useState(false);
  const [lastSweep, setLastSweep] = useState<RetentionSweepResult | null>(null);

  const [callDays, setCallDays] = useState("1095");
  const [recordingDays, setRecordingDays] = useState("180");
  const [exportDays, setExportDays] = useState("7");
  const [webhookDays, setWebhookDays] = useState("90");
  const [auditDays, setAuditDays] = useState("365");

  const loadDiagnostics = useCallback(async () => {
    if (!accessToken || !organizationId || !canManageSettings) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const data = await fetchOpsDiagnostics(apiBaseUrl, accessToken, organizationId);
      setDiagnostics(data);
      setCallDays(String(data.retentionPolicy.callRetentionDays));
      setRecordingDays(String(data.retentionPolicy.recordingRetentionDays));
      setExportDays(String(data.retentionPolicy.exportRetentionDays));
      setWebhookDays(String(data.retentionPolicy.webhookRetentionDays));
      setAuditDays(String(data.retentionPolicy.auditRetentionDays));
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Unable to load operational diagnostics",
      );
    } finally {
      setLoading(false);
    }
  }, [accessToken, apiBaseUrl, canManageSettings, organizationId]);

  useEffect(() => {
    void loadDiagnostics();
  }, [loadDiagnostics]);

  const handleSavePolicy = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !organizationId) return;
    setSavingPolicy(true);
    setError(null);
    setFeedback(null);
    try {
      const updated = await updateRetentionPolicy(apiBaseUrl, accessToken, organizationId, {
        callRetentionDays: Number(callDays),
        recordingRetentionDays: Number(recordingDays),
        exportRetentionDays: Number(exportDays),
        webhookRetentionDays: Number(webhookDays),
        auditRetentionDays: Number(auditDays),
      });
      setFeedback(
        `Retention policy saved: calls ${updated.callRetentionDays}d, audio ${updated.recordingRetentionDays}d, exports ${updated.exportRetentionDays}d.`,
      );
      await loadDiagnostics();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Failed to save retention policy",
      );
    } finally {
      setSavingPolicy(false);
    }
  };

  const handleExecuteSweep = async (dryRun: boolean) => {
    if (!accessToken || !organizationId) return;
    setRunningSweep(true);
    setError(null);
    setFeedback(null);
    try {
      const result = await runRetentionSweep(apiBaseUrl, accessToken, organizationId, dryRun);
      setLastSweep(result);
      setConfirmLivePurge(false);
      setFeedback(
        dryRun
          ? `Dry-run completed: ${result.purgedRecordings} recordings and ${result.purgedExports} exports eligible (${result.skippedLegalHoldRecordings} under LEGAL_HOLD).`
          : `Live purge completed: purged ${result.purgedRecordings} recordings, ${result.purgedExports} exports, ${result.purgedWebhookDeliveries} webhook logs.`,
      );
      await loadDiagnostics();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Retention sweep execution failed",
      );
    } finally {
      setRunningSweep(false);
    }
  };

  if (!canManageSettings) {
    return (
      <div className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-600 shadow-sm">
        Only organization Owners and Admins (<code>settings.manage</code>) can view operational
        diagnostics or manage data retention policies.
      </div>
    );
  }

  return (
    <div className="space-y-6">
      {feedback && (
        <div
          role="status"
          className="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-2 text-sm text-emerald-900"
        >
          {feedback}
        </div>
      )}
      {error && (
        <div
          role="alert"
          className="rounded-lg border border-red-200 bg-red-50 px-4 py-2 text-sm text-red-900"
        >
          {error}
        </div>
      )}

      {loading ? (
        <div role="status" className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-600">
          Loading operational diagnostics and retention rules...
        </div>
      ) : (
        diagnostics && (
          <>
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-4">
              <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
                <p className="text-xs font-medium text-slate-500">Runtime Health &amp; DB</p>
                <p className="mt-1 text-lg font-semibold text-slate-900">
                  {diagnostics.serviceStatus} ({diagnostics.databaseLatencyMs} ms)
                </p>
                <p className="mt-1 text-xs text-slate-600">
                  Pool: {diagnostics.poolStats.activeConnections}/{diagnostics.poolStats.maxPoolSize} ·{" "}
                  Rate Limit: {diagnostics.rateLimitProvider}
                </p>
              </div>
              <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
                <p className="text-xs font-medium text-slate-500">SLA / DR Targets</p>
                <p className="mt-1 text-lg font-semibold text-slate-900">
                  {diagnostics.slaTargets.availabilityTargetPercent}% Uptime
                </p>
                <p className="mt-1 text-xs text-slate-600">
                  RPO &le; {diagnostics.slaTargets.rpoHours}h · RTO &le; {diagnostics.slaTargets.rtoHours}h
                </p>
              </div>
              <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
                <p className="text-xs font-medium text-slate-500">Active Worker Queues</p>
                <p className="mt-1 text-lg font-semibold text-slate-900">
                  {diagnostics.queueStats.queuedExports +
                    diagnostics.queueStats.queuedTranscriptions +
                    diagnostics.queueStats.pendingWebhookDeliveries}{" "}
                  Pending
                </p>
                <p className="mt-1 text-xs text-slate-600">
                  Exports {diagnostics.queueStats.queuedExports} · STT{" "}
                  {diagnostics.queueStats.queuedTranscriptions} · Webhooks{" "}
                  {diagnostics.queueStats.pendingWebhookDeliveries}
                </p>
              </div>
              <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
                <p className="text-xs font-medium text-slate-500">Holds &amp; Dead-Letter Alerts</p>
                <p className="mt-1 text-lg font-semibold text-slate-900">
                  {diagnostics.queueStats.deadLetterWebhookDeliveries} Dead-Letter
                </p>
                <p className="mt-1 text-xs text-slate-600">
                  {diagnostics.queueStats.legalHoldRecordings} recordings under LEGAL_HOLD
                </p>
              </div>
            </div>

            <div className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
              <div className="flex flex-wrap items-start justify-between gap-4">
                <div>
                  <h2 className="text-base font-semibold text-slate-900">
                    Data Retention Governance (<code>TBD-017</code>)
                  </h2>
                  <p className="mt-1 text-xs text-slate-600">
                    Purges expired recordings, transcripts, AI insights, exports, and webhook logs while
                    preserving <code>LEGAL_HOLD</code> records and statutory GST tax records.
                  </p>
                </div>
                <span className="rounded-full bg-slate-100 px-3 py-1 text-xs font-medium text-slate-800">
                  GST Invoices Locked: {diagnostics.retentionPolicy.invoiceRetentionDays} days (8 years)
                </span>
              </div>

              <form onSubmit={(e) => void handleSavePolicy(e)} className="mt-4 space-y-4">
                <div className="grid grid-cols-1 gap-4 sm:grid-cols-3 lg:grid-cols-5">
                  <div>
                    <label htmlFor="ret-calls" className="block text-xs font-medium text-slate-600">
                      Call Metadata (Days)
                    </label>
                    <input
                      id="ret-calls"
                      type="number"
                      min={90}
                      max={3650}
                      value={callDays}
                      onChange={(e) => setCallDays(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
                    />
                  </div>
                  <div>
                    <label htmlFor="ret-recordings" className="block text-xs font-medium text-slate-600">
                      Recordings / AI (Days)
                    </label>
                    <input
                      id="ret-recordings"
                      type="number"
                      min={30}
                      max={3650}
                      value={recordingDays}
                      onChange={(e) => setRecordingDays(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
                    />
                  </div>
                  <div>
                    <label htmlFor="ret-exports" className="block text-xs font-medium text-slate-600">
                      Async Exports (Days)
                    </label>
                    <input
                      id="ret-exports"
                      type="number"
                      min={1}
                      max={90}
                      value={exportDays}
                      onChange={(e) => setExportDays(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
                    />
                  </div>
                  <div>
                    <label htmlFor="ret-webhooks" className="block text-xs font-medium text-slate-600">
                      Webhook Logs (Days)
                    </label>
                    <input
                      id="ret-webhooks"
                      type="number"
                      min={7}
                      max={365}
                      value={webhookDays}
                      onChange={(e) => setWebhookDays(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
                    />
                  </div>
                  <div>
                    <label htmlFor="ret-audit" className="block text-xs font-medium text-slate-600">
                      Audit Logs (Days)
                    </label>
                    <input
                      id="ret-audit"
                      type="number"
                      min={90}
                      max={2555}
                      value={auditDays}
                      onChange={(e) => setAuditDays(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
                    />
                  </div>
                </div>

                <div className="flex flex-wrap items-center gap-3 pt-2">
                  <button
                    type="submit"
                    disabled={savingPolicy}
                    className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white hover:bg-slate-800 disabled:opacity-60"
                  >
                    {savingPolicy ? "Saving..." : "Save Retention Policy"}
                  </button>
                  <button
                    type="button"
                    disabled={runningSweep}
                    onClick={() => void handleExecuteSweep(true)}
                    className="rounded-lg border border-slate-300 px-4 py-2 text-sm font-medium text-slate-800 hover:bg-slate-50 disabled:opacity-60"
                  >
                    Preview Sweep (Dry-Run)
                  </button>
                  {!confirmLivePurge ? (
                    <button
                      type="button"
                      disabled={runningSweep}
                      onClick={() => setConfirmLivePurge(true)}
                      className="rounded-lg border border-red-300 px-4 py-2 text-sm font-medium text-red-700 hover:bg-red-50 disabled:opacity-60"
                    >
                      Run Live Purge
                    </button>
                  ) : (
                    <div className="flex items-center gap-2 rounded-lg border border-red-200 bg-red-50 px-3 py-1.5">
                      <span className="text-xs font-medium text-red-900">
                        Confirm permanent purge of expired non-hold records?
                      </span>
                      <button
                        type="button"
                        disabled={runningSweep}
                        onClick={() => void handleExecuteSweep(false)}
                        className="rounded bg-red-700 px-2.5 py-1 text-xs font-semibold text-white hover:bg-red-800"
                      >
                        {runningSweep ? "Purging..." : "Confirm Purge"}
                      </button>
                      <button
                        type="button"
                        onClick={() => setConfirmLivePurge(false)}
                        className="text-xs font-medium text-slate-700 hover:underline"
                      >
                        Cancel
                      </button>
                    </div>
                  )}
                </div>
              </form>

              {lastSweep && (
                <div className="mt-4 rounded-lg border border-slate-200 bg-slate-50 p-3 text-xs text-slate-700">
                  Latest sweep ({lastSweep.triggerMode}): recordings {lastSweep.purgedRecordings},
                  transcripts {lastSweep.purgedTranscripts}, AI insights {lastSweep.purgedInsights},
                  exports {lastSweep.purgedExports}, webhooks {lastSweep.purgedWebhookDeliveries},
                  legal hold skipped {lastSweep.skippedLegalHoldRecordings}.
                </div>
              )}
            </div>

            <div className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
              <h3 className="text-sm font-semibold text-slate-900">Recent Retention Sweep Runs</h3>
              {diagnostics.recentPurgeRuns.length === 0 ? (
                <p className="mt-2 text-xs text-slate-500">
                  No retention purge sweeps have executed for this organization yet.
                </p>
              ) : (
                <div className="mt-3 overflow-x-auto">
                  <table className="min-w-full text-left text-xs text-slate-700">
                    <thead>
                      <tr className="border-b border-slate-200 text-slate-500">
                        <th className="py-2 pr-4 font-medium">Mode</th>
                        <th className="py-2 pr-4 font-medium">Recordings</th>
                        <th className="py-2 pr-4 font-medium">Transcripts / AI</th>
                        <th className="py-2 pr-4 font-medium">Exports</th>
                        <th className="py-2 pr-4 font-medium">Webhooks</th>
                        <th className="py-2 pr-4 font-medium">Legal Hold Skipped</th>
                        <th className="py-2 font-medium">Executed At</th>
                      </tr>
                    </thead>
                    <tbody>
                      {diagnostics.recentPurgeRuns.map((run) => (
                        <tr key={run.id} className="border-b border-slate-100">
                          <td className="py-2 pr-4 font-medium">{run.triggerMode}</td>
                          <td className="py-2 pr-4">{run.purgedRecordings}</td>
                          <td className="py-2 pr-4">
                            {run.purgedTranscripts} / {run.purgedInsights}
                          </td>
                          <td className="py-2 pr-4">{run.purgedExports}</td>
                          <td className="py-2 pr-4">{run.purgedWebhookDeliveries}</td>
                          <td className="py-2 pr-4">{run.skippedLegalHoldRecordings}</td>
                          <td className="py-2">{run.executedAt}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          </>
        )
      )}
    </div>
  );
}
