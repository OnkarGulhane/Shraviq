"use client";

import { useCallback, useEffect, useState } from "react";
import { AlertCircle, CalendarCheck, CalendarClock, CheckCircle2 } from "lucide-react";
import { AppShell } from "@/components/AppShell";
import {
  ApiClientError,
  type ContactSummaryView,
  type FollowUpStatus,
  type FollowUpView,
  type FollowUpsPageResponse,
  type MemberView,
  createFollowUp,
  listContacts,
  listFollowUps,
  listMembers,
  updateFollowUp,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";
import { formatInOrgTimezone } from "@/lib/format";

export default function FollowUpsPage() {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const activeMembership = user?.memberships.find((m) => m.organizationId === orgId);
  const orgTimezone = activeMembership?.timezone ?? "Asia/Kolkata";

  const canManageFollowUps = hasCapability("followups.manage");
  const canFilterByOwner =
    hasCapability("calls.read.organization") || hasCapability("calls.read.team");

  const [data, setData] = useState<FollowUpsPageResponse | null>(null);
  const [contacts, setContacts] = useState<ContactSummaryView[]>([]);
  const [members, setMembers] = useState<MemberView[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  const [statusFilter, setStatusFilter] = useState<FollowUpStatus | "">("PENDING");
  const [overdueOnly, setOverdueOnly] = useState(false);
  const [ownerFilter, setOwnerFilter] = useState("");
  const [page, setPage] = useState(0);

  // Create form
  const [title, setTitle] = useState("");
  const [notes, setNotes] = useState("");
  const [contactId, setContactId] = useState("");
  const [dueLocalInput, setDueLocalInput] = useState("");
  const [creating, setCreating] = useState(false);

  const loadData = useCallback(async () => {
    if (!accessToken || !orgId || !canManageFollowUps) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const [fuRes, contactsRes, memberRes] = await Promise.all([
        listFollowUps(apiBaseUrl, accessToken, orgId, {
          status: statusFilter,
          overdueOnly: overdueOnly || undefined,
          ownerUserId: ownerFilter || undefined,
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
      setData(fuRes);
      setContacts(contactsRes.items);
      setMembers(memberRes.filter((m) => m.status === "ACTIVE"));
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to load follow-ups",
      );
    } finally {
      setLoading(false);
    }
  }, [
    accessToken,
    apiBaseUrl,
    canFilterByOwner,
    canManageFollowUps,
    hasCapability,
    orgId,
    overdueOnly,
    ownerFilter,
    page,
    statusFilter,
  ]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const handleCreate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !dueLocalInput) return;
    setCreating(true);
    setError(null);
    setFeedback(null);
    try {
      const dueAtUtc = new Date(dueLocalInput).toISOString();
      await createFollowUp(apiBaseUrl, accessToken, orgId, {
        title: title.trim(),
        notes: notes.trim() || undefined,
        contactId: contactId || undefined,
        dueAt: dueAtUtc,
      });
      setTitle("");
      setNotes("");
      setContactId("");
      setDueLocalInput("");
      setFeedback("Follow-up scheduled (saved in UTC).");
      await loadData();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to create follow-up",
      );
    } finally {
      setCreating(false);
    }
  };

  const handleStatusChange = async (fu: FollowUpView, nextStatus: FollowUpStatus) => {
    if (!accessToken || !orgId) return;
    setError(null);
    setFeedback(null);
    try {
      await updateFollowUp(apiBaseUrl, accessToken, orgId, fu.id, {
        status: nextStatus,
      });
      setFeedback(`Updated follow-up "${fu.title}" to ${nextStatus}.`);
      await loadData();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to update follow-up",
      );
    }
  };

  if (!loading && !canManageFollowUps) {
    return (
      <AppShell>
        <div
          role="alert"
          className="rounded-xl border border-amber-300 bg-amber-50 p-6 text-sm text-amber-950"
        >
          <strong>Permission Denied:</strong> Your role does not include Follow-ups access.
        </div>
      </AppShell>
    );
  }

  return (
    <AppShell>
      <div className="space-y-5">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Follow-ups</h1>
          <p className="mt-1 text-xs text-slate-600">
            Stored in UTC and displayed in active organization timezone (<strong>{orgTimezone}</strong>).
          </p>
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

        <section className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
          <div className="flex items-center gap-2 text-sm font-semibold text-slate-900">
            <CalendarClock className="h-4 w-4" aria-hidden="true" />
            <span>Schedule Follow-up</span>
          </div>
          <form
            onSubmit={(e) => void handleCreate(e)}
            className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-4"
          >
            <input
              type="text"
              required
              placeholder="Follow-up title *"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
            />
            <select
              aria-label="Linked contact"
              value={contactId}
              onChange={(e) => setContactId(e.target.value)}
              className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs text-slate-900"
            >
              <option value="">No linked contact (optional)</option>
              {contacts.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.fullName} {c.primaryPhone ? `(${c.primaryPhone})` : ""}
                </option>
              ))}
            </select>
            <input
              type="datetime-local"
              aria-label="Due date and time"
              required
              value={dueLocalInput}
              onChange={(e) => setDueLocalInput(e.target.value)}
              className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
            />
            <button
              type="submit"
              disabled={creating}
              className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-60"
            >
              {creating ? "Scheduling..." : "Schedule Follow-up"}
            </button>
            <input
              type="text"
              placeholder="Notes (optional)"
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900 sm:col-span-4"
            />
          </form>
        </section>

        <section className="flex flex-wrap items-center gap-3 rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
          <select
            aria-label="Filter follow-up status"
            value={statusFilter}
            onChange={(e) => {
              setStatusFilter(e.target.value as FollowUpStatus | "");
              setPage(0);
            }}
            className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900"
          >
            <option value="">All Statuses</option>
            <option value="PENDING">Pending</option>
            <option value="COMPLETED">Completed</option>
            <option value="CANCELLED">Cancelled</option>
          </select>

          <label className="inline-flex cursor-pointer items-center gap-2 text-xs text-slate-700">
            <input
              type="checkbox"
              checked={overdueOnly}
              onChange={(e) => {
                setOverdueOnly(e.target.checked);
                setPage(0);
              }}
            />
            <span>Overdue only</span>
          </label>

          {canFilterByOwner && members.length > 0 && (
            <select
              aria-label="Filter by owner"
              value={ownerFilter}
              onChange={(e) => {
                setOwnerFilter(e.target.value);
                setPage(0);
              }}
              className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900"
            >
              <option value="">All Owners</option>
              {members.map((m) => (
                <option key={m.userId} value={m.userId}>
                  {m.fullName}
                </option>
              ))}
            </select>
          )}
        </section>

        <section className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
          {loading ? (
            <div role="status" className="p-6 text-sm text-slate-600">
              Loading follow-ups...
            </div>
          ) : !data || data.items.length === 0 ? (
            <div className="p-8 text-center text-sm text-slate-600">
              No follow-ups match the selected filters.
            </div>
          ) : (
            <>
              <table className="w-full text-left text-xs">
                <thead className="border-b border-slate-200 bg-slate-50 uppercase text-slate-600">
                  <tr>
                    <th className="px-4 py-3">Task</th>
                    <th className="px-4 py-3">Contact</th>
                    <th className="px-4 py-3">Owner</th>
                    <th className="px-4 py-3">Due ({orgTimezone})</th>
                    <th className="px-4 py-3">Status</th>
                    <th className="px-4 py-3">Action</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200">
                  {data.items.map((fu) => (
                    <tr key={fu.id}>
                      <td className="px-4 py-3">
                        <p className="font-semibold text-slate-900">{fu.title}</p>
                        {fu.notes && <p className="text-[11px] text-slate-500">{fu.notes}</p>}
                      </td>
                      <td className="px-4 py-3 text-slate-700">{fu.contactName ?? "—"}</td>
                      <td className="px-4 py-3 text-slate-700">{fu.ownerName || "—"}</td>
                      <td className="px-4 py-3 text-slate-700">
                        {formatInOrgTimezone(fu.dueAt, orgTimezone)}
                      </td>
                      <td className="px-4 py-3">
                        {fu.overdue ? (
                          <span className="inline-flex items-center gap-1 rounded-full bg-red-100 px-2.5 py-0.5 font-semibold text-red-900">
                            <AlertCircle className="h-3 w-3" aria-hidden="true" />
                            <span>Overdue</span>
                          </span>
                        ) : fu.status === "COMPLETED" ? (
                          <span className="inline-flex items-center gap-1 rounded-full bg-emerald-100 px-2.5 py-0.5 font-semibold text-emerald-900">
                            <CheckCircle2 className="h-3 w-3" aria-hidden="true" />
                            <span>Completed</span>
                          </span>
                        ) : (
                          <span className="rounded-full bg-slate-100 px-2.5 py-0.5 font-semibold text-slate-800">
                            {fu.status}
                          </span>
                        )}
                      </td>
                      <td className="px-4 py-3">
                        {fu.status === "PENDING" ? (
                          <div className="flex gap-2">
                            <button
                              type="button"
                              onClick={() => void handleStatusChange(fu, "COMPLETED")}
                              className="inline-flex items-center gap-1 rounded bg-emerald-700 px-2.5 py-1 text-[11px] font-medium text-white hover:bg-emerald-800"
                            >
                              <CalendarCheck className="h-3 w-3" aria-hidden="true" />
                              <span>Mark Done</span>
                            </button>
                            <button
                              type="button"
                              onClick={() => void handleStatusChange(fu, "CANCELLED")}
                              className="rounded border border-slate-300 px-2 py-1 text-[11px] text-slate-700 hover:bg-slate-50"
                            >
                              Cancel
                            </button>
                          </div>
                        ) : (
                          <button
                            type="button"
                            onClick={() => void handleStatusChange(fu, "PENDING")}
                            className="rounded border border-slate-300 px-2.5 py-1 text-[11px] text-slate-700 hover:bg-slate-50"
                          >
                            Reopen
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>

              <div className="flex items-center justify-between border-t border-slate-200 px-4 py-3 text-xs text-slate-600">
                <span>
                  Page {data.page + 1} of {Math.max(1, data.totalPages)} ({data.totalElements} follow-ups)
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
      </div>
    </AppShell>
  );
}
