"use client";

import { useCallback, useEffect, useState } from "react";
import { AlertCircle, CalendarCheck, CalendarClock, CheckCircle2, Pencil, X } from "lucide-react";
import { AppShell } from "@/components/AppShell";
import { ErrorAlert, type ErrorAlertState, toErrorAlert } from "@/components/ErrorAlert";
import {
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
import {
  formatInOrgTimezone,
  orgDateRangeBoundaryToUtcIso,
  orgLocalDateTimeToUtcIso,
  utcIsoToOrgDateTimeLocalInput,
} from "@/lib/format";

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
  const [error, setError] = useState<ErrorAlertState | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  const [statusFilter, setStatusFilter] = useState<FollowUpStatus | "">("PENDING");
  const [overdueOnly, setOverdueOnly] = useState(false);
  const [ownerFilter, setOwnerFilter] = useState("");
  const [contactFilter, setContactFilter] = useState("");
  const [dueFromDate, setDueFromDate] = useState("");
  const [dueToDate, setDueToDate] = useState("");
  const [page, setPage] = useState(0);

  // Create form
  const [title, setTitle] = useState("");
  const [notes, setNotes] = useState("");
  const [contactId, setContactId] = useState("");
  const [ownerUserId, setOwnerUserId] = useState("");
  const [dueLocalInput, setDueLocalInput] = useState("");
  const [creating, setCreating] = useState(false);

  // Edit follow-up state
  const [editing, setEditing] = useState<FollowUpView | null>(null);
  const [editTitle, setEditTitle] = useState("");
  const [editNotes, setEditNotes] = useState("");
  const [editDueLocalInput, setEditDueLocalInput] = useState("");
  const [editOwnerId, setEditOwnerId] = useState("");
  const [savingEdit, setSavingEdit] = useState(false);

  const loadMetadata = useCallback(async () => {
    if (!accessToken || !orgId || !canManageFollowUps) return;
    const [contactsRes, memberRes] = await Promise.all([
      hasCapability("contacts.manage")
        ? listContacts(apiBaseUrl, accessToken, orgId, { size: 100 }).catch(() => ({
            items: [],
          }))
        : Promise.resolve({ items: [] }),
      hasCapability("members.manage") || canFilterByOwner
        ? listMembers(apiBaseUrl, accessToken, orgId).catch(() => [])
        : Promise.resolve([]),
    ]);
    setContacts(contactsRes.items);
    setMembers(memberRes.filter((m) => m.status === "ACTIVE"));
  }, [accessToken, apiBaseUrl, canFilterByOwner, canManageFollowUps, hasCapability, orgId]);

  const loadData = useCallback(async () => {
    if (!accessToken || !orgId || !canManageFollowUps) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const fuRes = await listFollowUps(apiBaseUrl, accessToken, orgId, {
        status: statusFilter,
        overdueOnly: overdueOnly || undefined,
        ownerUserId: ownerFilter || undefined,
        contactId: contactFilter || undefined,
        dueFrom: dueFromDate
          ? orgDateRangeBoundaryToUtcIso(dueFromDate, "start", orgTimezone) || undefined
          : undefined,
        dueTo: dueToDate
          ? orgDateRangeBoundaryToUtcIso(dueToDate, "end", orgTimezone) || undefined
          : undefined,
        page,
        size: 20,
      });
      setData(fuRes);
    } catch (err) {
      setError(toErrorAlert(err, "Unable to load follow-ups"));
    } finally {
      setLoading(false);
    }
  }, [
    accessToken,
    apiBaseUrl,
    canManageFollowUps,
    contactFilter,
    dueFromDate,
    dueToDate,
    orgId,
    orgTimezone,
    overdueOnly,
    ownerFilter,
    page,
    statusFilter,
  ]);

  useEffect(() => {
    void loadMetadata();
  }, [loadMetadata]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const handleClearFilters = () => {
    setStatusFilter("PENDING");
    setOverdueOnly(false);
    setOwnerFilter("");
    setContactFilter("");
    setDueFromDate("");
    setDueToDate("");
    setPage(0);
  };

  const handleCreate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !dueLocalInput) return;
    setCreating(true);
    setError(null);
    setFeedback(null);
    try {
      const dueAtUtc = orgLocalDateTimeToUtcIso(dueLocalInput, orgTimezone);
      await createFollowUp(apiBaseUrl, accessToken, orgId, {
        title: title.trim(),
        notes: notes.trim() || undefined,
        contactId: contactId || undefined,
        ownerUserId: canFilterByOwner && ownerUserId ? ownerUserId : undefined,
        dueAt: dueAtUtc,
      });
      setTitle("");
      setNotes("");
      setContactId("");
      setOwnerUserId("");
      setDueLocalInput("");
      setFeedback(`Follow-up scheduled (interpreted in ${orgTimezone}).`);
      await loadData();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to create follow-up"));
    } finally {
      setCreating(false);
    }
  };

  const openEditModal = (fu: FollowUpView) => {
    setEditing(fu);
    setEditTitle(fu.title);
    setEditNotes(fu.notes ?? "");
    setEditDueLocalInput(utcIsoToOrgDateTimeLocalInput(fu.dueAt, orgTimezone));
    setEditOwnerId(fu.ownerUserId);
  };

  const handleEditSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !editing) return;
    setSavingEdit(true);
    setError(null);
    setFeedback(null);
    try {
      const dueAtUtc = editDueLocalInput
        ? orgLocalDateTimeToUtcIso(editDueLocalInput, orgTimezone)
        : undefined;
      await updateFollowUp(apiBaseUrl, accessToken, orgId, editing.id, {
        title: editTitle.trim(),
        notes: editNotes.trim() || undefined,
        dueAt: dueAtUtc,
        ownerUserId:
          canFilterByOwner && editOwnerId && editOwnerId !== editing.ownerUserId
            ? editOwnerId
            : undefined,
      });
      setEditing(null);
      setFeedback(`Updated follow-up "${editTitle.trim()}".`);
      await loadData();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to save follow-up changes"));
    } finally {
      setSavingEdit(false);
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
      setError(toErrorAlert(err, "Unable to update follow-up"));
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
            Stored in UTC and displayed in active organization timezone (
            <strong>{orgTimezone}</strong>).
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

        <ErrorAlert error={error} onDismiss={() => setError(null)} />

        <section className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
          <div className="flex items-center gap-2 text-sm font-semibold text-slate-900">
            <CalendarClock className="h-4 w-4" aria-hidden="true" />
            <span>Schedule Follow-up ({orgTimezone})</span>
          </div>
          <form
            onSubmit={(e) => void handleCreate(e)}
            className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-4"
          >
            <input
              id="followup-create-title"
              name="title"
              type="text"
              required
              placeholder="Follow-up title *"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
            />
            <select
              id="followup-create-contact"
              name="contactId"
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
              id="followup-create-due"
              name="dueLocalInput"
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
              id="followup-create-notes"
              name="notes"
              type="text"
              placeholder="Notes (optional)"
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              className={`rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900 ${
                canFilterByOwner && members.length > 0 ? "sm:col-span-3" : "sm:col-span-4"
              }`}
            />
            {canFilterByOwner && members.length > 0 && (
              <select
                id="followup-create-owner"
                name="ownerUserId"
                aria-label="Assign follow-up owner"
                value={ownerUserId}
                onChange={(e) => setOwnerUserId(e.target.value)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs text-slate-900"
              >
                <option value="">Owner: Default (You)</option>
                {members.map((m) => (
                  <option key={m.userId} value={m.userId}>
                    {m.fullName}
                  </option>
                ))}
              </select>
            )}
          </form>
        </section>

        {editing && (
          <section className="rounded-xl border border-indigo-200 bg-indigo-50/70 p-5 shadow-sm">
            <div className="flex items-center justify-between">
              <h2 className="text-sm font-semibold text-slate-900">
                Reschedule / Edit Follow-up
              </h2>
              <button
                type="button"
                aria-label="Close edit follow-up"
                onClick={() => setEditing(null)}
                className="rounded p-1 text-slate-500 hover:bg-white"
              >
                <X className="h-4 w-4" aria-hidden="true" />
              </button>
            </div>
            <form
              onSubmit={(e) => void handleEditSubmit(e)}
              className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-4"
            >
              <input
                id="followup-edit-title"
                name="editTitle"
                type="text"
                required
                placeholder="Title"
                value={editTitle}
                onChange={(e) => setEditTitle(e.target.value)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900"
              />
              <input
                id="followup-edit-due"
                name="editDue"
                type="datetime-local"
                aria-label="Updated due date and time"
                required
                value={editDueLocalInput}
                onChange={(e) => setEditDueLocalInput(e.target.value)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900"
              />
              {canFilterByOwner && members.length > 0 && (
                <select
                  id="followup-edit-owner"
                  name="editOwnerId"
                  aria-label="Reassign owner"
                  value={editOwnerId}
                  onChange={(e) => setEditOwnerId(e.target.value)}
                  className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900"
                >
                  {members.map((m) => (
                    <option key={m.userId} value={m.userId}>
                      {m.fullName}
                    </option>
                  ))}
                </select>
              )}
              <input
                id="followup-edit-notes"
                name="editNotes"
                type="text"
                placeholder="Notes"
                value={editNotes}
                onChange={(e) => setEditNotes(e.target.value)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900 sm:col-span-3"
              />
              <button
                type="submit"
                disabled={savingEdit}
                className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-60"
              >
                {savingEdit ? "Saving..." : "Save Changes"}
              </button>
            </form>
          </section>
        )}

        <section className="flex flex-wrap items-center gap-3 rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
          <select
            id="followup-filter-status"
            name="statusFilter"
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
              id="followup-filter-overdue"
              name="overdueOnly"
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
              id="followup-filter-owner"
              name="ownerFilter"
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

          {contacts.length > 0 && (
            <select
              id="followup-filter-contact"
              name="contactFilter"
              aria-label="Filter by contact"
              value={contactFilter}
              onChange={(e) => {
                setContactFilter(e.target.value);
                setPage(0);
              }}
              className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900"
            >
              <option value="">All Contacts</option>
              {contacts.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.fullName}
                </option>
              ))}
            </select>
          )}

          <div className="flex items-center gap-1.5">
            <input
              id="followup-filter-due-from"
              name="dueFromDate"
              type="date"
              aria-label="Due from date"
              value={dueFromDate}
              onChange={(e) => {
                setDueFromDate(e.target.value);
                setPage(0);
              }}
              className="rounded-lg border border-slate-300 px-2.5 py-1 text-xs text-slate-900"
            />
            <span className="text-xs text-slate-400">to</span>
            <input
              id="followup-filter-due-to"
              name="dueToDate"
              type="date"
              aria-label="Due to date"
              value={dueToDate}
              onChange={(e) => {
                setDueToDate(e.target.value);
                setPage(0);
              }}
              className="rounded-lg border border-slate-300 px-2.5 py-1 text-xs text-slate-900"
            />
          </div>

          <button
            type="button"
            onClick={handleClearFilters}
            className="ml-auto text-xs font-medium text-slate-600 underline hover:text-slate-900"
          >
            Clear Filters
          </button>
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
              <table className="min-w-full text-left text-xs">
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
                      <td className="whitespace-nowrap px-4 py-3 text-slate-700">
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
                        <div className="flex flex-wrap gap-1.5">
                          <button
                            type="button"
                            onClick={() => openEditModal(fu)}
                            className="inline-flex items-center gap-1 rounded border border-slate-300 px-2 py-1 text-[11px] text-slate-700 hover:bg-slate-50"
                          >
                            <Pencil className="h-3 w-3" aria-hidden="true" />
                            <span>Edit</span>
                          </button>
                          {fu.status === "PENDING" ? (
                            <>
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
                            </>
                          ) : (
                            <button
                              type="button"
                              onClick={() => void handleStatusChange(fu, "PENDING")}
                              className="rounded border border-slate-300 px-2.5 py-1 text-[11px] text-slate-700 hover:bg-slate-50"
                            >
                              Reopen
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>

              <div className="flex items-center justify-between border-t border-slate-200 px-4 py-3 text-xs text-slate-600">
                <span>
                  Page {data.page + 1} of {Math.max(1, data.totalPages)} ({data.totalElements}{" "}
                  follow-ups)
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
