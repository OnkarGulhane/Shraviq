"use client";

import { useCallback, useEffect, useState } from "react";
import { Briefcase, History, Plus, RotateCcw, X } from "lucide-react";
import { AppShell } from "@/components/AppShell";
import {
  ApiClientError,
  type ContactSummaryView,
  type MemberView,
  type OpportunitiesPageResponse,
  type OpportunityDetailView,
  type OpportunityListItem,
  type OpportunityStatus,
  closeOpportunity,
  createOpportunity,
  getOpportunityDetail,
  listContacts,
  listMembers,
  listOpportunities,
  reopenOpportunity,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";
import {
  formatCurrencyAmount,
  formatDuration,
  formatInOrgTimezone,
} from "@/lib/format";

export default function OpportunitiesPage() {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const activeMembership = user?.memberships.find((m) => m.organizationId === orgId);
  const orgTimezone = activeMembership?.timezone ?? "Asia/Kolkata";

  const canManageDeals = hasCapability("opportunities.manage");
  const canFilterByOwner =
    hasCapability("calls.read.organization") || hasCapability("calls.read.team");

  const [data, setData] = useState<OpportunitiesPageResponse | null>(null);
  const [contacts, setContacts] = useState<ContactSummaryView[]>([]);
  const [members, setMembers] = useState<MemberView[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  const [ownerFilter, setOwnerFilter] = useState("");
  const [statusFilter, setStatusFilter] = useState<OpportunityStatus | "">("");
  const [dateBasis, setDateBasis] = useState("lastActivityAt");
  const [fromDate, setFromDate] = useState("");
  const [toDate, setToDate] = useState("");
  const [searchInput, setSearchInput] = useState("");
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(0);

  // Create form
  const [showCreate, setShowCreate] = useState(false);
  const [contactId, setContactId] = useState("");
  const [title, setTitle] = useState("");
  const [amount, setAmount] = useState("50000");
  const [currency, setCurrency] = useState("INR");
  const [expectedCloseDate, setExpectedCloseDate] = useState("");
  const [notes, setNotes] = useState("");
  const [creating, setCreating] = useState(false);

  // Close / Reopen & History Drawer
  const [closingTarget, setClosingTarget] = useState<OpportunityListItem | null>(null);
  const [closeOutcome, setCloseOutcome] = useState<"CLOSED_WON" | "CLOSED_LOST">(
    "CLOSED_WON",
  );
  const [closeReason, setCloseReason] = useState("");
  const [reopeningTarget, setReopeningTarget] = useState<OpportunityListItem | null>(null);
  const [reopenReason, setReopenReason] = useState("");
  const [detail, setDetail] = useState<OpportunityDetailView | null>(null);

  const loadData = useCallback(async () => {
    if (!accessToken || !orgId || !canManageDeals) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const [oppRes, contactsRes, memberRes] = await Promise.all([
        listOpportunities(apiBaseUrl, accessToken, orgId, {
          ownerUserId: ownerFilter || undefined,
          status: statusFilter,
          dateBasis,
          from: fromDate ? new Date(`${fromDate}T00:00:00Z`).toISOString() : undefined,
          to: toDate ? new Date(`${toDate}T23:59:59Z`).toISOString() : undefined,
          search: search || undefined,
          page,
          size: 20,
        }),
        hasCapability("contacts.manage")
          ? listContacts(apiBaseUrl, accessToken, orgId, { size: 50 }).catch(() => ({
              items: [],
            }))
          : Promise.resolve({ items: [] }),
        hasCapability("members.manage") || canFilterByOwner
          ? listMembers(apiBaseUrl, accessToken, orgId).catch(() => [])
          : Promise.resolve([]),
      ]);
      setData(oppRes);
      setContacts(contactsRes.items);
      setMembers(memberRes.filter((m) => m.status === "ACTIVE"));
      setCurrency(oppRes.summary.currency || "INR");
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to load opportunities",
      );
    } finally {
      setLoading(false);
    }
  }, [
    accessToken,
    apiBaseUrl,
    canFilterByOwner,
    canManageDeals,
    dateBasis,
    fromDate,
    hasCapability,
    orgId,
    ownerFilter,
    page,
    search,
    statusFilter,
    toDate,
  ]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const handleCreate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !contactId) return;
    setCreating(true);
    setError(null);
    setFeedback(null);
    try {
      const created = await createOpportunity(apiBaseUrl, accessToken, orgId, {
        contactId,
        title: title.trim(),
        amount: Number(amount || 0),
        currency: currency.trim().toUpperCase(),
        expectedCloseDate: expectedCloseDate || undefined,
        notes: notes.trim() || undefined,
      });
      setShowCreate(false);
      setTitle("");
      setNotes("");
      setDetail(created);
      setFeedback(`Opportunity "${created.title}" created.`);
      await loadData();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to create opportunity",
      );
    } finally {
      setCreating(false);
    }
  };

  const handleCloseSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !closingTarget) return;
    setError(null);
    setFeedback(null);
    try {
      const updated = await closeOpportunity(
        apiBaseUrl,
        accessToken,
        orgId,
        closingTarget.id,
        {
          outcome: closeOutcome,
          closeReason: closeReason.trim(),
        },
      );
      setClosingTarget(null);
      setCloseReason("");
      setDetail(updated);
      setFeedback(`Deal "${updated.title}" closed as ${updated.status}.`);
      await loadData();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to close opportunity",
      );
    }
  };

  const handleReopenSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !reopeningTarget) return;
    setError(null);
    setFeedback(null);
    try {
      const updated = await reopenOpportunity(
        apiBaseUrl,
        accessToken,
        orgId,
        reopeningTarget.id,
        { reason: reopenReason.trim() },
      );
      setReopeningTarget(null);
      setReopenReason("");
      setDetail(updated);
      setFeedback(`Deal "${updated.title}" reopened with prior closure history preserved.`);
      await loadData();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to reopen opportunity",
      );
    }
  };

  const openHistory = async (id: string) => {
    if (!accessToken || !orgId) return;
    setError(null);
    try {
      const d = await getOpportunityDetail(apiBaseUrl, accessToken, orgId, id);
      setDetail(d);
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to load deal history",
      );
    }
  };

  if (!loading && !canManageDeals) {
    return (
      <AppShell>
        <div
          role="alert"
          className="rounded-xl border border-amber-300 bg-amber-50 p-6 text-sm text-amber-950"
        >
          <strong>Permission Denied:</strong> Your role does not include Opportunities access.
        </div>
      </AppShell>
    );
  }

  const summary = data?.summary;
  const distributionTotal = Math.max(1, summary?.totalDeals ?? 0);

  return (
    <AppShell>
      <div className="space-y-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h1 className="text-2xl font-bold text-slate-900">
              Opportunities &amp; Deals
            </h1>
            <p className="mt-1 text-xs text-slate-600">
              Pipeline tracking with explicit date basis (<strong>{data?.dateBasis ?? dateBasis}</strong>) and preserved closure history ({orgTimezone})
              {data?.phoneMaskingApplied && " • Phone masking enabled for your role"}
            </p>
          </div>
          <button
            type="button"
            onClick={() => setShowCreate((v) => !v)}
            className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800"
          >
            <Plus className="h-3.5 w-3.5" aria-hidden="true" />
            <span>New Opportunity</span>
          </button>
        </div>

        {feedback && (
          <div
            role="status"
            className="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-2 text-xs text-emerald-900"
          >
            {feedback}
          </div>
        )}

        {error && (
          <div
            role="alert"
            className="rounded-lg border border-red-200 bg-red-50 px-4 py-2 text-xs text-red-900"
          >
            {error}
          </div>
        )}

        {/* KPI Cards */}
        {summary && (
          <section className="grid grid-cols-2 gap-3 sm:grid-cols-5">
            <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
              <p className="text-xs text-slate-500">Total Clients</p>
              <p className="mt-1 text-xl font-bold text-slate-900">
                {summary.totalClients}
              </p>
            </div>
            <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
              <p className="text-xs text-slate-500">Open Deals</p>
              <p className="mt-1 text-xl font-bold text-slate-900">
                {summary.openDeals}
              </p>
            </div>
            <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
              <p className="text-xs text-slate-500">Closed Deals (Won / Lost)</p>
              <p className="mt-1 text-xl font-bold text-slate-900">
                {summary.closedDeals}{" "}
                <span className="text-xs font-normal text-slate-600">
                  ({summary.closedWonDeals}W / {summary.closedLostDeals}L)
                </span>
              </p>
            </div>
            <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
              <p className="text-xs text-slate-500">Reopened Deals</p>
              <p className="mt-1 text-xl font-bold text-slate-900">
                {summary.reopenedDeals}
              </p>
            </div>
            <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
              <p className="text-xs text-slate-500">
                Won Value ({summary.conversionRatePercent}% conv.)
              </p>
              <p className="mt-1 text-xl font-bold text-emerald-700">
                {formatCurrencyAmount(summary.closedWonValue, summary.currency)}
              </p>
            </div>
          </section>
        )}

        {/* Accessible Status Distribution Bar */}
        {summary && (
          <section
            aria-label="Deal status distribution"
            className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm"
          >
            <h2 className="text-xs font-semibold uppercase tracking-wider text-slate-600">
              Deal Status Distribution ({summary.totalDeals} total • Pipeline{" "}
              {formatCurrencyAmount(summary.totalPipelineValue, summary.currency)})
            </h2>
            <div className="mt-3 grid grid-cols-1 gap-2 sm:grid-cols-4 text-xs">
              {[
                { label: "Open", count: summary.openDeals, bar: "bg-sky-600" },
                { label: "Closed Won", count: summary.closedWonDeals, bar: "bg-emerald-600" },
                { label: "Closed Lost", count: summary.closedLostDeals, bar: "bg-red-600" },
                { label: "Reopened", count: summary.reopenedDeals, bar: "bg-amber-500" },
              ].map((row) => (
                <div key={row.label} className="space-y-1">
                  <div className="flex justify-between">
                    <span className="font-medium text-slate-700">{row.label}</span>
                    <span className="font-mono text-slate-600">{row.count}</span>
                  </div>
                  <div className="h-2 w-full overflow-hidden rounded-full bg-slate-100">
                    <div
                      className={`h-full ${row.bar}`}
                      style={{
                        width: `${Math.round((row.count / distributionTotal) * 100)}%`,
                      }}
                    />
                  </div>
                </div>
              ))}
            </div>
          </section>
        )}

        {showCreate && (
          <section className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
            <h2 className="text-sm font-semibold text-slate-900">
              Create Opportunity
            </h2>
            <form
              onSubmit={(e) => void handleCreate(e)}
              className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-3"
            >
              <select
                required
                aria-label="Opportunity contact"
                value={contactId}
                onChange={(e) => setContactId(e.target.value)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs text-slate-900"
              >
                <option value="">Select contact *</option>
                {contacts.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.fullName} {c.primaryPhone ? `(${c.primaryPhone})` : ""}
                  </option>
                ))}
              </select>
              <input
                type="text"
                required
                placeholder="Opportunity title *"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
              />
              <div className="flex gap-2">
                <input
                  type="number"
                  step="0.01"
                  min="0"
                  placeholder="Amount"
                  value={amount}
                  onChange={(e) => setAmount(e.target.value)}
                  className="w-full rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
                />
                <input
                  type="text"
                  maxLength={3}
                  aria-label="Currency"
                  value={currency}
                  onChange={(e) => setCurrency(e.target.value)}
                  className="w-20 rounded-lg border border-slate-300 px-2.5 py-2 text-xs uppercase text-slate-900"
                />
              </div>
              <input
                type="date"
                aria-label="Expected close date"
                value={expectedCloseDate}
                onChange={(e) => setExpectedCloseDate(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
              />
              <input
                type="text"
                placeholder="Deal notes"
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
              />
              <button
                type="submit"
                disabled={creating}
                className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-60"
              >
                {creating ? "Creating..." : "Create Deal"}
              </button>
            </form>
          </section>
        )}

        {/* Filters */}
        <section className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-6">
            <form
              onSubmit={(e) => {
                e.preventDefault();
                setSearch(searchInput.trim());
                setPage(0);
              }}
              className="flex gap-2 sm:col-span-2"
            >
              <input
                type="text"
                aria-label="Search deals"
                placeholder="Search deal title, client, phone..."
                value={searchInput}
                onChange={(e) => setSearchInput(e.target.value)}
                className="w-full rounded-lg border border-slate-300 px-3 py-1.5 text-xs text-slate-900"
              />
              <button
                type="submit"
                className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white"
              >
                Go
              </button>
            </form>

            <select
              aria-label="Deal status filter"
              value={statusFilter}
              onChange={(e) => {
                setStatusFilter(e.target.value as OpportunityStatus | "");
                setPage(0);
              }}
              className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
            >
              <option value="">All Statuses</option>
              <option value="OPEN">Open</option>
              <option value="CLOSED_WON">Closed Won</option>
              <option value="CLOSED_LOST">Closed Lost</option>
              <option value="REOPENED">Reopened</option>
            </select>

            <select
              aria-label="Date basis"
              value={dateBasis}
              onChange={(e) => {
                setDateBasis(e.target.value);
                setPage(0);
              }}
              className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
            >
              <option value="lastActivityAt">Basis: Last Activity</option>
              <option value="createdAt">Basis: Created Date</option>
              <option value="actualCloseAt">Basis: Close Date</option>
            </select>

            <input
              type="date"
              aria-label="From date"
              value={fromDate}
              onChange={(e) => {
                setFromDate(e.target.value);
                setPage(0);
              }}
              className="rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs text-slate-900"
            />

            <input
              type="date"
              aria-label="To date"
              value={toDate}
              onChange={(e) => {
                setToDate(e.target.value);
                setPage(0);
              }}
              className="rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs text-slate-900"
            />
          </div>
          {canFilterByOwner && members.length > 0 && (
            <div className="mt-3">
              <select
                aria-label="Owner filter"
                value={ownerFilter}
                onChange={(e) => {
                  setOwnerFilter(e.target.value);
                  setPage(0);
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
            </div>
          )}
        </section>

        {/* Close / Reopen Inline Modals */}
        {closingTarget && (
          <section className="rounded-xl border border-indigo-300 bg-indigo-50 p-4 shadow-sm">
            <h2 className="text-sm font-semibold text-slate-900">
              Close Deal: {closingTarget.title}
            </h2>
            <form
              onSubmit={(e) => void handleCloseSubmit(e)}
              className="mt-3 flex flex-wrap items-center gap-2"
            >
              <select
                aria-label="Closing outcome"
                value={closeOutcome}
                onChange={(e) =>
                  setCloseOutcome(e.target.value as "CLOSED_WON" | "CLOSED_LOST")
                }
                className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900"
              >
                <option value="CLOSED_WON">Closed Won</option>
                <option value="CLOSED_LOST">Closed Lost</option>
              </select>
              <input
                type="text"
                required
                placeholder="Required closing reason..."
                value={closeReason}
                onChange={(e) => setCloseReason(e.target.value)}
                className="flex-1 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900"
              />
              <button
                type="submit"
                className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white"
              >
                Confirm Close
              </button>
              <button
                type="button"
                onClick={() => setClosingTarget(null)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-700"
              >
                Cancel
              </button>
            </form>
          </section>
        )}

        {reopeningTarget && (
          <section className="rounded-xl border border-amber-300 bg-amber-50 p-4 shadow-sm">
            <h2 className="text-sm font-semibold text-slate-900">
              Reopen Deal: {reopeningTarget.title} (Previous close history will be preserved)
            </h2>
            <form
              onSubmit={(e) => void handleReopenSubmit(e)}
              className="mt-3 flex flex-wrap items-center gap-2"
            >
              <input
                type="text"
                required
                placeholder="Reason for reopening..."
                value={reopenReason}
                onChange={(e) => setReopenReason(e.target.value)}
                className="flex-1 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900"
              />
              <button
                type="submit"
                className="rounded-lg bg-amber-900 px-3 py-1.5 text-xs font-medium text-white"
              >
                Confirm Reopen
              </button>
              <button
                type="button"
                onClick={() => setReopeningTarget(null)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-700"
              >
                Cancel
              </button>
            </form>
          </section>
        )}

        {/* Table */}
        <section className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
          {loading ? (
            <div role="status" className="p-6 text-sm text-slate-600">
              Loading opportunities...
            </div>
          ) : !data || data.items.length === 0 ? (
            <div className="p-8 text-center text-sm text-slate-600">
              No opportunities match the selected filters.
            </div>
          ) : (
            <>
              <table className="w-full text-left text-xs">
                <thead className="border-b border-slate-200 bg-slate-50 uppercase text-slate-600">
                  <tr>
                    <th className="px-4 py-3">Opportunity / Contact</th>
                    <th className="px-4 py-3">Owner</th>
                    <th className="px-4 py-3">Value</th>
                    <th className="px-4 py-3">Total Calls / Duration</th>
                    <th className="px-4 py-3">Last Call</th>
                    <th className="px-4 py-3">Closes</th>
                    <th className="px-4 py-3">Status</th>
                    <th className="px-4 py-3">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200">
                  {data.items.map((item) => {
                    const closed =
                      item.status === "CLOSED_WON" || item.status === "CLOSED_LOST";
                    return (
                      <tr key={item.id}>
                        <td className="px-4 py-3">
                          <p className="font-semibold text-slate-900">{item.title}</p>
                          <p className="text-[11px] text-slate-600">
                            {item.contactName}
                            {item.contactPhone ? ` • ${item.contactPhone}` : ""}
                          </p>
                        </td>
                        <td className="px-4 py-3 text-slate-700">{item.ownerName}</td>
                        <td className="px-4 py-3 font-medium text-slate-900">
                          {formatCurrencyAmount(item.amount, item.currency)}
                        </td>
                        <td className="px-4 py-3 text-slate-700">
                          {item.totalCalls} calls ({formatDuration(item.totalDurationSeconds)})
                        </td>
                        <td className="px-4 py-3 text-slate-600">
                          {formatInOrgTimezone(item.lastCallAt, orgTimezone)}
                        </td>
                        <td className="px-4 py-3 text-slate-700">{item.closeCount}</td>
                        <td className="px-4 py-3">
                          <span
                            className={`rounded-full px-2.5 py-0.5 font-semibold ${
                              item.status === "CLOSED_WON"
                                ? "bg-emerald-100 text-emerald-900"
                                : item.status === "CLOSED_LOST"
                                  ? "bg-red-100 text-red-900"
                                  : item.status === "REOPENED"
                                    ? "bg-amber-100 text-amber-900"
                                    : "bg-sky-100 text-sky-900"
                            }`}
                          >
                            {item.status}
                          </span>
                        </td>
                        <td className="px-4 py-3">
                          <div className="flex flex-wrap gap-1.5">
                            {closed ? (
                              <button
                                type="button"
                                onClick={() => setReopeningTarget(item)}
                                className="inline-flex items-center gap-1 rounded border border-amber-400 px-2 py-1 text-[11px] font-medium text-amber-900 hover:bg-amber-50"
                              >
                                <RotateCcw className="h-3 w-3" aria-hidden="true" />
                                <span>Reopen Deal</span>
                              </button>
                            ) : (
                              <button
                                type="button"
                                onClick={() => setClosingTarget(item)}
                                className="inline-flex items-center gap-1 rounded bg-slate-900 px-2.5 py-1 text-[11px] font-medium text-white hover:bg-slate-800"
                              >
                                <Briefcase className="h-3 w-3" aria-hidden="true" />
                                <span>Close Deal</span>
                              </button>
                            )}
                            <button
                              type="button"
                              onClick={() => void openHistory(item.id)}
                              className="inline-flex items-center gap-1 rounded border border-slate-300 px-2 py-1 text-[11px] text-slate-700 hover:bg-slate-50"
                            >
                              <History className="h-3 w-3" aria-hidden="true" />
                              <span>History</span>
                            </button>
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>

              <div className="flex items-center justify-between border-t border-slate-200 px-4 py-3 text-xs text-slate-600">
                <span>
                  Page {data.page + 1} of {Math.max(1, data.totalPages)} ({data.totalElements}{" "}
                  opportunities)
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
        </section>

        {detail && (
          <section
            aria-label="Opportunity transition history"
            className="rounded-xl border border-slate-300 bg-white p-5 shadow-sm text-xs"
          >
            <div className="flex items-center justify-between">
              <h2 className="text-sm font-semibold text-slate-900">
                Transition History: {detail.title}
              </h2>
              <button
                type="button"
                aria-label="Close history"
                onClick={() => setDetail(null)}
                className="rounded p-1 text-slate-500 hover:bg-slate-100"
              >
                <X className="h-4 w-4" aria-hidden="true" />
              </button>
            </div>
            <ul className="mt-3 space-y-2">
              {detail.history.map((h) => (
                <li
                  key={h.id}
                  className="rounded-lg border border-slate-200 bg-slate-50 p-3"
                >
                  <p className="font-semibold text-slate-900">
                    {h.previousStatus ?? "START"} → {h.newStatus}
                  </p>
                  <p className="mt-0.5 text-slate-600">
                    {h.reason ?? "—"} • {h.changedByName} at{" "}
                    {formatInOrgTimezone(h.changedAt, orgTimezone)}
                  </p>
                </li>
              ))}
            </ul>
          </section>
        )}
      </div>
    </AppShell>
  );
}
