"use client";

import { useCallback, useEffect, useState } from "react";
import {
  AlertTriangle,
  GitMerge,
  MessageSquarePlus,
  Plus,
  SlidersHorizontal,
  UserPlus,
  X,
} from "lucide-react";
import { AppShell } from "@/components/AppShell";
import {
  ApiClientError,
  type ContactDetailView,
  type ContactsPageResponse,
  type LeadStatusView,
  type MemberView,
  addContactNote,
  createContact,
  createLeadStatus,
  getContactDetail,
  listContacts,
  listLeadStatuses,
  listMembers,
  mergeContacts,
  updateContact,
  updateLeadStatus,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";
import { formatCurrencyAmount, formatInOrgTimezone } from "@/lib/format";

export default function ContactsPage() {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const activeMembership = user?.memberships.find((m) => m.organizationId === orgId);
  const orgTimezone = activeMembership?.timezone ?? "Asia/Kolkata";

  const canManageContacts = hasCapability("contacts.manage");
  const canFilterByOwner =
    hasCapability("calls.read.organization") || hasCapability("calls.read.team");
  const canCustomizeStatuses = hasCapability("settings.manage");

  const [data, setData] = useState<ContactsPageResponse | null>(null);
  const [statuses, setStatuses] = useState<LeadStatusView[]>([]);
  const [members, setMembers] = useState<MemberView[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  const [searchInput, setSearchInput] = useState("");
  const [search, setSearch] = useState("");
  const [leadStatusFilter, setLeadStatusFilter] = useState("");
  const [ownerFilter, setOwnerFilter] = useState("");
  const [page, setPage] = useState(0);

  // Create form
  const [showCreateForm, setShowCreateForm] = useState(false);
  const [newName, setNewName] = useState("");
  const [newPhone, setNewPhone] = useState("");
  const [newAltPhone, setNewAltPhone] = useState("");
  const [newEmail, setNewEmail] = useState("");
  const [newCompany, setNewCompany] = useState("");
  const [newTags, setNewTags] = useState("");
  const [newLeadStatus, setNewLeadStatus] = useState("NEW");
  const [creating, setCreating] = useState(false);

  // Status manager (Owner/Admin)
  const [showStatusConfig, setShowStatusConfig] = useState(false);
  const [customStatusLabel, setCustomStatusLabel] = useState("");
  const [customStatusColor, setCustomStatusColor] = useState("amber");
  const [savingStatusConfig, setSavingStatusConfig] = useState(false);

  // Detail & Timeline
  const [selectedDetail, setSelectedDetail] = useState<ContactDetailView | null>(null);
  const [loadingDetail, setLoadingDetail] = useState(false);
  const [editLeadStatus, setEditLeadStatus] = useState("");
  const [editOwnerId, setEditOwnerId] = useState("");
  const [noteBody, setNoteBody] = useState("");
  const [savingNote, setSavingNote] = useState(false);
  const [mergeReason, setMergeReason] = useState("Verified duplicate customer record");
  const [mergingId, setMergingId] = useState<string | null>(null);

  const loadContactsAndMeta = useCallback(async () => {
    if (!accessToken || !orgId || !canManageContacts) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const [contactsRes, statusRes, memberRes] = await Promise.all([
        listContacts(apiBaseUrl, accessToken, orgId, {
          search: search || undefined,
          leadStatus: leadStatusFilter || undefined,
          ownerUserId: ownerFilter || undefined,
          page,
          size: 20,
        }),
        listLeadStatuses(apiBaseUrl, accessToken, orgId, canCustomizeStatuses),
        hasCapability("members.manage") || canFilterByOwner
          ? listMembers(apiBaseUrl, accessToken, orgId).catch(() => [])
          : Promise.resolve([]),
      ]);
      setData(contactsRes);
      setStatuses(statusRes);
      setMembers(memberRes.filter((m) => m.status === "ACTIVE"));
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to load CRM contacts",
      );
    } finally {
      setLoading(false);
    }
  }, [
    accessToken,
    apiBaseUrl,
    canCustomizeStatuses,
    canFilterByOwner,
    canManageContacts,
    hasCapability,
    leadStatusFilter,
    orgId,
    ownerFilter,
    page,
    search,
  ]);

  useEffect(() => {
    void loadContactsAndMeta();
  }, [loadContactsAndMeta]);

  const openDetail = async (contactId: string) => {
    if (!accessToken || !orgId) return;
    setLoadingDetail(true);
    setError(null);
    try {
      const detail = await getContactDetail(apiBaseUrl, accessToken, orgId, contactId);
      setSelectedDetail(detail);
      setEditLeadStatus(detail.leadStatus);
      setEditOwnerId(detail.ownerUserId ?? "");
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Failed to load contact profile",
      );
    } finally {
      setLoadingDetail(false);
    }
  };

  const handleCreateContact = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId) return;
    setCreating(true);
    setError(null);
    setFeedback(null);
    try {
      const phones: Array<{ label: string; phoneNumber: string; isPrimary: boolean }> = [];
      if (newPhone.trim()) {
        phones.push({ label: "MOBILE", phoneNumber: newPhone.trim(), isPrimary: true });
      }
      if (newAltPhone.trim()) {
        phones.push({
          label: "WORK",
          phoneNumber: newAltPhone.trim(),
          isPrimary: phones.length === 0,
        });
      }
      const created = await createContact(apiBaseUrl, accessToken, orgId, {
        fullName: newName.trim(),
        phones,
        email: newEmail.trim() || undefined,
        company: newCompany.trim() || undefined,
        leadStatus: newLeadStatus,
        tags: newTags
          .split(",")
          .map((t) => t.trim())
          .filter(Boolean),
      });
      setNewName("");
      setNewPhone("");
      setNewAltPhone("");
      setNewEmail("");
      setNewCompany("");
      setNewTags("");
      setShowCreateForm(false);
      setSelectedDetail(created);
      setEditLeadStatus(created.leadStatus);
      setEditOwnerId(created.ownerUserId ?? "");
      setFeedback(`Contact "${created.fullName}" saved and matched against call records.`);
      await loadContactsAndMeta();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to create contact",
      );
    } finally {
      setCreating(false);
    }
  };

  const handleUpdateContactProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !selectedDetail) return;
    setError(null);
    setFeedback(null);
    try {
      const payload: Record<string, unknown> = { leadStatus: editLeadStatus };
      if (canFilterByOwner && editOwnerId && editOwnerId !== selectedDetail.ownerUserId) {
        payload.ownerUserId = editOwnerId;
      }
      const updated = await updateContact(
        apiBaseUrl,
        accessToken,
        orgId,
        selectedDetail.id,
        payload,
      );
      setSelectedDetail(updated);
      setFeedback("Contact updated with timeline & audit attribution.");
      await loadContactsAndMeta();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Failed to update contact",
      );
    }
  };

  const handleAddNote = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !selectedDetail || !noteBody.trim()) return;
    setSavingNote(true);
    setError(null);
    try {
      await addContactNote(apiBaseUrl, accessToken, orgId, selectedDetail.id, {
        body: noteBody.trim(),
      });
      setNoteBody("");
      await openDetail(selectedDetail.id);
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to save note",
      );
    } finally {
      setSavingNote(false);
    }
  };

  const handleMerge = async (sourceId: string, sourceName: string) => {
    if (!accessToken || !orgId || !selectedDetail) return;
    if (
      !window.confirm(
        `Merge duplicate contact "${sourceName}" into "${selectedDetail.fullName}"? Calls, phones, notes, follow-ups, and deals will transfer to "${selectedDetail.fullName}".`,
      )
    ) {
      return;
    }
    setMergingId(sourceId);
    setError(null);
    try {
      const merged = await mergeContacts(apiBaseUrl, accessToken, orgId, selectedDetail.id, {
        sourceContactId: sourceId,
        reason: mergeReason.trim() || "Merged duplicate contact",
      });
      setSelectedDetail(merged);
      setFeedback(`Merged "${sourceName}" into "${merged.fullName}".`);
      await loadContactsAndMeta();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to merge contacts",
      );
    } finally {
      setMergingId(null);
    }
  };

  const handleAddCustomStatus = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !customStatusLabel.trim()) return;
    setSavingStatusConfig(true);
    setError(null);
    try {
      await createLeadStatus(apiBaseUrl, accessToken, orgId, {
        label: customStatusLabel.trim(),
        colorToken: customStatusColor,
      });
      setCustomStatusLabel("");
      setFeedback("Custom lead status added.");
      await loadContactsAndMeta();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to add lead status",
      );
    } finally {
      setSavingStatusConfig(false);
    }
  };

  const handleToggleStatusActive = async (st: LeadStatusView) => {
    if (!accessToken || !orgId) return;
    setError(null);
    try {
      await updateLeadStatus(apiBaseUrl, accessToken, orgId, st.id, {
        active: !st.active,
      });
      await loadContactsAndMeta();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to update lead status",
      );
    }
  };

  if (!loading && !canManageContacts) {
    return (
      <AppShell>
        <div
          role="alert"
          className="rounded-xl border border-amber-300 bg-amber-50 p-6 text-sm text-amber-950"
        >
          <strong>Permission Denied:</strong> Your role does not include CRM contact access.
        </div>
      </AppShell>
    );
  }

  return (
    <AppShell>
      <div className="space-y-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h1 className="text-2xl font-bold text-slate-900">Contacts &amp; Leads</h1>
            <p className="mt-1 text-xs text-slate-600">
              Manage normalized E.164 phone numbers, configurable lead statuses, duplicates, and unified timelines ({orgTimezone})
              {data?.phoneMaskingApplied && " • Phone masking enabled for your role"}
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {canCustomizeStatuses && (
              <button
                type="button"
                onClick={() => setShowStatusConfig((v) => !v)}
                className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
              >
                <SlidersHorizontal className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Lead Statuses</span>
              </button>
            )}
            <button
              type="button"
              onClick={() => setShowCreateForm((v) => !v)}
              className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800"
            >
              <UserPlus className="h-3.5 w-3.5" aria-hidden="true" />
              <span>New Contact</span>
            </button>
          </div>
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

        {showStatusConfig && canCustomizeStatuses && (
          <section className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
            <h2 className="text-sm font-semibold text-slate-900">
              Configure Organization Lead Statuses (CRM-007)
            </h2>
            <div className="mt-3 flex flex-wrap gap-2">
              {statuses.map((st) => (
                <div
                  key={st.id}
                  className="inline-flex items-center gap-2 rounded-lg border border-slate-200 bg-slate-50 px-3 py-1.5 text-xs"
                >
                  <span className="font-medium text-slate-900">{st.label}</span>
                  <span className="font-mono text-[10px] text-slate-500">{st.code}</span>
                  {st.isDefault ? (
                    <span className="rounded bg-slate-200 px-1.5 py-0.5 text-[10px] text-slate-700">
                      Default
                    </span>
                  ) : (
                    <button
                      type="button"
                      onClick={() => void handleToggleStatusActive(st)}
                      className="text-[11px] font-medium text-indigo-700 hover:underline"
                    >
                      {st.active ? "Deactivate" : "Activate"}
                    </button>
                  )}
                </div>
              ))}
            </div>
            <form
              onSubmit={(e) => void handleAddCustomStatus(e)}
              className="mt-3 flex flex-wrap items-center gap-2"
            >
              <input
                type="text"
                required
                placeholder="Custom status label (e.g. Proposal Sent)"
                value={customStatusLabel}
                onChange={(e) => setCustomStatusLabel(e.target.value)}
                className="w-64 rounded-lg border border-slate-300 px-3 py-1.5 text-xs text-slate-900"
              />
              <select
                aria-label="Status color"
                value={customStatusColor}
                onChange={(e) => setCustomStatusColor(e.target.value)}
                className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
              >
                <option value="amber">Amber</option>
                <option value="sky">Sky</option>
                <option value="emerald">Emerald</option>
                <option value="violet">Violet</option>
                <option value="slate">Slate</option>
              </select>
              <button
                type="submit"
                disabled={savingStatusConfig}
                className="inline-flex items-center gap-1 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-60"
              >
                <Plus className="h-3.5 w-3.5" aria-hidden="true" />
                <span>{savingStatusConfig ? "Adding..." : "Add Status"}</span>
              </button>
            </form>
          </section>
        )}

        {showCreateForm && (
          <section className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
            <h2 className="text-sm font-semibold text-slate-900">Create Contact</h2>
            <form
              onSubmit={(e) => void handleCreateContact(e)}
              className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-3"
            >
              <input
                type="text"
                required
                placeholder="Full name *"
                value={newName}
                onChange={(e) => setNewName(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
              />
              <input
                type="text"
                placeholder="Primary phone (auto E.164)"
                value={newPhone}
                onChange={(e) => setNewPhone(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
              />
              <input
                type="text"
                placeholder="Secondary phone (optional)"
                value={newAltPhone}
                onChange={(e) => setNewAltPhone(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
              />
              <input
                type="email"
                placeholder="Email"
                value={newEmail}
                onChange={(e) => setNewEmail(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
              />
              <input
                type="text"
                placeholder="Company"
                value={newCompany}
                onChange={(e) => setNewCompany(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
              />
              <select
                aria-label="Initial lead status"
                value={newLeadStatus}
                onChange={(e) => setNewLeadStatus(e.target.value)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs text-slate-900"
              >
                {statuses
                  .filter((s) => s.active)
                  .map((s) => (
                    <option key={s.id} value={s.code}>
                      {s.label}
                    </option>
                  ))}
              </select>
              <input
                type="text"
                placeholder="Tags (comma-separated)"
                value={newTags}
                onChange={(e) => setNewTags(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900 sm:col-span-2"
              />
              <button
                type="submit"
                disabled={creating}
                className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-60"
              >
                {creating ? "Saving..." : "Save Contact"}
              </button>
            </form>
          </section>
        )}

        {/* Filters */}
        <section className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
          <div className="flex flex-wrap items-center gap-3">
            <form
              onSubmit={(e) => {
                e.preventDefault();
                setSearch(searchInput.trim());
                setPage(0);
              }}
              className="flex flex-1 gap-2"
            >
              <input
                type="text"
                aria-label="Search contacts"
                placeholder="Search name, phone, email, company, or tag..."
                value={searchInput}
                onChange={(e) => setSearchInput(e.target.value)}
                className="w-full min-w-52 rounded-lg border border-slate-300 px-3 py-1.5 text-xs text-slate-900"
              />
              <button
                type="submit"
                className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white"
              >
                Search
              </button>
            </form>

            <select
              aria-label="Filter by lead status"
              value={leadStatusFilter}
              onChange={(e) => {
                setLeadStatusFilter(e.target.value);
                setPage(0);
              }}
              className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
            >
              <option value="">All Lead Statuses</option>
              {statuses
                .filter((s) => s.active)
                .map((s) => (
                  <option key={s.id} value={s.code}>
                    {s.label}
                  </option>
                ))}
            </select>

            {canFilterByOwner && members.length > 0 && (
              <select
                aria-label="Filter by owner"
                value={ownerFilter}
                onChange={(e) => {
                  setOwnerFilter(e.target.value);
                  setPage(0);
                }}
                className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
              >
                <option value="">All Owners</option>
                {members.map((m) => (
                  <option key={m.userId} value={m.userId}>
                    {m.fullName}
                  </option>
                ))}
              </select>
            )}
          </div>
        </section>

        {/* Table */}
        <section className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
          {loading ? (
            <div role="status" className="p-6 text-sm text-slate-600">
              Loading contacts...
            </div>
          ) : !data || data.items.length === 0 ? (
            <div className="p-8 text-center text-sm text-slate-600">
              {search || leadStatusFilter || ownerFilter
                ? "No contacts match your current filters."
                : "No contacts created yet."}
            </div>
          ) : (
            <>
              <table className="w-full text-left text-xs">
                <thead className="border-b border-slate-200 bg-slate-50 uppercase text-slate-600">
                  <tr>
                    <th className="px-4 py-3">Contact</th>
                    <th className="px-4 py-3">Phone</th>
                    <th className="px-4 py-3">Company / Email</th>
                    <th className="px-4 py-3">Lead Status</th>
                    <th className="px-4 py-3">Owner</th>
                    <th className="px-4 py-3">Tags</th>
                    <th className="px-4 py-3">Updated</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200">
                  {data.items.map((c) => (
                    <tr
                      key={c.id}
                      className="cursor-pointer hover:bg-slate-50"
                      onClick={() => void openDetail(c.id)}
                    >
                      <td className="px-4 py-3 font-semibold text-slate-900">
                        {c.fullName}
                      </td>
                      <td className="px-4 py-3 font-mono text-slate-700">
                        {c.primaryPhone ?? "—"}
                      </td>
                      <td className="px-4 py-3 text-slate-600">
                        <p>{c.company ?? "—"}</p>
                        <p className="text-[11px] text-slate-500">{c.email ?? ""}</p>
                      </td>
                      <td className="px-4 py-3">
                        <span className="rounded-full bg-slate-100 px-2.5 py-0.5 font-medium text-slate-800">
                          {c.leadStatus}
                        </span>
                      </td>
                      <td className="px-4 py-3 text-slate-700">{c.ownerName || "—"}</td>
                      <td className="px-4 py-3">
                        {c.tags.length === 0
                          ? "—"
                          : c.tags.map((t) => (
                              <span
                                key={t}
                                className="mr-1 inline-block rounded bg-slate-100 px-1.5 py-0.5 text-[10px] text-slate-700"
                              >
                                {t}
                              </span>
                            ))}
                      </td>
                      <td className="px-4 py-3 text-slate-500">
                        {formatInOrgTimezone(c.updatedAt, orgTimezone)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>

              <div className="flex items-center justify-between border-t border-slate-200 px-4 py-3 text-xs text-slate-600">
                <span>
                  Page {data.page + 1} of {Math.max(1, data.totalPages)} ({data.totalElements} contacts)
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

        {/* Contact Detail, Duplicate Merge, Notes & Unified Timeline */}
        {(loadingDetail || selectedDetail) && (
          <section
            aria-label="Contact detail"
            className="rounded-xl border border-slate-300 bg-white p-6 shadow-sm"
          >
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold text-slate-900">
                {selectedDetail ? selectedDetail.fullName : "Contact Profile"}
              </h2>
              <button
                type="button"
                aria-label="Close contact detail"
                onClick={() => setSelectedDetail(null)}
                className="rounded p-1 text-slate-500 hover:bg-slate-100"
              >
                <X className="h-4 w-4" aria-hidden="true" />
              </button>
            </div>

            {loadingDetail || !selectedDetail ? (
              <p className="mt-3 text-xs text-slate-600">Loading contact timeline...</p>
            ) : (
              <div className="mt-4 space-y-5 text-xs">
                {selectedDetail.duplicateCandidates.length > 0 && (
                  <div className="rounded-lg border border-amber-300 bg-amber-50 p-4 text-amber-950">
                    <div className="flex items-center gap-2 font-semibold">
                      <AlertTriangle className="h-4 w-4" aria-hidden="true" />
                      <span>
                        Potential Duplicate Contacts Detected ({selectedDetail.duplicateCandidates.length})
                      </span>
                    </div>
                    <div className="mt-2 flex flex-wrap items-center gap-2">
                      <input
                        type="text"
                        placeholder="Merge audit reason"
                        value={mergeReason}
                        onChange={(e) => setMergeReason(e.target.value)}
                        className="rounded border border-amber-300 bg-white px-2.5 py-1 text-xs text-slate-900"
                      />
                    </div>
                    <ul className="mt-2 space-y-2">
                      {selectedDetail.duplicateCandidates.map((dup) => (
                        <li
                          key={dup.id}
                          className="flex flex-wrap items-center justify-between gap-2 rounded border border-amber-200 bg-white px-3 py-2"
                        >
                          <div>
                            <span className="font-semibold text-slate-900">{dup.fullName}</span>{" "}
                            <span className="font-mono text-slate-600">
                              {dup.primaryPhone ?? dup.email ?? ""}
                            </span>{" "}
                            <span className="text-[11px] text-amber-800">({dup.matchReason})</span>
                          </div>
                          <button
                            type="button"
                            disabled={mergingId === dup.id}
                            onClick={() => void handleMerge(dup.id, dup.fullName)}
                            className="inline-flex items-center gap-1 rounded bg-amber-900 px-2.5 py-1 text-xs font-medium text-white hover:bg-amber-800 disabled:opacity-50"
                          >
                            <GitMerge className="h-3.5 w-3.5" aria-hidden="true" />
                            <span>
                              {mergingId === dup.id ? "Merging..." : "Merge Into This Contact"}
                            </span>
                          </button>
                        </li>
                      ))}
                    </ul>
                  </div>
                )}

                <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                  <div>
                    <h3 className="font-semibold text-slate-700">Phone Numbers</h3>
                    <ul className="mt-1 space-y-1">
                      {selectedDetail.phones.map((p) => (
                        <li key={p.id} className="font-mono text-slate-800">
                          {p.label}: {p.phoneNumber}{" "}
                          {p.phoneNormalized ? `(${p.phoneNormalized})` : ""}
                          {p.isPrimary && " • Primary"}
                        </li>
                      ))}
                    </ul>
                  </div>

                  <form
                    onSubmit={(e) => void handleUpdateContactProfile(e)}
                    className="space-y-2 rounded-lg border border-slate-200 bg-slate-50 p-3"
                  >
                    <h3 className="font-semibold text-slate-700">
                      Lead Status &amp; Ownership
                    </h3>
                    <div className="flex flex-wrap gap-2">
                      <select
                        aria-label="Edit lead status"
                        value={editLeadStatus}
                        onChange={(e) => setEditLeadStatus(e.target.value)}
                        className="rounded border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
                      >
                        {statuses
                          .filter((s) => s.active)
                          .map((s) => (
                            <option key={s.id} value={s.code}>
                              {s.label}
                            </option>
                          ))}
                      </select>

                      {canFilterByOwner && members.length > 0 && (
                        <select
                          aria-label="Assign owner"
                          value={editOwnerId}
                          onChange={(e) => setEditOwnerId(e.target.value)}
                          className="rounded border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
                        >
                          {members.map((m) => (
                            <option key={m.userId} value={m.userId}>
                              {m.fullName}
                            </option>
                          ))}
                        </select>
                      )}

                      <button
                        type="submit"
                        className="rounded bg-slate-900 px-3 py-1.5 text-xs font-medium text-white"
                      >
                        Update
                      </button>
                    </div>
                  </form>
                </div>

                {selectedDetail.deals.length > 0 && (
                  <div>
                    <h3 className="font-semibold text-slate-700">Linked Deals</h3>
                    <div className="mt-1 flex flex-wrap gap-2">
                      {selectedDetail.deals.map((d) => (
                        <span
                          key={d.id}
                          className="rounded border border-slate-200 bg-slate-50 px-2.5 py-1 text-slate-800"
                        >
                          {d.title} — <strong>{d.status}</strong> (
                          {formatCurrencyAmount(d.amount, d.currency)})
                        </span>
                      ))}
                    </div>
                  </div>
                )}

                <form
                  onSubmit={(e) => void handleAddNote(e)}
                  className="flex flex-wrap gap-2 border-t border-slate-200 pt-4"
                >
                  <input
                    type="text"
                    required
                    placeholder="Add timestamped note..."
                    value={noteBody}
                    onChange={(e) => setNoteBody(e.target.value)}
                    className="flex-1 rounded-lg border border-slate-300 px-3 py-1.5 text-xs text-slate-900"
                  />
                  <button
                    type="submit"
                    disabled={savingNote}
                    className="inline-flex items-center gap-1 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white disabled:opacity-60"
                  >
                    <MessageSquarePlus className="h-3.5 w-3.5" aria-hidden="true" />
                    <span>{savingNote ? "Saving..." : "Add Note"}</span>
                  </button>
                </form>

                <div>
                  <h3 className="font-semibold uppercase tracking-wider text-slate-600">
                    Unified Timeline ({selectedDetail.timeline.length})
                  </h3>
                  <ul className="mt-2 space-y-2">
                    {selectedDetail.timeline.map((item) => (
                      <li
                        key={`${item.type}-${item.id}`}
                        className="rounded-lg border border-slate-200 bg-slate-50 p-3"
                      >
                        <div className="flex flex-wrap items-center justify-between gap-2">
                          <span className="font-semibold text-slate-900">
                            [{item.type}] {item.title}
                          </span>
                          <span className="text-[11px] text-slate-500">
                            {formatInOrgTimezone(item.timestamp, orgTimezone)}
                          </span>
                        </div>
                        {(item.detail || item.actorName) && (
                          <p className="mt-1 text-slate-600">
                            {item.detail}
                            {item.detail && item.actorName ? " • " : ""}
                            {item.actorName}
                          </p>
                        )}
                      </li>
                    ))}
                  </ul>
                </div>
              </div>
            )}
          </section>
        )}
      </div>
    </AppShell>
  );
}
