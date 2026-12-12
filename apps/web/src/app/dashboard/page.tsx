"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useMemo, useState } from "react";
import {
  ArrowRight,
  Award,
  CalendarClock,
  Handshake,
  PhoneCall,
  PhoneIncoming,
  RefreshCw,
  Smartphone,
  Timer,
} from "lucide-react";
import { AppShell } from "@/components/AppShell";
import { ErrorAlert, type ErrorAlertState, toErrorAlert } from "@/components/ErrorAlert";
import { HealthStatusCard } from "@/components/HealthStatusCard";
import {
  type CallLogItem,
  type DeviceView,
  type FollowUpView,
  type OpportunitiesPageResponse,
  type SummaryReportResponse,
  fetchCallEvents,
  fetchSummaryReport,
  listDevices,
  listFollowUps,
  listOpportunities,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";
import {
  addDaysYmd,
  formatCurrencyAmount,
  formatDuration,
  formatInOrgTimezone,
  getOrgTodayYmd,
} from "@/lib/format";

type DateRangePreset = "today" | "7d" | "30d";

const CALL_TYPE_COLORS: Record<string, string> = {
  INCOMING: "bg-sky-500",
  OUTGOING: "bg-emerald-500",
  MISSED: "bg-amber-500",
  REJECTED: "bg-rose-500",
  BLOCKED: "bg-slate-400",
  UNKNOWN: "bg-slate-300",
};

export default function DashboardPage() {
  const router = useRouter();
  const { user, accessToken, apiBaseUrl, hasCapability } = useAuth();
  const activeMembership = user?.memberships.find(
    (m) => m.organizationId === user.activeOrganizationId,
  );
  const timezone = activeMembership?.timezone ?? "Asia/Kolkata";
  const orgId = user?.activeOrganizationId ?? null;

  const canReadCalls = hasCapability("calls.read.own");
  const canReadReports = hasCapability("reports.read");
  const canManageDeals = hasCapability("opportunities.manage");
  const canManageFollowUps = hasCapability("followups.manage");
  const canReadDevices = hasCapability("devices.manage") || canReadCalls;
  const isBillingOnly =
    hasCapability("billing.manage") && !canReadCalls && !canReadReports;

  const [preset, setPreset] = useState<DateRangePreset>("7d");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<ErrorAlertState | null>(null);
  const [summary, setSummary] = useState<SummaryReportResponse | null>(null);
  const [opportunities, setOpportunities] = useState<OpportunitiesPageResponse | null>(null);
  const [pendingFollowUps, setPendingFollowUps] = useState<FollowUpView[]>([]);
  const [overdueFollowUpCount, setOverdueFollowUpCount] = useState(0);
  const [devices, setDevices] = useState<DeviceView[]>([]);
  const [recentCalls, setRecentCalls] = useState<CallLogItem[]>([]);
  const [showSystemHealth, setShowSystemHealth] = useState(false);

  useEffect(() => {
    if (isBillingOnly) {
      router.replace("/billing/subscription");
    }
  }, [isBillingOnly, router]);

  const dateWindow = useMemo(() => {
    const toDate = getOrgTodayYmd(timezone);
    const delta = preset === "today" ? 0 : preset === "7d" ? -6 : -29;
    return {
      fromDate: addDaysYmd(toDate, delta),
      toDate,
    };
  }, [preset, timezone]);

  const loadDashboard = useCallback(async () => {
    if (!accessToken || !orgId || isBillingOnly) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);

    const results = await Promise.allSettled([
      canReadReports
        ? fetchSummaryReport(apiBaseUrl, accessToken, orgId, {
            fromDate: dateWindow.fromDate,
            toDate: dateWindow.toDate,
            excludeNumbers: true,
          })
        : Promise.resolve(null),
      canManageDeals
        ? listOpportunities(apiBaseUrl, accessToken, orgId, {
            size: 5,
            sortBy: "lastActivityAt",
            sortDir: "desc",
          })
        : Promise.resolve(null),
      canManageFollowUps
        ? listFollowUps(apiBaseUrl, accessToken, orgId, {
            status: "PENDING",
            size: 4,
          })
        : Promise.resolve(null),
      canManageFollowUps
        ? listFollowUps(apiBaseUrl, accessToken, orgId, {
            status: "PENDING",
            overdueOnly: true,
            size: 1,
          })
        : Promise.resolve(null),
      canReadDevices ? listDevices(apiBaseUrl, accessToken, orgId) : Promise.resolve([]),
      canReadCalls
        ? fetchCallEvents(apiBaseUrl, accessToken, orgId, {
            size: 5,
            sortBy: "eventTimestamp",
            sortDir: "desc",
          })
        : Promise.resolve(null),
    ]);

    const firstRejected = results.find(
      (r): r is PromiseRejectedResult => r.status === "rejected",
    );
    if (firstRejected) {
      setError(toErrorAlert(firstRejected.reason, "Some dashboard widgets failed to load"));
    }

    if (results[0].status === "fulfilled" && results[0].value) {
      setSummary(results[0].value);
    }
    if (results[1].status === "fulfilled" && results[1].value) {
      setOpportunities(results[1].value);
    }
    if (results[2].status === "fulfilled" && results[2].value) {
      setPendingFollowUps(results[2].value.items);
    }
    if (results[3].status === "fulfilled" && results[3].value) {
      setOverdueFollowUpCount(results[3].value.totalElements);
    }
    if (results[4].status === "fulfilled" && results[4].value) {
      setDevices(results[4].value);
    }
    if (results[5].status === "fulfilled" && results[5].value) {
      setRecentCalls(results[5].value.items);
    }

    setLoading(false);
  }, [
    accessToken,
    apiBaseUrl,
    canManageDeals,
    canManageFollowUps,
    canReadCalls,
    canReadDevices,
    canReadReports,
    dateWindow.fromDate,
    dateWindow.toDate,
    isBillingOnly,
    orgId,
  ]);

  useEffect(() => {
    void loadDashboard();
  }, [loadDashboard]);

  if (isBillingOnly) {
    return (
      <AppShell>
        <div role="status" className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-600">
          Redirecting to Billing Workspace...
        </div>
      </AppShell>
    );
  }

  const maxDayCalls = Math.max(
    1,
    ...(summary?.dayWiseBreakdown.map((d) => d.totalCalls) ?? [1]),
  );

  const topPerformer =
    summary && summary.employeeSummaries.length > 0
      ? [...summary.employeeSummaries].sort(
          (a, b) =>
            b.connectedCalls - a.connectedCalls ||
            b.totalCalls - a.totalCalls,
        )[0]
      : null;

  const sortedLeaderboard = summary
    ? [...summary.employeeSummaries]
        .sort(
          (a, b) =>
            b.connectedCalls - a.connectedCalls ||
            b.totalDurationSeconds - a.totalDurationSeconds,
        )
        .slice(0, 6)
    : [];

  const connectRate =
    summary && summary.kpis.totalCalls > 0
      ? Math.round((summary.kpis.connectedCalls / summary.kpis.totalCalls) * 100)
      : 0;

  return (
    <AppShell>
      <div className="space-y-6">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-slate-900">
              {activeMembership?.organizationName ?? "CallOS"} Dashboard
            </h1>
            <p className="mt-1 text-sm text-slate-600">
              Live call performance, pipeline movement, follow-ups, and synced device status (
              {timezone}).
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <div className="inline-flex rounded-lg border border-slate-200 bg-white p-0.5 shadow-sm">
              {(
                [
                  ["today", "Today"],
                  ["7d", "Last 7 Days"],
                  ["30d", "Last 30 Days"],
                ] as const
              ).map(([value, label]) => (
                <button
                  key={value}
                  type="button"
                  onClick={() => setPreset(value)}
                  className={`rounded-md px-3 py-1.5 text-xs font-medium transition ${
                    preset === value
                      ? "bg-slate-900 text-white"
                      : "text-slate-600 hover:bg-slate-50 hover:text-slate-900"
                  }`}
                >
                  {label}
                </button>
              ))}
            </div>

            <button
              type="button"
              disabled={loading}
              onClick={() => void loadDashboard()}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-60"
            >
              <RefreshCw
                className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`}
                aria-hidden="true"
              />
              <span>Refresh</span>
            </button>
          </div>
        </div>

        <ErrorAlert error={error} onDismiss={() => setError(null)} />

        {!orgId ? (
          <section className="rounded-xl border border-amber-200 bg-amber-50 p-6">
            <h2 className="text-base font-semibold text-amber-950">
              No Active Organization Selected
            </h2>
            <p className="mt-1 text-sm text-amber-900">
              Create your organization or accept a team invitation to unlock workspace features.
            </p>
            <Link
              href="/onboarding"
              className="mt-4 inline-flex items-center gap-1 rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white hover:bg-slate-800"
            >
              Create Organization <ArrowRight className="h-4 w-4" aria-hidden="true" />
            </Link>
          </section>
        ) : (
          <>
            {/* Top KPI Cards */}
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
              <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
                <div className="flex items-center justify-between">
                  <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                    Total Calls ({dateWindow.fromDate} – {dateWindow.toDate})
                  </p>
                  <PhoneCall className="h-4 w-4 text-sky-600" aria-hidden="true" />
                </div>
                <p className="mt-2 text-3xl font-bold text-slate-900">
                  {summary ? summary.kpis.totalCalls : loading ? "—" : 0}
                </p>
                <p className="mt-1 text-xs text-slate-600">
                  {summary
                    ? `${summary.kpis.workingHoursCalls} working hrs · ${summary.kpis.nonWorkingHoursCalls} after hrs · ${summary.kpis.uniqueClients} unique clients`
                    : "Aggregated across active workspace scope"}
                </p>
              </div>

              <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
                <div className="flex items-center justify-between">
                  <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                    Connected &amp; Unanswered
                  </p>
                  <PhoneIncoming className="h-4 w-4 text-emerald-600" aria-hidden="true" />
                </div>
                <p className="mt-2 text-3xl font-bold text-slate-900">
                  {summary ? `${connectRate}%` : loading ? "—" : "0%"}
                  <span className="ml-2 text-sm font-medium text-slate-500">
                    ({summary?.kpis.connectedCalls ?? 0} connected)
                  </span>
                </p>
                <p className="mt-1 text-xs text-slate-600">
                  {summary
                    ? `${summary.kpis.neverAttendedCount} never attended · ${summary.kpis.notPickedUpByClientCount} client unanswered`
                    : "Connection efficiency"}
                </p>
              </div>

              <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
                <div className="flex items-center justify-between">
                  <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                    Total Talk Duration
                  </p>
                  <Timer className="h-4 w-4 text-indigo-600" aria-hidden="true" />
                </div>
                <p className="mt-2 text-3xl font-bold text-slate-900">
                  {summary ? formatDuration(summary.kpis.totalDurationSeconds) : "—"}
                </p>
                <p className="mt-1 text-xs text-slate-600">
                  Avg connected call:{" "}
                  {summary ? formatDuration(summary.kpis.avgConnectedDurationSeconds) : "—"}
                </p>
              </div>

              <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
                <div className="flex items-center justify-between">
                  <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                    {canManageDeals ? "Pipeline & Closed Won" : "Pending Follow-ups"}
                  </p>
                  {canManageDeals ? (
                    <Handshake className="h-4 w-4 text-amber-600" aria-hidden="true" />
                  ) : (
                    <CalendarClock className="h-4 w-4 text-amber-600" aria-hidden="true" />
                  )}
                </div>
                {canManageDeals && opportunities ? (
                  <>
                    <p className="mt-2 text-3xl font-bold text-slate-900">
                      {formatCurrencyAmount(
                        opportunities.summary.closedWonValue,
                        opportunities.summary.currency,
                      )}
                    </p>
                    <p className="mt-1 text-xs text-slate-600">
                      {opportunities.summary.openDeals} open ·{" "}
                      {opportunities.summary.closedWonDeals} won (
                      {opportunities.summary.conversionRatePercent.toFixed(1)}% win rate)
                    </p>
                  </>
                ) : (
                  <>
                    <p className="mt-2 text-3xl font-bold text-slate-900">
                      {pendingFollowUps.length}
                    </p>
                    <p className="mt-1 text-xs text-slate-600">
                      {overdueFollowUpCount} overdue follow-ups needing action
                    </p>
                  </>
                )}
              </div>
            </div>

            {/* Middle Row: Daily Call Performance SVG + Team Leaderboard */}
            <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
              <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm lg:col-span-2">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div>
                    <h2 className="text-base font-semibold text-slate-900">
                      Call Performance Insights
                    </h2>
                    <p className="text-xs text-slate-500">
                      Daily total vs. connected calls and call outcome mix
                    </p>
                  </div>
                  <Link
                    href="/reports"
                    className="inline-flex items-center gap-1 text-xs font-medium text-sky-700 hover:text-sky-900"
                  >
                    Open Full Reports <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
                  </Link>
                </div>

                {!summary || summary.dayWiseBreakdown.length === 0 ? (
                  <p className="mt-6 rounded-lg border border-dashed border-slate-200 p-6 text-center text-sm text-slate-500">
                    {loading
                      ? "Loading call activity metrics..."
                      : "No call events recorded in this date window yet."}
                  </p>
                ) : (
                  <div className="mt-5 space-y-5">
                    <div>
                      <div className="mb-2 flex items-center gap-4 text-xs text-slate-600">
                        <span className="inline-flex items-center gap-1.5">
                          <span className="h-2.5 w-2.5 rounded-sm bg-slate-300" /> Total Calls
                        </span>
                        <span className="inline-flex items-center gap-1.5">
                          <span className="h-2.5 w-2.5 rounded-sm bg-sky-600" /> Connected Calls
                        </span>
                      </div>
                      <svg
                        viewBox={`0 0 ${Math.max(360, summary.dayWiseBreakdown.length * 44)} 150`}
                        role="img"
                        aria-label="Daily call volume chart"
                        className="h-40 w-full"
                      >
                        {summary.dayWiseBreakdown.map((day, idx) => {
                          const slotWidth = Math.max(
                            28,
                            Math.floor(
                              Math.max(360, summary.dayWiseBreakdown.length * 44) /
                                summary.dayWiseBreakdown.length,
                            ),
                          );
                          const xBase = idx * slotWidth + 8;
                          const barWidth = Math.min(24, slotWidth - 14);
                          const totalH = Math.round((day.totalCalls / maxDayCalls) * 105);
                          const connH = Math.round((day.connectedCalls / maxDayCalls) * 105);
                          return (
                            <g key={day.date}>
                              <rect
                                x={xBase}
                                y={118 - totalH}
                                width={barWidth}
                                height={Math.max(2, totalH)}
                                rx={4}
                                fill="#cbd5e1"
                              />
                              <rect
                                x={xBase}
                                y={118 - connH}
                                width={barWidth}
                                height={Math.max(day.connectedCalls > 0 ? 2 : 0, connH)}
                                rx={4}
                                fill="#0284c7"
                              />
                              <text
                                x={xBase + barWidth / 2}
                                y={136}
                                textAnchor="middle"
                                fontSize="9"
                                fill="#64748b"
                              >
                                {day.date.slice(5)}
                              </text>
                              <title>
                                {`${day.date}: ${day.totalCalls} total, ${day.connectedCalls} connected`}
                              </title>
                            </g>
                          );
                        })}
                      </svg>
                    </div>

                    {summary.callTypeBreakdown.length > 0 && (
                      <div className="border-t border-slate-100 pt-4">
                        <p className="mb-2 text-xs font-semibold text-slate-700">
                          Call Outcome Breakdown
                        </p>
                        <div className="grid grid-cols-2 gap-3 sm:grid-cols-3">
                          {summary.callTypeBreakdown.map((row) => {
                            const pct =
                              summary.kpis.totalCalls > 0
                                ? Math.round((row.count / summary.kpis.totalCalls) * 100)
                                : 0;
                            return (
                              <div
                                key={row.callType}
                                className="rounded-lg border border-slate-100 bg-slate-50 p-2.5"
                              >
                                <div className="flex items-center justify-between text-xs">
                                  <span className="font-medium text-slate-700">{row.callType}</span>
                                  <span className="font-semibold text-slate-900">
                                    {row.count} ({pct}%)
                                  </span>
                                </div>
                                <div className="mt-1.5 h-1.5 w-full overflow-hidden rounded-full bg-slate-200">
                                  <div
                                    className={`h-full rounded-full ${
                                      CALL_TYPE_COLORS[row.callType] ?? "bg-slate-600"
                                    }`}
                                    style={{ width: `${pct}%` }}
                                  />
                                </div>
                              </div>
                            );
                          })}
                        </div>
                      </div>
                    )}
                  </div>
                )}
              </section>

              <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
                <div className="flex items-center justify-between">
                  <h2 className="text-base font-semibold text-slate-900">Team Leaderboard</h2>
                  <Award className="h-4 w-4 text-amber-500" aria-hidden="true" />
                </div>

                {topPerformer ? (
                  <div className="mt-4 rounded-xl border border-amber-200 bg-amber-50/70 p-4">
                    <p className="text-[11px] font-semibold uppercase tracking-wide text-amber-800">
                      Top Performer
                    </p>
                    <p className="mt-1 text-base font-bold text-slate-900">
                      {topPerformer.employeeName}
                    </p>
                    <p className="mt-1 text-xs text-slate-700">
                      {topPerformer.connectedCalls} connected of {topPerformer.totalCalls} calls ·{" "}
                      {formatDuration(topPerformer.totalDurationSeconds)} talk time
                    </p>
                  </div>
                ) : (
                  <p className="mt-4 text-xs text-slate-500">
                    No rep activity recorded for this range yet.
                  </p>
                )}

                <div className="mt-4 space-y-2.5">
                  {sortedLeaderboard.map((rep, idx) => (
                    <div
                      key={rep.employeeUserId}
                      className="flex items-center justify-between rounded-lg border border-slate-100 bg-slate-50 px-3 py-2 text-xs"
                    >
                      <div className="min-w-0">
                        <p className="truncate font-semibold text-slate-900">
                          {idx + 1}. {rep.employeeName}
                        </p>
                        <p className="text-slate-500">
                          {rep.uniqueClients} clients · {formatDuration(rep.totalDurationSeconds)}
                        </p>
                      </div>
                      <span className="shrink-0 rounded-full bg-white px-2 py-0.5 font-semibold text-slate-800 shadow-sm">
                        {rep.connectedCalls}/{rep.totalCalls}
                      </span>
                    </div>
                  ))}
                </div>
              </section>
            </div>

            {/* Bottom Row: Pipeline + Follow-ups + Devices/Recent Calls */}
            <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
              {canManageDeals && (
                <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
                  <div className="flex items-center justify-between">
                    <h2 className="text-base font-semibold text-slate-900">
                      Recent Opportunities
                    </h2>
                    <Link
                      href="/opportunities"
                      className="text-xs font-medium text-sky-700 hover:underline"
                    >
                      View all
                    </Link>
                  </div>

                  {opportunities && opportunities.items.length > 0 ? (
                    <ul className="mt-4 space-y-2.5">
                      {opportunities.items.slice(0, 4).map((deal) => (
                        <li
                          key={deal.id}
                          className="rounded-lg border border-slate-100 bg-slate-50 p-3 text-xs"
                        >
                          <div className="flex items-start justify-between gap-2">
                            <p className="font-semibold text-slate-900">{deal.title}</p>
                            <span
                              className={`shrink-0 rounded px-1.5 py-0.5 text-[10px] font-semibold ${
                                deal.status === "CLOSED_WON"
                                  ? "bg-emerald-100 text-emerald-800"
                                  : deal.status === "CLOSED_LOST"
                                    ? "bg-rose-100 text-rose-800"
                                    : "bg-sky-100 text-sky-800"
                              }`}
                            >
                              {deal.status}
                            </span>
                          </div>
                          <p className="mt-1 text-slate-600">
                            {deal.contactName} ·{" "}
                            <span className="font-semibold text-slate-900">
                              {formatCurrencyAmount(deal.amount, deal.currency)}
                            </span>
                          </p>
                        </li>
                      ))}
                    </ul>
                  ) : (
                    <p className="mt-4 text-xs text-slate-500">
                      No deals created yet. Convert active leads into opportunities from Contacts.
                    </p>
                  )}
                </section>
              )}

              {canManageFollowUps && (
                <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
                  <div className="flex items-center justify-between">
                    <div className="flex items-center gap-2">
                      <h2 className="text-base font-semibold text-slate-900">Follow-ups</h2>
                      {overdueFollowUpCount > 0 && (
                        <span className="rounded-full bg-rose-100 px-2 py-0.5 text-[10px] font-semibold text-rose-800">
                          {overdueFollowUpCount} Overdue
                        </span>
                      )}
                    </div>
                    <Link
                      href="/follow-ups"
                      className="text-xs font-medium text-sky-700 hover:underline"
                    >
                      Manage
                    </Link>
                  </div>

                  {pendingFollowUps.length > 0 ? (
                    <ul className="mt-4 space-y-2.5">
                      {pendingFollowUps.map((item) => (
                        <li
                          key={item.id}
                          className="rounded-lg border border-slate-100 bg-slate-50 p-3 text-xs"
                        >
                          <div className="flex items-start justify-between gap-2">
                            <p className="font-semibold text-slate-900">{item.title}</p>
                            {item.overdue && (
                              <span className="shrink-0 rounded bg-rose-100 px-1.5 py-0.5 text-[10px] font-semibold text-rose-800">
                                OVERDUE
                              </span>
                            )}
                          </div>
                          <p className="mt-1 text-slate-600">
                            {item.contactName ?? "Unlinked"} · Due{" "}
                            {formatInOrgTimezone(item.dueAt, timezone)}
                          </p>
                        </li>
                      ))}
                    </ul>
                  ) : (
                    <p className="mt-4 text-xs text-slate-500">
                      All scheduled follow-ups are caught up.
                    </p>
                  )}
                </section>
              )}

              <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
                <div className="flex items-center justify-between">
                  <h2 className="text-base font-semibold text-slate-900">
                    Devices &amp; Recent Calls
                  </h2>
                  <Link
                    href={canReadCalls ? "/calls" : "/org/devices"}
                    className="text-xs font-medium text-sky-700 hover:underline"
                  >
                    Call Logs
                  </Link>
                </div>

                <div className="mt-4 space-y-2">
                  {devices.slice(0, 2).map((d) => (
                    <div
                      key={d.id}
                      className="flex items-center justify-between rounded-lg border border-slate-100 bg-slate-50 px-3 py-2 text-xs"
                    >
                      <div className="flex items-center gap-2">
                        <Smartphone className="h-3.5 w-3.5 text-slate-500" aria-hidden="true" />
                        <span className="font-medium text-slate-800">
                          {d.model || d.appDeviceId}
                        </span>
                      </div>
                      <span
                        className={`rounded px-1.5 py-0.5 text-[10px] font-semibold ${
                          d.status === "ACTIVE"
                            ? "bg-emerald-100 text-emerald-800"
                            : "bg-slate-200 text-slate-700"
                        }`}
                      >
                        {d.status}
                      </span>
                    </div>
                  ))}
                </div>

                {recentCalls.length > 0 ? (
                  <ul className="mt-3 space-y-2">
                    {recentCalls.slice(0, 4).map((call) => (
                      <li
                        key={call.id}
                        className="flex items-center justify-between border-b border-slate-100 pb-2 text-xs last:border-b-0 last:pb-0"
                      >
                        <div className="min-w-0">
                          <p className="truncate font-medium text-slate-900">
                            {call.contactName ?? call.phoneNumber}
                          </p>
                          <p className="text-slate-500">
                            {call.callType} · {call.employeeName} ·{" "}
                            {formatDuration(call.durationSeconds)}
                          </p>
                        </div>
                        <span className="shrink-0 text-[11px] text-slate-500">
                          {formatInOrgTimezone(call.eventTimestamp, timezone)}
                        </span>
                      </li>
                    ))}
                  </ul>
                ) : (
                  <p className="mt-3 text-xs text-slate-500">No recent call events found.</p>
                )}
              </section>
            </div>

            <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white px-5 py-3 shadow-sm">
              <p className="text-xs text-slate-600">
                Organization code{" "}
                <span className="font-mono font-semibold text-slate-900">
                  {activeMembership?.organizationCode}
                </span>{" "}
                · Active role{" "}
                <span className="font-semibold text-slate-900">{user?.activeRole ?? "N/A"}</span>
              </p>
              <button
                type="button"
                onClick={() => setShowSystemHealth((prev) => !prev)}
                className="text-xs font-medium text-slate-700 underline hover:text-slate-900"
              >
                {showSystemHealth ? "Hide Platform Connectivity" : "Check Platform Connectivity"}
              </button>
            </div>

            {showSystemHealth && <HealthStatusCard apiBaseUrl={apiBaseUrl} />}
          </>
        )}
      </div>
    </AppShell>
  );
}
