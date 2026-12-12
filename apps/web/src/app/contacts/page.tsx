"use client";

import Link from "next/link";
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
import { ConfirmActionModal } from "@/components/ConfirmActionModal";
import { ErrorAlert, type ErrorAlertState, toErrorAlert } from "@/components/ErrorAlert";
import {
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

function formatTimelineDetail(detail: string, timeZone: string): string {
  return detail.replace(
    /\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?Z/g,
    (iso) => formatInOrgTimezone(iso, timeZone),
  );
}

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
  const [error, setError] = useState<ErrorAlertState | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  const [searchInput, setSearchInput] = useState("");
  const [search, setSearch] = useState("");
  const [leadStatusFilter, setLeadStatusFilter] = useState("");
  const [ownerFilter, setOwnerFilter] = useState("");
  const [sortBy, setSortBy] = useState("updatedAt");
  const [sortDir, setSortDir] = useState<"asc" | "desc">("desc");
  const [page, setPage] = useState(0);

  // Create form
  const [showCreateForm, setShowCreateForm] = useState(false);
  const [newName, setNewName] = useState("");
  const [newPhone, setNewPhone] = useState("");
  const [newAltPhone, setNewAltPhone] = useState("");
  const [newEmail, setNewEmail] = useState("");
  const [newCompany, setNewCompany] = useState("");
  const [newSource, setNewSource] = useState("");
  const [newOwnerId, setNewOwnerId] = useState("");
  const [newTags, setNewTags] = useState("");
  const [newLeadStatus, setNewLeadStatus] = useState("NEW");
  const [creating, setCreating] = useState(false);

  // Status manager (Owner/Admin)
  const [showStatusConfig, setShowStatusConfig] = useState(false);
  const [customStatusLabel, setCustomStatusLabel] = useState("");
  const [customStatusColor, setCustomStatusColor] = useState("amber");
  const [savingStatusConfig, setSavingStatusConfig] = useState(false);

  // Detail & Profile editing drawer
  const [selectedDetail, setSelectedDetail] = useState<ContactDetailView | null>(null);
  const [loadingDetail, setLoadingDetail] = useState(false);
  const [editFullName, setEditFullName] = useState("");
  const [editEmail, setEditEmail] = useState("");
  const [editCompany, setEditCompany] = useState("");
  const [editSource, setEditSource] = useState("");
  const [editTags, setEditTags] = useState("");
  const [editLeadStatus, setEditLeadStatus] = useState("");
  const [editOwnerId, setEditOwnerId] = useState("");
  const [savingProfile, setSavingProfile] = useState(false);
  const [noteBody, setNoteBody] = useState("");
  const [savingNote, setSavingNote] = useState(false);
  const [mergeReason, setMergeReason] = useState("Verified duplicate customer record");
  const [mergeTarget, setMergeTarget] = useState<{ id: string; fullName: string } | null>(null);
  const [mergingId, setMergingId] = useState<string | null>(null);

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape" && !mergeTarget) {
        setSelectedDetail(null);
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [mergeTarget]);

  const populateEditFields = (detail: ContactDetailView) => {
    setEditFullName(detail.fullName);
    setEditEmail(detail.email ?? "");
    setEditCompany(detail.company ?? "");
    setEditSource(detail.source ?? "");
    setEditTags(detail.tags.join(", "));
    setEditLeadStatus(detail.leadStatus);
    setEditOwnerId(detail.ownerUserId ?? "");
  };

  const loadMetadata = useCallback(async () => {
    if (!accessToken || !orgId || !canManageContacts) return;
    const [statusRes, memberRes] = await Promise.all([
      listLeadStatuses(apiBaseUrl, accessToken, orgId, canCustomizeStatuses).catch(() => []),
      hasCapability("members.manage") || canFilterByOwner
        ? listMembers(apiBaseUrl, accessToken, orgId).catch(() => [])
        : Promise.resolve([]),
    ]);
    setStatuses(statusRes);
    setMembers(memberRes.filter((m) => m.status === "ACTIVE"));
  }, [accessToken, apiBaseUrl, canCustomizeStatuses, canFilterByOwner, canManageContacts, hasCapability, orgId]);

  const loadContacts = useCallback(async () => {
    if (!accessToken || !orgId || !canManageContacts) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const contactsRes = await listContacts(apiBaseUrl, accessToken, orgId, {
        search: search || undefined,
        leadStatus: leadStatusFilter || undefined,
        ownerUserId: ownerFilter || undefined,
        sortBy,
        sortDir,
        page,
        size: 20,
      });
      setData(contactsRes);
    } catch (err) {
      setError(toErrorAlert(err, "Unable to load CRM contacts"));
    } finally {
      setLoading(false);
    }
  }, [
    accessToken,
    apiBaseUrl,
    canManageContacts,
    leadStatusFilter,
    orgId,
    ownerFilter,
    page,
    search,
    sortBy,
    sortDir,
  ]);

  useEffect(() => {
    void loadMetadata();
  }, [loadMetadata]);

  useEffect(() => {
    void loadContacts();
  }, [loadContacts]);

  const openDetail = async (contactId: string) => {
    if (!accessToken || !orgId) return;
    setLoadingDetail(true);
    setError(null);
    try {
      const detail = await getContactDetail(apiBaseUrl, accessToken, orgId, contactId);
      setSelectedDetail(detail);
      populateEditFields(detail);
    } catch (err) {
      setError(toErrorAlert(err, "Failed to load contact profile"));
    } finally {
      setLoadingDetail(false);
    }
  };

  const handleClearFilters = () => {
    setSearchInput("");
    setSearch("");
    setLeadStatusFilter("");
    setOwnerFilter("");
    setSortBy("updatedAt");
    setSortDir("desc");
    setPage(0);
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
        source: newSource.trim() || undefined,
        ownerUserId: canFilterByOwner && newOwnerId ? newOwnerId : undefined,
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
      setNewSource("");
      setNewOwnerId("");
      setNewTags("");
      setShowCreateForm(false);
      setSelectedDetail(created);
      populateEditFields(created);
      setFeedback(`Contact "${created.fullName}" saved and matched against call records.`);
      await loadContacts();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to create contact"));
    } finally {
      setCreating(false);
    }
  };

  const handleUpdateContactProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !selectedDetail) return;
    setSavingProfile(true);
    setError(null);
    setFeedback(null);
    try {
      const payload: Record<string, unknown> = {
        fullName: editFullName.trim(),
        email: editEmail.trim() || null,
        company: editCompany.trim() || null,
        source: editSource.trim() || null,
        tags: editTags
          .split(",")
          .map((t) => t.trim())
          .filter(Boolean),
        leadStatus: editLeadStatus,
      };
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
      populateEditFields(updated);
      setFeedback("Contact profile updated with timeline & audit attribution.");
      await loadContacts();
    } catch (err) {
      setError(toErrorAlert(err, "Failed to update contact"));
    } finally {
      setSavingProfile(false);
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
      setError(toErrorAlert(err, "Unable to save note"));
    } finally {
      setSavingNote(false);
    }
  };

  const handleConfirmMerge = async (reasonInput: string) => {
    if (!accessToken || !orgId || !selectedDetail || !mergeTarget) return;
    setMergingId(mergeTarget.id);
    setError(null);
    try {
      const merged = await mergeContacts(apiBaseUrl, accessToken, orgId, selectedDetail.id, {
        sourceContactId: mergeTarget.id,
        reason: reasonInput || mergeReason.trim() || "Merged duplicate contact",
      });
      setSelectedDetail(merged);
      populateEditFields(merged);
      setFeedback(`Merged "${mergeTarget.fullName}" into "${merged.fullName}".`);
      setMergeTarget(null);
      await loadContacts();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to merge contacts"));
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
      await loadMetadata();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to add lead status"));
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
      await loadMetadata();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to update lead status"));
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
              Manage normalized E.164 phone numbers, configurable lead statuses, duplicates, and
              unified timelines ({orgTimezone})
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

        <ErrorAlert error={error} onDismiss={() => setError(null)} />

        {showStatusConfig && canCustomizeStatuses && (
          <section className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
            <h2 className="text-sm font-semibold text-slate-900">
              Configure Organization Lead Statuses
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
                id="contacts-custom-status-label"
                name="customStatusLabel"
                type="text"
                required
                placeholder="Custom status label (e.g. Proposal Sent)"
                value={customStatusLabel}
                onChange={(e) => setCustomStatusLabel(e.target.value)}
                className="w-64 rounded-lg border border-slate-300 px-3 py-1.5 text-xs text-slate-900"
              />
              <select
                id="contacts-custom-status-color"
                name="customStatusColor"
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
                id="contact-create-name"
                name="fullName"
                type="text"
                required
                placeholder="Full name *"
                value={newName}
                onChange={(e) => setNewName(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
              />
              <input
                id="contact-create-phone"
                name="primaryPhone"
                type="text"
                placeholder="Primary phone (auto E.164)"
                value={newPhone}
                onChange={(e) => setNewPhone(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
              />
              <input
                id="contact-create-alt-phone"
                name="altPhone"
                type="text"
                placeholder="Secondary phone (optional)"
                value={newAltPhone}
                onChange={(e) => setNewAltPhone(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
              />
              <input
                id="contact-create-email"
                name="email"
                type="email"
                placeholder="Email"
                value={newEmail}
                onChange={(e) => setNewEmail(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
              />
              <input
                id="contact-create-company"
                name="company"
                type="text"
                placeholder="Company"
                value={newCompany}
                onChange={(e) => setNewCompany(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
              />
              <input
                id="contact-create-source"
                name="source"
                type="text"
                placeholder="Lead source (e.g. Website, Inbound)"
                value={newSource}
                onChange={(e) => setNewSource(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
              />
              <select
                id="contact-create-lead-status"
                name="leadStatus"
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
              {canFilterByOwner && members.length > 0 && (
                <select
                  id="contact-create-owner"
                  name="ownerUserId"
                  aria-label="Assign owner"
                  value={newOwnerId}
                  onChange={(e) => setNewOwnerId(e.target.value)}
                  className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs text-slate-900"
                >
                  <option value="">Assign Owner (default: You)</option>
                  {members.map((m) => (
                    <option key={m.userId} value={m.userId}>
                      {m.fullName}
                    </option>
                  ))}
                </select>
              )}
              <input
                id="contact-create-tags"
                name="tags"
                type="text"
                placeholder="Tags (comma-separated)"
                value={newTags}
                onChange={(e) => setNewTags(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-xs text-slate-900"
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
                id="contacts-search"
                name="search"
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
              id="contacts-lead-status-filter"
              name="leadStatusFilter"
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
                id="contacts-owner-filter"
                name="ownerFilter"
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

            <select
              id="contacts-sort-by"
              name="sortBy"
              aria-label="Sort contacts by"
              value={`${sortBy}:${sortDir}`}
              onChange={(e) => {
                const [field = "updatedAt", dir = "desc"] = e.target.value.split(":");
                setSortBy(field);
                setSortDir(dir === "asc" ? "asc" : "desc");
                setPage(0);
              }}
              className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
            >
              <option value="updatedAt:desc">Recently Updated</option>
              <option value="createdAt:desc">Newest Created</option>
              <option value="fullName:asc">Name (A-Z)</option>
            </select>

            {(search || leadStatusFilter || ownerFilter) && (
              <button
                type="button"
                onClick={handleClearFilters}
                className="text-xs font-medium text-slate-600 underline hover:text-slate-900"
              >
                Clear Filters
              </button>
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
              <table className="min-w-full text-left text-xs">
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
                      <td className="whitespace-nowrap px-4 py-3 font-mono text-slate-700">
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
                      <td className="whitespace-nowrap px-4 py-3 text-slate-500">
                        {formatInOrgTimezone(c.updatedAt, orgTimezone)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>

              <div className="flex items-center justify-between border-t border-slate-200 px-4 py-3 text-xs text-slate-600">
                <span>
                  Page {data.page + 1} of {Math.max(1, data.totalPages)} ({data.totalElements}{" "}
                  contacts)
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

        {/* Contact Detail Slide-Over Drawer */}
        {(loadingDetail || selectedDetail) && (
          <div className="fixed inset-0 z-40 flex justify-end">
            <div
              className="fixed inset-0 bg-slate-900/40"
              onClick={() => setSelectedDetail(null)}
            />
            <section
              role="dialog"
              aria-modal="true"
              aria-label="Contact detail"
              className="relative z-10 h-full w-full max-w-2xl overflow-y-auto border-l border-slate-200 bg-white p-6 shadow-2xl"
            >
              <div className="flex items-center justify-between border-b border-slate-200 pb-4">
                <div>
                  <h2 className="text-base font-semibold text-slate-900">
                    {selectedDetail ? selectedDetail.fullName : "Contact Profile"}
                  </h2>
                  {selectedDetail && (
                    <div className="mt-1 flex flex-wrap gap-3 text-xs">
                      <Link
                        href="/follow-ups"
                        className="font-medium text-sky-700 hover:underline"
                      >
                        Schedule Follow-up
                      </Link>
                      <Link
                        href="/opportunities"
                        className="font-medium text-sky-700 hover:underline"
                      >
                        Create Deal
                      </Link>
                    </div>
                  )}
                </div>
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
                <p className="mt-4 text-xs text-slate-600">Loading contact timeline...</p>
              ) : (
                <div className="mt-4 space-y-5 text-xs">
                  {selectedDetail.duplicateCandidates.length > 0 && (
                    <div className="rounded-lg border border-amber-300 bg-amber-50 p-4 text-amber-950">
                      <div className="flex items-center gap-2 font-semibold">
                        <AlertTriangle className="h-4 w-4" aria-hidden="true" />
                        <span>
                          Potential Duplicate Contacts Detected (
                          {selectedDetail.duplicateCandidates.length})
                        </span>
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
                              onClick={() =>
                                setMergeTarget({ id: dup.id, fullName: dup.fullName })
                              }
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

                  <div>
                    <h3 className="font-semibold text-slate-700">Phone Numbers</h3>
                    <ul className="mt-1 space-y-1">
                      {selectedDetail.phones.map((p) => (
                        <li key={p.id} className="font-mono text-slate-800">
                          {p.label}: {p.phoneNumber}
                          {p.phoneNormalized && p.phoneNormalized !== p.phoneNumber
                            ? ` (${p.phoneNormalized})`
                            : ""}
                          {p.isPrimary && " • Primary"}
                        </li>
                      ))}
                    </ul>
                  </div>

                  <form
                    onSubmit={(e) => void handleUpdateContactProfile(e)}
                    className="space-y-3 rounded-lg border border-slate-200 bg-slate-50 p-4"
                  >
                    <h3 className="font-semibold text-slate-700">
                      Edit Contact Profile, Status &amp; Ownership
                    </h3>
                    <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
                      <input
                        id="contact-edit-name"
                        name="editFullName"
                        type="text"
                        required
                        placeholder="Full name"
                        value={editFullName}
                        onChange={(e) => setEditFullName(e.target.value)}
                        className="rounded border border-slate-300 bg-white px-2.5 py-1.5 text-slate-900"
                      />
                      <input
                        id="contact-edit-company"
                        name="editCompany"
                        type="text"
                        placeholder="Company"
                        value={editCompany}
                        onChange={(e) => setEditCompany(e.target.value)}
                        className="rounded border border-slate-300 bg-white px-2.5 py-1.5 text-slate-900"
                      />
                      <input
                        id="contact-edit-email"
                        name="editEmail"
                        type="email"
                        placeholder="Email"
                        value={editEmail}
                        onChange={(e) => setEditEmail(e.target.value)}
                        className="rounded border border-slate-300 bg-white px-2.5 py-1.5 text-slate-900"
                      />
                      <input
                        id="contact-edit-source"
                        name="editSource"
                        type="text"
                        placeholder="Lead source"
                        value={editSource}
                        onChange={(e) => setEditSource(e.target.value)}
                        className="rounded border border-slate-300 bg-white px-2.5 py-1.5 text-slate-900"
                      />
                      <input
                        id="contact-edit-tags"
                        name="editTags"
                        type="text"
                        placeholder="Tags (comma-separated)"
                        value={editTags}
                        onChange={(e) => setEditTags(e.target.value)}
                        className="rounded border border-slate-300 bg-white px-2.5 py-1.5 text-slate-900 sm:col-span-2"
                      />
                      <select
                        id="contact-edit-lead-status"
                        name="editLeadStatus"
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
                          id="contact-edit-owner"
                          name="editOwnerId"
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
                    </div>
                    <button
                      type="submit"
                      disabled={savingProfile}
                      className="rounded bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-60"
                    >
                      {savingProfile ? "Saving..." : "Save Contact"}
                    </button>
                  </form>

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
                      id="contact-note-input"
                      name="noteBody"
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
                              {item.detail ? formatTimelineDetail(item.detail, orgTimezone) : ""}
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
          </div>
        )}

        <ConfirmActionModal
          open={Boolean(mergeTarget)}
          title={
            mergeTarget ? `Merge Duplicate Contact "${mergeTarget.fullName}"?` : "Merge Contact"
          }
          description={`Calls, phones, notes, follow-ups, and deals will transfer to "${selectedDetail?.fullName ?? ""}" with a full audit trail.`}
          confirmLabel="Confirm Merge"
          tone="warning"
          busy={Boolean(mergingId)}
          reasonLabel="Merge Audit Reason"
          reasonPlaceholder={mergeReason}
          onConfirm={(r) => handleConfirmMerge(r)}
          onCancel={() => {
            setMergeTarget(null);
            setMergeReason("Verified duplicate customer record");
          }}
        />
      </div>
    </AppShell>
  );
}
