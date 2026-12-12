"use client";

import { useCallback, useEffect, useState } from "react";
import {
  Ban,
  Download,
  FileSpreadsheet,
  RefreshCw,
  Trash2,
} from "lucide-react";
import { AppShell } from "@/components/AppShell";
import { ConfirmActionModal } from "@/components/ConfirmActionModal";
import { ErrorAlert, type ErrorAlertState, toErrorAlert } from "@/components/ErrorAlert";
import {
  type CallHistoryReportPage,
  type CallType,
  type ExcludedNumberView,
  type ExportJobView,
  type MemberView,
  type SummaryReportResponse,
  addExcludedNumber,
  downloadQueuedExportBlob,
  fetchCallHistoryReport,
  fetchSummaryReport,
  listExcludedNumbers,
  listExportJobs,
  listMembers,
  removeExcludedNumber,
  requestReportExport,
  triggerPendingExportProcessing,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";
import { formatDuration, formatInOrgTimezone } from "@/lib/format";

type ReportTab =
  | "SUMMARY"
  | "ANALYSIS"
  | "CALL_HISTORY"
  | "DAY_WISE"
  | "HOURLY"
  | "MONTHLY"
  | "NEVER_ATTENDED"
  | "NOT_PICKED_UP"
  | "UNIQUE_CLIENTS"
  | "EXCLUDED_NUMBERS";

function triggerBrowserDownload(blob: Blob, fileName: string) {
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = fileName;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  URL.revokeObjectURL(url);
}

export default function ReportsPage() {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const activeMembership = user?.memberships.find((m) => m.organizationId === orgId);
  const orgTimezone = activeMembership?.timezone ?? "Asia/Kolkata";

  const canReadReports = hasCapability("reports.read");
  const canFilterEmployees =
    hasCapability("calls.read.organization") || hasCapability("calls.read.team");
  const canExport = hasCapability("exports.create");
  const canManageExcluded = hasCapability("settings.manage");

  const [activeTab, setActiveTab] = useState<ReportTab>("SUMMARY");

  // Shared report filters across cards, charts, tabs, and exports (RPT-003)
  const [fromDate, setFromDate] = useState("");
  const [toDate, setToDate] = useState("");
  const [employeeId, setEmployeeId] = useState("");
  const [callType, setCallType] = useState<CallType | "">("");
  const [excludeNumbers, setExcludeNumbers] = useState(true);
  const [historyPage, setHistoryPage] = useState(0);

  const [summary, setSummary] = useState<SummaryReportResponse | null>(null);
  const [history, setHistory] = useState<CallHistoryReportPage | null>(null);
  const [members, setMembers] = useState<MemberView[]>([]);
  const [excludedList, setExcludedList] = useState<ExcludedNumberView[]>([]);
  const [exportJobs, setExportJobs] = useState<ExportJobView[]>([]);

  const [newExclPhone, setNewExclPhone] = useState("");
  const [newExclReason, setNewExclReason] = useState("");
  const [exportTarget, setExportTarget] = useState<"CALL_HISTORY_REPORT" | "SUMMARY_REPORT">(
    "CALL_HISTORY_REPORT",
  );
  const [forceAsyncExport, setForceAsyncExport] = useState(false);

  const [loading, setLoading] = useState(true);
  const [exporting, setExporting] = useState(false);
  const [error, setError] = useState<ErrorAlertState | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [pendingExclusionDelete, setPendingExclusionDelete] =
    useState<ExcludedNumberView | null>(null);
  const [removingExclusion, setRemovingExclusion] = useState(false);

  const loadReports = useCallback(async () => {
    if (!accessToken || !orgId || !canReadReports) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const filters = {
        fromDate: fromDate || undefined,
        toDate: toDate || undefined,
        employeeId: employeeId || undefined,
        callType: callType || undefined,
        excludeNumbers,
      };
      const [sumRes, histRes, exclRes, jobsRes, memRes] = await Promise.all([
        fetchSummaryReport(apiBaseUrl, accessToken, orgId, filters),
        fetchCallHistoryReport(apiBaseUrl, accessToken, orgId, {
          ...filters,
          page: historyPage,
          size: 20,
        }),
        listExcludedNumbers(apiBaseUrl, accessToken, orgId).catch(() => []),
        canExport
          ? listExportJobs(apiBaseUrl, accessToken, orgId).catch(() => [])
          : Promise.resolve([]),
        hasCapability("members.manage") || canFilterEmployees
          ? listMembers(apiBaseUrl, accessToken, orgId).catch(() => [])
          : Promise.resolve([]),
      ]);
      setSummary(sumRes);
      setHistory(histRes);
      setExcludedList(exclRes);
      setExportJobs(jobsRes);
      setMembers(memRes.filter((m) => m.status === "ACTIVE"));
    } catch (err) {
      setError(toErrorAlert(err, "Unable to load reports"));
    } finally {
      setLoading(false);
    }
  }, [
    accessToken,
    apiBaseUrl,
    callType,
    canExport,
    canFilterEmployees,
    canReadReports,
    employeeId,
    excludeNumbers,
    fromDate,
    hasCapability,
    historyPage,
    orgId,
    toDate,
  ]);

  useEffect(() => {
    void loadReports();
  }, [loadReports]);

  useEffect(() => {
    if (!accessToken || !orgId || !canExport) return;
    const hasPending = exportJobs.some(
      (job) => job.status === "QUEUED" || job.status === "PROCESSING",
    );
    if (!hasPending) return;
    const timer = window.setInterval(() => {
      void listExportJobs(apiBaseUrl, accessToken, orgId)
        .then((jobs) => setExportJobs(jobs))
        .catch(() => undefined);
    }, 5000);
    return () => window.clearInterval(timer);
  }, [accessToken, apiBaseUrl, canExport, exportJobs, orgId]);

  const handleExport = async (format: "CSV" | "XLSX") => {
    if (!accessToken || !orgId) return;
    setExporting(true);
    setError(null);
    setFeedback(null);
    try {
      const result = await requestReportExport(apiBaseUrl, accessToken, orgId, {
        exportType: exportTarget,
        format,
        fromDate: fromDate || undefined,
        toDate: toDate || undefined,
        employeeId: employeeId || undefined,
        callType: callType || undefined,
        excludeNumbers,
        forceAsync: forceAsyncExport,
      });

      if (result.kind === "immediate") {
        triggerBrowserDownload(result.blob, result.fileName);
        setFeedback(`Downloaded ${result.fileName} (${format}).`);
      } else {
        setFeedback(
          `Async export queued (${result.job.format} • ${result.job.status}). Check Async Export Jobs below.`,
        );
        const jobs = await listExportJobs(apiBaseUrl, accessToken, orgId).catch(() => []);
        setExportJobs(jobs);
      }
    } catch (err) {
      setError(toErrorAlert(err, "Unable to export report"));
    } finally {
      setExporting(false);
    }
  };

  const handleRefreshAndProcessJobs = async () => {
    if (!accessToken || !orgId) return;
    setError(null);
    try {
      await triggerPendingExportProcessing(apiBaseUrl, accessToken, orgId).catch(() => undefined);
      const jobs = await listExportJobs(apiBaseUrl, accessToken, orgId);
      setExportJobs(jobs);
    } catch (err) {
      setError(toErrorAlert(err, "Unable to refresh export queue"));
    }
  };

  const handleDownloadJob = async (jobId: string) => {
    if (!accessToken || !orgId) return;
    setError(null);
    try {
      const { blob, fileName } = await downloadQueuedExportBlob(
        apiBaseUrl,
        accessToken,
        orgId,
        jobId,
      );
      triggerBrowserDownload(blob, fileName);
      setFeedback(`Downloaded ${fileName}.`);
    } catch (err) {
      setError(toErrorAlert(err, "Unable to download export artifact"));
    }
  };

  const handleAddExcluded = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !newExclPhone.trim()) return;
    setError(null);
    setFeedback(null);
    try {
      const created = await addExcludedNumber(apiBaseUrl, accessToken, orgId, {
        phoneNumber: newExclPhone.trim(),
        reason: newExclReason.trim() || undefined,
      });
      setNewExclPhone("");
      setNewExclReason("");
      setFeedback(
        `Excluded ${created.phoneOriginal} from reports & report exports (Call Logs unaffected).`,
      );
      await loadReports();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to add excluded number"));
    }
  };

  const handleConfirmRemoveExcluded = async () => {
    if (!accessToken || !orgId || !pendingExclusionDelete) return;
    setRemovingExclusion(true);
    setError(null);
    setFeedback(null);
    try {
      await removeExcludedNumber(
        apiBaseUrl,
        accessToken,
        orgId,
        pendingExclusionDelete.id,
      );
      setFeedback(
        `Removed ${pendingExclusionDelete.phoneOriginal} from report exclusions.`,
      );
      setPendingExclusionDelete(null);
      await loadReports();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to remove excluded number"));
    } finally {
      setRemovingExclusion(false);
    }
  };

  const handleClearFilters = () => {
    setFromDate("");
    setToDate("");
    setEmployeeId("");
    setCallType("");
    setExcludeNumbers(true);
    setHistoryPage(0);
  };

  if (!loading && !canReadReports) {
    return (
      <AppShell>
        <div
          role="alert"
          className="rounded-xl border border-amber-300 bg-amber-50 p-6 text-sm text-amber-950"
        >
          <strong>Permission Denied:</strong> Your role does not include Reports access.
        </div>
      </AppShell>
    );
  }

  const maxTypeCount = Math.max(
    1,
    ...(summary?.callTypeBreakdown.map((r) => r.count) ?? [1]),
  );

  return (
    <AppShell>
      <div className="space-y-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h1 className="text-2xl font-bold text-slate-900">
              Reports &amp; Analytics
            </h1>
            <p className="mt-1 text-xs text-slate-600">
              Timezone: <strong>{summary?.timezone ?? orgTimezone}</strong>
              {summary?.workingWindowDescription &&
                ` • Shift Window: ${summary.workingWindowDescription}`}
              {summary && summary.excludedCallsOmitted > 0 &&
                ` • ${summary.excludedCallsOmitted} excluded calls omitted`}
              {summary?.phoneMaskingApplied && " • Phone masking enabled for your role"}
            </p>
          </div>

          {canExport && (
            <div className="flex flex-wrap items-center gap-2">
              <select
                id="export-target"
                name="exportTarget"
                aria-label="Export dataset"
                value={exportTarget}
                onChange={(e) =>
                  setExportTarget(e.target.value as "CALL_HISTORY_REPORT" | "SUMMARY_REPORT")
                }
                className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
              >
                <option value="CALL_HISTORY_REPORT">Call History Export</option>
                <option value="SUMMARY_REPORT">Employee Summary Export</option>
              </select>
              <label
                htmlFor="export-force-async"
                className="inline-flex cursor-pointer items-center gap-1.5 text-xs text-slate-700"
              >
                <input
                  id="export-force-async"
                  name="forceAsyncExport"
                  type="checkbox"
                  checked={forceAsyncExport}
                  onChange={(e) => setForceAsyncExport(e.target.checked)}
                />
                <span>Queue Async Job</span>
              </label>
              <button
                type="button"
                disabled={exporting}
                onClick={() => void handleExport("CSV")}
                className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50"
              >
                <Download className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Export CSV</span>
              </button>
              <button
                type="button"
                disabled={exporting}
                onClick={() => void handleExport("XLSX")}
                className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-50"
              >
                <FileSpreadsheet className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Export XLSX</span>
              </button>
            </div>
          )}
        </div>

        {feedback && (
          <div
            role="status"
            className="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-2 text-xs text-emerald-900"
          >
            {feedback}
          </div>
        )}

        <ErrorAlert error={error} onDismiss={() => setError(null)} />

        {/* Shared Filters across cards, charts, tabs, and exports */}
        <section className="flex flex-wrap items-center gap-3 rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
          <input
            id="report-from-date"
            name="fromDate"
            type="date"
            aria-label="From date"
            value={fromDate}
            onChange={(e) => {
              setFromDate(e.target.value);
              setHistoryPage(0);
            }}
            className="rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs text-slate-900"
          />
          <input
            id="report-to-date"
            name="toDate"
            type="date"
            aria-label="To date"
            value={toDate}
            onChange={(e) => {
              setToDate(e.target.value);
              setHistoryPage(0);
            }}
            className="rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs text-slate-900"
          />
          <select
            id="report-call-type"
            name="callType"
            aria-label="Filter by call type"
            value={callType}
            onChange={(e) => {
              setCallType(e.target.value as CallType | "");
              setHistoryPage(0);
            }}
            className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
          >
            <option value="">All Call Types</option>
            <option value="INCOMING">Incoming</option>
            <option value="OUTGOING">Outgoing</option>
            <option value="MISSED">Missed</option>
            <option value="REJECTED">Rejected</option>
            <option value="BLOCKED">Blocked</option>
          </select>

          {canFilterEmployees && members.length > 0 && (
            <select
              id="report-employee"
              name="employeeId"
              aria-label="Filter by employee"
              value={employeeId}
              onChange={(e) => {
                setEmployeeId(e.target.value);
                setHistoryPage(0);
              }}
              className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
            >
              <option value="">All Employees</option>
              {members.map((m) => (
                <option key={m.userId} value={m.userId}>
                  {m.fullName}
                </option>
              ))}
            </select>
          )}

          <label
            htmlFor="report-exclude-numbers"
            className="inline-flex cursor-pointer items-center gap-2 text-xs text-slate-700"
          >
            <input
              id="report-exclude-numbers"
              name="excludeNumbers"
              type="checkbox"
              checked={excludeNumbers}
              onChange={(e) => {
                setExcludeNumbers(e.target.checked);
                setHistoryPage(0);
              }}
            />
            <span>Exclude configured numbers ({excludedList.length})</span>
          </label>

          {(fromDate || toDate || employeeId || callType || !excludeNumbers) && (
            <button
              type="button"
              onClick={handleClearFilters}
              className="ml-auto rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
            >
              Clear Filters
            </button>
          )}
        </section>

        {/* Report Tabs */}
        <nav
          aria-label="Report sections"
          className="flex flex-wrap gap-1.5 border-b border-slate-200 pb-2 text-xs"
        >
          {(
            [
              ["SUMMARY", "Summary"],
              ["ANALYSIS", "Visual Analysis"],
              ["CALL_HISTORY", "Call History"],
              ["DAY_WISE", "Day-wise Analysis"],
              ["HOURLY", "Hourly Analysis"],
              ["MONTHLY", "Monthly Report"],
              ["NEVER_ATTENDED", "Never Attended"],
              ["NOT_PICKED_UP", "Not Picked Up by Client"],
              ["UNIQUE_CLIENTS", "Unique Clients"],
              ["EXCLUDED_NUMBERS", "Excluded Numbers"],
            ] as Array<[ReportTab, string]>
          ).map(([tabKey, label]) => (
            <button
              key={tabKey}
              type="button"
              onClick={() => setActiveTab(tabKey)}
              className={`rounded-lg px-3 py-1.5 font-medium transition ${
                activeTab === tabKey
                  ? "bg-slate-900 text-white"
                  : "bg-white text-slate-700 hover:bg-slate-100"
              }`}
            >
              {label}
            </button>
          ))}
        </nav>

        {loading ? (
          <div role="status" className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-600">
            Computing reports...
          </div>
        ) : (
          <>
            {activeTab === "SUMMARY" && summary && (
              <div className="space-y-5">
                <section className="grid grid-cols-2 gap-3 sm:grid-cols-4 lg:grid-cols-8">
                  {[
                    ["Total Calls", String(summary.kpis.totalCalls), ""],
                    ["Connected Calls", String(summary.kpis.connectedCalls), ""],
                    ["Unique Clients", String(summary.kpis.uniqueClients), ""],
                    ["Never Attended", String(summary.kpis.neverAttendedCount), ""],
                    ["Not Picked Up", String(summary.kpis.notPickedUpByClientCount), ""],
                    [
                      "Total Duration",
                      formatDuration(summary.kpis.totalDurationSeconds),
                      "",
                    ],
                    [
                      "Avg Connected",
                      formatDuration(summary.kpis.avgConnectedDurationSeconds),
                      "",
                    ],
                    [
                      "Working / Non-Work",
                      `${summary.kpis.workingHoursCalls} / ${summary.kpis.nonWorkingHoursCalls}`,
                      `${formatDuration(summary.kpis.workingHoursDurationSeconds)} / ${formatDuration(summary.kpis.nonWorkingHoursDurationSeconds)}`,
                    ],
                  ].map(([title, val, sub]) => (
                    <div
                      key={title}
                      className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm"
                    >
                      <p className="text-[11px] text-slate-500">{title}</p>
                      <p className="mt-1 text-lg font-bold text-slate-900">{val}</p>
                      {sub && <p className="mt-0.5 font-mono text-[11px] text-slate-500">{sub}</p>}
                    </div>
                  ))}
                </section>

                {/* Chart + Accessible Tabular Equivalent (RPT-004, RPT-010) */}
                <section className="grid grid-cols-1 gap-4 lg:grid-cols-2">
                  <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
                    <h2 className="text-sm font-semibold text-slate-900">
                      Call Type Distribution Chart
                    </h2>
                    <div className="mt-3 space-y-2.5 text-xs">
                      {summary.callTypeBreakdown.map((row) => (
                        <div key={row.callType} className="space-y-1">
                          <div className="flex justify-between">
                            <span className="font-medium text-slate-700">{row.callType}</span>
                            <span className="font-mono text-slate-600">
                              {row.count} ({formatDuration(row.totalDurationSeconds)})
                            </span>
                          </div>
                          <div className="h-2 w-full overflow-hidden rounded-full bg-slate-100">
                            <div
                              className="h-full bg-slate-800"
                              style={{
                                width: `${Math.round((row.count / maxTypeCount) * 100)}%`,
                              }}
                            />
                          </div>
                        </div>
                      ))}
                    </div>
                  </div>

                  <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
                    <h2 className="text-sm font-semibold text-slate-900">
                      Call Type Summary Table
                    </h2>
                    <table className="mt-3 w-full text-left text-xs">
                      <thead className="border-b border-slate-200 text-slate-500">
                        <tr>
                          <th className="py-2">Call Type</th>
                          <th className="py-2">Count</th>
                          <th className="py-2">Total Duration</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-100">
                        {summary.callTypeBreakdown.map((row) => (
                          <tr key={row.callType}>
                            <td className="py-2 font-medium text-slate-900">{row.callType}</td>
                            <td className="py-2">{row.count}</td>
                            <td className="py-2 font-mono">
                              {formatDuration(row.totalDurationSeconds)}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </section>

                {/* Employee Summary Table (RPT-006) */}
                <section className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
                  <div className="border-b border-slate-200 px-4 py-3">
                    <h2 className="text-sm font-semibold text-slate-900">
                      Employee Performance Summary
                    </h2>
                  </div>
                  {summary.employeeSummaries.length === 0 ? (
                    <p className="p-6 text-xs text-slate-500">
                      No employee call activity matches the current filters.
                    </p>
                  ) : (
                    <table className="w-full text-left text-xs">
                      <thead className="border-b border-slate-200 bg-slate-50 uppercase text-slate-600">
                        <tr>
                          <th className="px-3 py-2.5">Employee</th>
                          <th className="px-3 py-2.5">Total</th>
                          <th className="px-3 py-2.5">Connected</th>
                          <th className="px-3 py-2.5">Total Dur.</th>
                          <th className="px-3 py-2.5">Avg Conn</th>
                          <th className="px-3 py-2.5">Never Att.</th>
                          <th className="px-3 py-2.5">Not Picked</th>
                          <th className="px-3 py-2.5">Clients</th>
                          <th className="px-3 py-2.5">Work Hrs</th>
                          <th className="px-3 py-2.5">Non-Work</th>
                          <th className="px-3 py-2.5">In / Out / Miss</th>
                          <th className="px-3 py-2.5">Rej / Blk</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-200">
                        {summary.employeeSummaries.map((emp) => (
                          <tr key={emp.employeeUserId}>
                            <td className="px-3 py-2.5 font-semibold text-slate-900">
                              {emp.employeeName}
                            </td>
                            <td className="px-3 py-2.5">{emp.totalCalls}</td>
                            <td className="px-3 py-2.5">{emp.connectedCalls}</td>
                            <td className="px-3 py-2.5 font-mono">
                              {formatDuration(emp.totalDurationSeconds)}
                            </td>
                            <td className="px-3 py-2.5 font-mono">
                              {formatDuration(emp.avgConnectedDurationSeconds)}
                            </td>
                            <td className="px-3 py-2.5">{emp.neverAttendedCount}</td>
                            <td className="px-3 py-2.5">{emp.notPickedUpByClientCount}</td>
                            <td className="px-3 py-2.5">{emp.uniqueClients}</td>
                            <td className="px-3 py-2.5">{emp.workingHoursCalls}</td>
                            <td className="px-3 py-2.5">{emp.nonWorkingHoursCalls}</td>
                            <td className="px-3 py-2.5 text-slate-600">
                              {emp.incomingCalls} / {emp.outgoingCalls} / {emp.missedCalls}
                            </td>
                            <td className="px-3 py-2.5 text-slate-600">
                              {emp.rejectedCalls} / {emp.blockedCalls}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  )}
                </section>
              </div>
            )}

            {activeTab === "ANALYSIS" && summary && (() => {
              const maxDayCalls = Math.max(
                1,
                ...summary.dayWiseBreakdown.map((d) => d.totalCalls),
              );
              const maxHourCalls = Math.max(
                1,
                ...summary.hourlyBreakdown.map((h) => h.totalCalls),
              );
              return (
                <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
                  <section className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
                    <h2 className="text-sm font-semibold text-slate-900">
                      Daily Call Volume &amp; Connection Trend ({summary.timezone})
                    </h2>
                    {summary.dayWiseBreakdown.length === 0 ? (
                      <p className="mt-4 text-xs text-slate-500">
                        No day-wise call volume for the active filters.
                      </p>
                    ) : (
                      <>
                        <div className="mt-4 h-52 w-full">
                          <svg
                            viewBox={`0 0 ${Math.max(1, summary.dayWiseBreakdown.length) * 44} 160`}
                            className="h-full w-full"
                            role="img"
                            aria-label="Daily call volume bar chart"
                          >
                            {summary.dayWiseBreakdown.map((d, idx) => {
                              const totalHeight = Math.round((d.totalCalls / maxDayCalls) * 116);
                              const connHeight = Math.round((d.connectedCalls / maxDayCalls) * 116);
                              const x = idx * 44 + 8;
                              return (
                                <g key={d.date}>
                                  <rect
                                    x={x}
                                    y={128 - totalHeight}
                                    width={24}
                                    height={totalHeight}
                                    rx={4}
                                    className="fill-slate-300"
                                  >
                                    <title>{`${d.date}: ${d.totalCalls} calls (${d.connectedCalls} connected)`}</title>
                                  </rect>
                                  <rect
                                    x={x}
                                    y={128 - connHeight}
                                    width={24}
                                    height={connHeight}
                                    rx={4}
                                    className="fill-slate-900"
                                  />
                                  <text
                                    x={x + 12}
                                    y={146}
                                    textAnchor="middle"
                                    className="fill-slate-500 text-[9px]"
                                  >
                                    {d.date.slice(5)}
                                  </text>
                                </g>
                              );
                            })}
                          </svg>
                        </div>
                        <div className="mt-2 flex items-center gap-4 text-[11px] text-slate-600">
                          <span className="inline-flex items-center gap-1.5">
                            <span className="h-2.5 w-2.5 rounded-sm bg-slate-300" />
                            Total Calls
                          </span>
                          <span className="inline-flex items-center gap-1.5">
                            <span className="h-2.5 w-2.5 rounded-sm bg-slate-900" />
                            Connected Calls
                          </span>
                        </div>
                        <table className="sr-only">
                          <caption>Daily Call Breakdown</caption>
                          <thead>
                            <tr>
                              <th>Date</th>
                              <th>Total Calls</th>
                              <th>Connected Calls</th>
                            </tr>
                          </thead>
                          <tbody>
                            {summary.dayWiseBreakdown.map((d) => (
                              <tr key={d.date}>
                                <td>{d.date}</td>
                                <td>{d.totalCalls}</td>
                                <td>{d.connectedCalls}</td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </>
                    )}
                  </section>

                  <section className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
                    <h2 className="text-sm font-semibold text-slate-900">
                      Hourly Activity Distribution ({summary.timezone})
                    </h2>
                    {summary.hourlyBreakdown.length === 0 ? (
                      <p className="mt-4 text-xs text-slate-500">
                        No hourly call distribution for the active filters.
                      </p>
                    ) : (
                      <>
                        <div className="mt-4 h-52 w-full">
                          <svg
                            viewBox={`0 0 ${Math.max(1, summary.hourlyBreakdown.length) * 28} 160`}
                            className="h-full w-full"
                            role="img"
                            aria-label="Hourly call activity bar chart"
                          >
                            {summary.hourlyBreakdown.map((h, idx) => {
                              const height = Math.round((h.totalCalls / maxHourCalls) * 116);
                              const x = idx * 28 + 4;
                              return (
                                <g key={h.hour}>
                                  <rect
                                    x={x}
                                    y={128 - height}
                                    width={18}
                                    height={height}
                                    rx={3}
                                    className="fill-indigo-600"
                                  >
                                    <title>{`${h.hourLabel}: ${h.totalCalls} calls (${h.connectedCalls} connected)`}</title>
                                  </rect>
                                  {idx % 2 === 0 && (
                                    <text
                                      x={x + 9}
                                      y={146}
                                      textAnchor="middle"
                                      className="fill-slate-500 text-[9px]"
                                    >
                                      {String(h.hour).padStart(2, "0")}
                                    </text>
                                  )}
                                </g>
                              );
                            })}
                          </svg>
                        </div>
                        <p className="mt-2 text-[11px] text-slate-500">
                          Hover any bar to inspect exact call counts for that hour window.
                        </p>
                        <table className="sr-only">
                          <caption>Hourly Call Breakdown</caption>
                          <thead>
                            <tr>
                              <th>Hour</th>
                              <th>Total Calls</th>
                              <th>Connected</th>
                            </tr>
                          </thead>
                          <tbody>
                            {summary.hourlyBreakdown.map((h) => (
                              <tr key={h.hour}>
                                <td>{h.hourLabel}</td>
                                <td>{h.totalCalls}</td>
                                <td>{h.connectedCalls}</td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </>
                    )}
                  </section>
                </div>
              );
            })()}

            {activeTab === "CALL_HISTORY" && history && (
              <section className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
                {history.items.length === 0 ? (
                  <p className="p-6 text-xs text-slate-500">
                    No calls match your selected filters.
                  </p>
                ) : (
                  <>
                    <table className="w-full text-left text-xs">
                      <thead className="border-b border-slate-200 bg-slate-50 uppercase text-slate-600">
                        <tr>
                          <th className="px-3 py-2.5">Date ({history.timezone})</th>
                          <th className="px-3 py-2.5">Type</th>
                          <th className="px-3 py-2.5">Phone</th>
                          <th className="px-3 py-2.5">Contact</th>
                          <th className="px-3 py-2.5">Employee</th>
                          <th className="px-3 py-2.5">Duration</th>
                          <th className="px-3 py-2.5">Shift Window</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-200">
                        {history.items.map((row) => (
                          <tr key={row.id}>
                            <td className="px-3 py-2.5 text-slate-700">
                              {formatInOrgTimezone(row.eventTimestamp, history.timezone)}
                            </td>
                            <td className="px-3 py-2.5 font-medium text-slate-900">
                              {row.callType}
                            </td>
                            <td className="px-3 py-2.5 font-mono text-slate-800">
                              {row.phoneNumber}
                            </td>
                            <td className="px-3 py-2.5 text-slate-700">
                              {row.contactName ?? "—"}
                            </td>
                            <td className="px-3 py-2.5 text-slate-700">{row.employeeName}</td>
                            <td className="px-3 py-2.5 font-mono">
                              {formatDuration(row.durationSeconds)}
                            </td>
                            <td className="px-3 py-2.5">
                              {row.insideWorkingHours ? "Working Hours" : "Non-Working"}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                    <div className="flex items-center justify-between border-t border-slate-200 px-4 py-3 text-xs text-slate-600">
                      <span>
                        Page {history.page + 1} of {Math.max(1, history.totalPages)} ({history.totalElements} calls)
                      </span>
                      <div className="flex gap-2">
                        <button
                          type="button"
                          disabled={historyPage === 0}
                          onClick={() => setHistoryPage((p) => Math.max(0, p - 1))}
                          className="rounded border border-slate-300 px-2.5 py-1 disabled:opacity-40"
                        >
                          Previous
                        </button>
                        <button
                          type="button"
                          disabled={historyPage + 1 >= history.totalPages}
                          onClick={() => setHistoryPage((p) => p + 1)}
                          className="rounded border border-slate-300 px-2.5 py-1 disabled:opacity-40"
                        >
                          Next
                        </button>
                      </div>
                    </div>
                  </>
                )}
              </section>
            )}

            {activeTab === "DAY_WISE" && summary && (
              <section className="overflow-x-auto rounded-xl border border-slate-200 bg-white p-4 shadow-sm text-xs">
                {summary.dayWiseBreakdown.length === 0 ? (
                  <p className="text-slate-500">No day-wise call data matches active filters.</p>
                ) : (
                  <table className="w-full text-left">
                    <thead className="border-b border-slate-200 text-slate-600 uppercase">
                      <tr>
                        <th className="py-2">Date ({summary.timezone})</th>
                        <th className="py-2">Total Calls</th>
                        <th className="py-2">Connected</th>
                        <th className="py-2">Total Duration</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {summary.dayWiseBreakdown.map((d) => (
                        <tr key={d.date}>
                          <td className="py-2 font-medium text-slate-900">{d.date}</td>
                          <td className="py-2">{d.totalCalls}</td>
                          <td className="py-2">{d.connectedCalls}</td>
                          <td className="py-2 font-mono">{formatDuration(d.totalDurationSeconds)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                )}
              </section>
            )}

            {activeTab === "HOURLY" && summary && (
              <section className="overflow-x-auto rounded-xl border border-slate-200 bg-white p-4 shadow-sm text-xs">
                {summary.hourlyBreakdown.length === 0 ? (
                  <p className="text-slate-500">No hourly call activity matches active filters.</p>
                ) : (
                  <table className="w-full text-left">
                    <thead className="border-b border-slate-200 text-slate-600 uppercase">
                      <tr>
                        <th className="py-2">Hour ({summary.timezone})</th>
                        <th className="py-2">Total Calls</th>
                        <th className="py-2">Connected</th>
                        <th className="py-2">Total Duration</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {summary.hourlyBreakdown.map((h) => (
                        <tr key={h.hour}>
                          <td className="py-2 font-mono text-slate-900">{h.hourLabel}</td>
                          <td className="py-2">{h.totalCalls}</td>
                          <td className="py-2">{h.connectedCalls}</td>
                          <td className="py-2 font-mono">{formatDuration(h.totalDurationSeconds)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                )}
              </section>
            )}

            {activeTab === "MONTHLY" && summary && (
              <section className="overflow-x-auto rounded-xl border border-slate-200 bg-white p-4 shadow-sm text-xs">
                {summary.monthlyBreakdown.length === 0 ? (
                  <p className="text-slate-500">No monthly breakdown matches active filters.</p>
                ) : (
                  <table className="w-full text-left">
                    <thead className="border-b border-slate-200 text-slate-600 uppercase">
                      <tr>
                        <th className="py-2">Month</th>
                        <th className="py-2">Total Calls</th>
                        <th className="py-2">Connected</th>
                        <th className="py-2">Unique Clients</th>
                        <th className="py-2">Total Duration</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {summary.monthlyBreakdown.map((m) => (
                        <tr key={m.month}>
                          <td className="py-2 font-medium text-slate-900">{m.month}</td>
                          <td className="py-2">{m.totalCalls}</td>
                          <td className="py-2">{m.connectedCalls}</td>
                          <td className="py-2">{m.uniqueClients}</td>
                          <td className="py-2 font-mono">{formatDuration(m.totalDurationSeconds)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                )}
              </section>
            )}

            {(activeTab === "NEVER_ATTENDED" || activeTab === "NOT_PICKED_UP") && summary && (
              <section className="overflow-x-auto rounded-xl border border-slate-200 bg-white p-4 shadow-sm text-xs">
                {(() => {
                  const list =
                    activeTab === "NEVER_ATTENDED"
                      ? summary.neverAttendedCalls
                      : summary.notPickedUpCalls;
                  if (list.length === 0) {
                    return <p className="text-slate-500">No calls in this category for active filters.</p>;
                  }
                  return (
                    <table className="w-full text-left">
                      <thead className="border-b border-slate-200 text-slate-600 uppercase">
                        <tr>
                          <th className="py-2">Date</th>
                          <th className="py-2">Type</th>
                          <th className="py-2">Phone</th>
                          <th className="py-2">Contact</th>
                          <th className="py-2">Employee</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-100">
                        {list.map((c) => (
                          <tr key={c.callEventId}>
                            <td className="py-2">
                              {formatInOrgTimezone(c.eventTimestamp, summary.timezone)}
                            </td>
                            <td className="py-2">{c.callType}</td>
                            <td className="py-2 font-mono">{c.phoneNumber}</td>
                            <td className="py-2">{c.contactName ?? "—"}</td>
                            <td className="py-2">{c.employeeName}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  );
                })()}
              </section>
            )}

            {activeTab === "UNIQUE_CLIENTS" && summary && (
              <section className="overflow-x-auto rounded-xl border border-slate-200 bg-white p-4 shadow-sm text-xs">
                {summary.uniqueClientsList.length === 0 ? (
                  <p className="text-slate-500">No unique client calls match active filters.</p>
                ) : (
                  <table className="w-full text-left">
                    <thead className="border-b border-slate-200 text-slate-600 uppercase">
                      <tr>
                        <th className="py-2">Client</th>
                        <th className="py-2">Phone</th>
                        <th className="py-2">Total Calls</th>
                        <th className="py-2">Connected</th>
                        <th className="py-2">Total Duration</th>
                        <th className="py-2">Last Call</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {summary.uniqueClientsList.map((uc) => (
                        <tr key={uc.clientKey}>
                          <td className="py-2 font-medium text-slate-900">{uc.displayName}</td>
                          <td className="py-2 font-mono">{uc.phoneNumber}</td>
                          <td className="py-2">{uc.totalCalls}</td>
                          <td className="py-2">{uc.connectedCalls}</td>
                          <td className="py-2 font-mono">{formatDuration(uc.totalDurationSeconds)}</td>
                          <td className="py-2">{formatInOrgTimezone(uc.lastCallAt, summary.timezone)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                )}
              </section>
            )}

            {activeTab === "EXCLUDED_NUMBERS" && (
              <section className="space-y-4 rounded-xl border border-slate-200 bg-white p-5 shadow-sm text-xs">
                <div>
                  <h2 className="flex items-center gap-2 text-sm font-semibold text-slate-900">
                    <Ban className="h-4 w-4" aria-hidden="true" />
                    <span>Excluded Phone Numbers (Reports Only)</span>
                  </h2>
                  <p className="mt-1 text-slate-600">
                    Excluded numbers are omitted from Reports and Report Exports only. Records remain visible in Call Logs and Contacts per organization policy.
                  </p>
                </div>

                {canManageExcluded && (
                  <form onSubmit={(e) => void handleAddExcluded(e)} className="flex flex-wrap gap-2">
                    <input
                      id="excl-phone"
                      name="exclPhone"
                      type="text"
                      required
                      placeholder="Phone number (e.g. +919811100099)"
                      value={newExclPhone}
                      onChange={(e) => setNewExclPhone(e.target.value)}
                      className="rounded-lg border border-slate-300 px-3 py-1.5 text-slate-900"
                    />
                    <input
                      id="excl-reason"
                      name="exclReason"
                      type="text"
                      placeholder="Reason (optional, e.g. Internal HR)"
                      value={newExclReason}
                      onChange={(e) => setNewExclReason(e.target.value)}
                      className="flex-1 rounded-lg border border-slate-300 px-3 py-1.5 text-slate-900"
                    />
                    <button
                      type="submit"
                      className="rounded-lg bg-slate-900 px-3 py-1.5 font-medium text-white"
                    >
                      Add Exclusion
                    </button>
                  </form>
                )}

                {excludedList.length === 0 ? (
                  <p className="text-slate-500">No excluded phone numbers configured.</p>
                ) : (
                  <ul className="divide-y divide-slate-200 rounded-lg border border-slate-200">
                    {excludedList.map((item) => (
                      <li
                        key={item.id}
                        className="flex items-center justify-between gap-2 px-3 py-2.5"
                      >
                        <div>
                          <span className="font-mono font-semibold text-slate-900">
                            {item.phoneOriginal}
                          </span>
                          {item.phoneNormalized && (
                            <span className="ml-2 font-mono text-slate-500">
                              ({item.phoneNormalized})
                            </span>
                          )}
                          {item.reason && (
                            <span className="ml-2 text-slate-600">• {item.reason}</span>
                          )}
                        </div>
                        {canManageExcluded && (
                          <button
                            type="button"
                            onClick={() => setPendingExclusionDelete(item)}
                            className="inline-flex items-center gap-1 rounded border border-red-200 px-2 py-1 text-red-700 hover:bg-red-50"
                          >
                            <Trash2 className="h-3 w-3" aria-hidden="true" />
                            <span>Remove</span>
                          </button>
                        )}
                      </li>
                    ))}
                  </ul>
                )}
              </section>
            )}

            {/* Async Export Jobs Panel */}
            {canExport && (
              <section className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm text-xs">
                <div className="flex items-center justify-between">
                  <h2 className="text-sm font-semibold text-slate-900">
                    Asynchronous Export Jobs ({exportJobs.length})
                  </h2>
                  <button
                    type="button"
                    onClick={() => void handleRefreshAndProcessJobs()}
                    className="inline-flex items-center gap-1 rounded-lg border border-slate-300 px-2.5 py-1 font-medium text-slate-700 hover:bg-slate-50"
                  >
                    <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
                    <span>Refresh / Process Queue</span>
                  </button>
                </div>

                {exportJobs.length === 0 ? (
                  <p className="mt-2 text-slate-500">
                    Exports above 1,000 rows (or queued manually) appear here with expiring download links.
                  </p>
                ) : (
                  <ul className="mt-3 divide-y divide-slate-200">
                    {exportJobs.map((job) => (
                      <li
                        key={job.id}
                        className="flex flex-wrap items-center justify-between gap-2 py-2.5"
                      >
                        <div>
                          <span className="font-semibold text-slate-900">
                            {job.exportType} ({job.format})
                          </span>{" "}
                          <span className="rounded bg-slate-100 px-2 py-0.5 font-mono text-[11px] text-slate-800">
                            {job.status}
                          </span>{" "}
                          <span className="text-slate-600">
                            • {job.rowCount} rows • Created {formatInOrgTimezone(job.createdAt, orgTimezone)}
                          </span>
                          {job.expiresAt && (
                            <span className="text-slate-500">
                              {" "}
                              • Expires {formatInOrgTimezone(job.expiresAt, orgTimezone)}
                            </span>
                          )}
                          {job.errorMessage && (
                            <p className="mt-1 text-red-700">{job.errorMessage}</p>
                          )}
                        </div>
                        {job.status === "COMPLETED" && (
                          <button
                            type="button"
                            onClick={() => void handleDownloadJob(job.id)}
                            className="inline-flex items-center gap-1 rounded-lg bg-slate-900 px-3 py-1 font-medium text-white"
                          >
                            <Download className="h-3.5 w-3.5" aria-hidden="true" />
                            <span>Download</span>
                          </button>
                        )}
                      </li>
                    ))}
                  </ul>
                )}
              </section>
            )}
          </>
        )}
      </div>
      <ConfirmActionModal
        open={Boolean(pendingExclusionDelete)}
        title="Remove Excluded Number"
        description={
          pendingExclusionDelete
            ? `Remove ${pendingExclusionDelete.phoneOriginal} from report exclusions? Future reports and exports will include calls to this number.`
            : ""
        }
        confirmLabel="Remove Exclusion"
        busy={removingExclusion}
        onConfirm={() => void handleConfirmRemoveExcluded()}
        onCancel={() => setPendingExclusionDelete(null)}
      />
    </AppShell>
  );
}
