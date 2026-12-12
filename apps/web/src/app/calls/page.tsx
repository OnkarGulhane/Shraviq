"use client";

import Link from "next/link";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  ArrowUpDown,
  Columns3,
  Download,
  Eye,
  Plus,
  RotateCcw,
  Search,
  X,
} from "lucide-react";
import { AppShell } from "@/components/AppShell";
import { ErrorAlert, type ErrorAlertState, toErrorAlert } from "@/components/ErrorAlert";
import {
  type CallDetailView,
  type CallLogItem,
  type CallLogsPageResponse,
  type CallType,
  type ContactSummaryView,
  type DeviceView,
  type LeadStatusView,
  type MemberView,
  type NoteView,
  addCallAmendment,
  addCallNote,
  createContact,
  createFollowUp,
  exportCallLogsCsvBlob,
  fetchCallDetail,
  fetchCallEvents,
  linkCallContact,
  listCallNotes,
  listContacts,
  listDevices,
  listLeadStatuses,
  listMembers,
  updateCallLeadStatus,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";
import {
  formatDuration,
  formatInOrgTimezone,
  orgDateRangeBoundaryToUtcIso,
  orgLocalDateTimeToUtcIso,
} from "@/lib/format";

type ColumnKey =
  | "action"
  | "date"
  | "callType"
  | "phoneNumber"
  | "contact"
  | "employee"
  | "duration"
  | "source"
  | "device"
  | "recording"
  | "leadStatus"
  | "followUp"
  | "notes"
  | "dealStatus";

const DEFAULT_VISIBLE_COLUMNS: Record<ColumnKey, boolean> = {
  action: true,
  date: true,
  callType: true,
  phoneNumber: true,
  contact: true,
  employee: true,
  duration: true,
  source: true,
  device: true,
  recording: true,
  leadStatus: true,
  followUp: true,
  notes: true,
  dealStatus: true,
};

const COLUMN_LABELS: Record<ColumnKey, string> = {
  action: "Action",
  date: "Date",
  callType: "Call Type",
  phoneNumber: "Phone Number",
  contact: "Contact",
  employee: "Employee",
  duration: "Duration",
  source: "Source",
  device: "Device",
  recording: "Recording",
  leadStatus: "Lead Status",
  followUp: "Follow-up",
  notes: "Notes",
  dealStatus: "Deal Status",
};

export default function CallLogsPage() {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const activeMembership = user?.memberships.find((m) => m.organizationId === orgId);
  const orgTimezone = activeMembership?.timezone ?? "Asia/Kolkata";

  const canReadCalls =
    hasCapability("calls.read.own") ||
    hasCapability("calls.read.team") ||
    hasCapability("calls.read.organization");
  const canFilterEmployees =
    hasCapability("calls.read.organization") || hasCapability("calls.read.team");
  const canExport = hasCapability("exports.create");
  const canAmend =
    hasCapability("calls.read.organization") || hasCapability("calls.read.team");
  const canManageContacts = hasCapability("contacts.manage");
  const canManageFollowUps = hasCapability("followups.manage");

  const [data, setData] = useState<CallLogsPageResponse | null>(null);
  const [devices, setDevices] = useState<DeviceView[]>([]);
  const [members, setMembers] = useState<MemberView[]>([]);

  // Filters & table state
  const [searchInput, setSearchInput] = useState("");
  const [search, setSearch] = useState("");
  const [fromDate, setFromDate] = useState("");
  const [toDate, setToDate] = useState("");
  const [employeeId, setEmployeeId] = useState("");
  const [callType, setCallType] = useState<CallType | "">("");
  const [deviceId, setDeviceId] = useState("");
  const [recordingFilter, setRecordingFilter] = useState<"" | "true" | "false">("");
  const [leadStatusFilter, setLeadStatusFilter] = useState("");
  const [dealStatusFilter, setDealStatusFilter] = useState("");
  const [page, setPage] = useState(0);
  const [sortBy, setSortBy] = useState("eventTimestamp");
  const [sortDir, setSortDir] = useState<"asc" | "desc">("desc");
  const [visibleColumns, setVisibleColumns] = useState<Record<ColumnKey, boolean>>(
    DEFAULT_VISIBLE_COLUMNS,
  );
  const [showColumnMenu, setShowColumnMenu] = useState(false);
  const columnMenuRef = useRef<HTMLDivElement>(null);

  // Detail, CRM actions & amendment drawer state
  const [selectedCall, setSelectedCall] = useState<CallDetailView | null>(null);
  const [loadingDetail, setLoadingDetail] = useState(false);
  const [crmContacts, setCrmContacts] = useState<ContactSummaryView[]>([]);
  const [leadStatuses, setLeadStatuses] = useState<LeadStatusView[]>([]);
  const [callNotes, setCallNotes] = useState<NoteView[]>([]);
  const [selectedContactId, setSelectedContactId] = useState("");
  const [selectedLeadStatus, setSelectedLeadStatus] = useState("");
  const [showQuickCreateContact, setShowQuickCreateContact] = useState(false);
  const [quickContactName, setQuickContactName] = useState("");
  const [quickContactCompany, setQuickContactCompany] = useState("");
  const [creatingContact, setCreatingContact] = useState(false);
  const [newCallNote, setNewCallNote] = useState("");
  const [followUpTitle, setFollowUpTitle] = useState("");
  const [followUpDue, setFollowUpDue] = useState("");
  const [crmFeedback, setCrmFeedback] = useState<string | null>(null);
  const [amendField, setAmendField] = useState("notesCorrection");
  const [amendValue, setAmendValue] = useState("");
  const [amendReason, setAmendReason] = useState("");
  const [submittingAmendment, setSubmittingAmendment] = useState(false);

  const [loading, setLoading] = useState(true);
  const [exporting, setExporting] = useState(false);
  const [error, setError] = useState<ErrorAlertState | null>(null);

  // Close Columns popover on outside click / Escape, and close detail drawer on Escape
  useEffect(() => {
    const onMouseDown = (event: MouseEvent) => {
      if (
        showColumnMenu &&
        columnMenuRef.current &&
        !columnMenuRef.current.contains(event.target as Node)
      ) {
        setShowColumnMenu(false);
      }
    };
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        if (showColumnMenu) setShowColumnMenu(false);
        else if (selectedCall || loadingDetail) setSelectedCall(null);
      }
    };
    document.addEventListener("mousedown", onMouseDown);
    window.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("mousedown", onMouseDown);
      window.removeEventListener("keydown", onKeyDown);
    };
  }, [loadingDetail, selectedCall, showColumnMenu]);

  const filterParams = useMemo(
    () => ({
      search: search || undefined,
      from: fromDate
        ? orgDateRangeBoundaryToUtcIso(fromDate, "start", orgTimezone) || undefined
        : undefined,
      to: toDate
        ? orgDateRangeBoundaryToUtcIso(toDate, "end", orgTimezone) || undefined
        : undefined,
      employeeId: employeeId || undefined,
      callType: callType || undefined,
      deviceId: deviceId || undefined,
      recordingAvailable:
        recordingFilter === "" ? undefined : recordingFilter === "true",
      leadStatus: leadStatusFilter || undefined,
      dealStatus: dealStatusFilter || undefined,
      page,
      size: 20,
      sortBy,
      sortDir,
    }),
    [
      callType,
      dealStatusFilter,
      deviceId,
      employeeId,
      fromDate,
      leadStatusFilter,
      orgTimezone,
      page,
      recordingFilter,
      search,
      sortBy,
      sortDir,
      toDate,
    ],
  );

  const loadCalls = useCallback(async () => {
    if (!accessToken || !orgId || !canReadCalls) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const response = await fetchCallEvents(
        apiBaseUrl,
        accessToken,
        orgId,
        filterParams,
      );
      setData(response);
    } catch (err) {
      setError(toErrorAlert(err, "Unable to load call logs"));
    } finally {
      setLoading(false);
    }
  }, [accessToken, apiBaseUrl, canReadCalls, filterParams, orgId]);

  useEffect(() => {
    void loadCalls();
  }, [loadCalls]);

  useEffect(() => {
    if (!accessToken || !orgId || !canReadCalls) return;
    void Promise.all([
      listDevices(apiBaseUrl, accessToken, orgId).catch(() => []),
      canFilterEmployees
        ? listMembers(apiBaseUrl, accessToken, orgId).catch(() => [])
        : Promise.resolve([]),
      canManageContacts
        ? listContacts(apiBaseUrl, accessToken, orgId, { size: 100 }).catch(() => ({
            items: [],
          }))
        : Promise.resolve({ items: [] }),
      canManageContacts
        ? listLeadStatuses(apiBaseUrl, accessToken, orgId).catch(() => [])
        : Promise.resolve([]),
    ]).then(([devs, mems, contactsRes, statusList]) => {
      setDevices(devs);
      setMembers(mems);
      setCrmContacts(contactsRes.items);
      setLeadStatuses(statusList);
    });
  }, [accessToken, apiBaseUrl, canFilterEmployees, canManageContacts, canReadCalls, orgId]);

  const handleClearFilters = () => {
    setSearchInput("");
    setSearch("");
    setFromDate("");
    setToDate("");
    setEmployeeId("");
    setCallType("");
    setDeviceId("");
    setRecordingFilter("");
    setLeadStatusFilter("");
    setDealStatusFilter("");
    setPage(0);
  };

  const handleResetLayout = () => {
    setVisibleColumns(DEFAULT_VISIBLE_COLUMNS);
    setSortBy("eventTimestamp");
    setSortDir("desc");
    setPage(0);
  };

  const toggleSort = (column: string) => {
    if (sortBy === column) {
      setSortDir((prev) => (prev === "desc" ? "asc" : "desc"));
    } else {
      setSortBy(column);
      setSortDir("desc");
    }
    setPage(0);
  };

  const handleExport = async () => {
    if (!accessToken || !orgId) return;
    setExporting(true);
    setError(null);
    try {
      const blob = await exportCallLogsCsvBlob(
        apiBaseUrl,
        accessToken,
        orgId,
        filterParams,
      );
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement("a");
      anchor.href = url;
      anchor.download = "call-logs.csv";
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
      URL.revokeObjectURL(url);
    } catch (err) {
      setError(toErrorAlert(err, "Unable to export CSV"));
    } finally {
      setExporting(false);
    }
  };

  const openDetail = async (item: CallLogItem) => {
    if (!accessToken || !orgId) return;
    setLoadingDetail(true);
    setError(null);
    setCrmFeedback(null);
    setShowQuickCreateContact(false);
    try {
      const [detail, notes] = await Promise.all([
        fetchCallDetail(apiBaseUrl, accessToken, orgId, item.id),
        listCallNotes(apiBaseUrl, accessToken, orgId, item.id).catch(() => []),
      ]);
      setSelectedCall(detail);
      setSelectedContactId(detail.contactId ?? "");
      setSelectedLeadStatus(detail.leadStatus ?? "");
      setCallNotes(notes);
    } catch (err) {
      setError(toErrorAlert(err, "Unable to load call detail"));
    } finally {
      setLoadingDetail(false);
    }
  };

  const handleLinkContact = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !selectedCall || !selectedContactId) return;
    setError(null);
    setCrmFeedback(null);
    try {
      await linkCallContact(apiBaseUrl, accessToken, orgId, selectedCall.id, selectedContactId);
      setCrmFeedback("Contact associated with call.");
      const refreshed = await fetchCallDetail(apiBaseUrl, accessToken, orgId, selectedCall.id);
      setSelectedCall(refreshed);
      setSelectedLeadStatus(refreshed.leadStatus ?? "");
      await loadCalls();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to link contact"));
    }
  };

  const handleQuickCreateContact = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !selectedCall || !quickContactName.trim()) return;
    setCreatingContact(true);
    setError(null);
    setCrmFeedback(null);
    try {
      const phones = selectedCall.phoneMasked
        ? []
        : [{ label: "MOBILE", phoneNumber: selectedCall.phoneNumber, isPrimary: true }];
      const created = await createContact(apiBaseUrl, accessToken, orgId, {
        fullName: quickContactName.trim(),
        company: quickContactCompany.trim() || undefined,
        phones,
        leadStatus: "NEW",
      });
      await linkCallContact(apiBaseUrl, accessToken, orgId, selectedCall.id, created.id);
      const refreshedList = await listContacts(apiBaseUrl, accessToken, orgId, { size: 100 }).catch(
        () => ({ items: crmContacts }),
      );
      setCrmContacts(refreshedList.items);
      const refreshed = await fetchCallDetail(apiBaseUrl, accessToken, orgId, selectedCall.id);
      setSelectedCall(refreshed);
      setSelectedContactId(created.id);
      setSelectedLeadStatus(refreshed.leadStatus ?? "NEW");
      setShowQuickCreateContact(false);
      setQuickContactName("");
      setQuickContactCompany("");
      setCrmFeedback(`Created "${created.fullName}" and linked to this call.`);
      await loadCalls();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to create and link contact"));
    } finally {
      setCreatingContact(false);
    }
  };

  const handleUpdateCallLead = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !selectedCall || !selectedLeadStatus) return;
    setError(null);
    setCrmFeedback(null);
    try {
      await updateCallLeadStatus(
        apiBaseUrl,
        accessToken,
        orgId,
        selectedCall.id,
        selectedLeadStatus,
      );
      setCrmFeedback("Lead status updated.");
      const refreshed = await fetchCallDetail(apiBaseUrl, accessToken, orgId, selectedCall.id);
      setSelectedCall(refreshed);
      await loadCalls();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to update lead status"));
    }
  };

  const handleAddCallNoteSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !selectedCall || !newCallNote.trim()) return;
    setError(null);
    setCrmFeedback(null);
    try {
      await addCallNote(apiBaseUrl, accessToken, orgId, selectedCall.id, newCallNote.trim());
      setNewCallNote("");
      setCrmFeedback("Note added to call.");
      const [refreshed, notes] = await Promise.all([
        fetchCallDetail(apiBaseUrl, accessToken, orgId, selectedCall.id),
        listCallNotes(apiBaseUrl, accessToken, orgId, selectedCall.id).catch(() => []),
      ]);
      setSelectedCall(refreshed);
      setCallNotes(notes);
      await loadCalls();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to add note"));
    }
  };

  const handleCreateCallFollowUp = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !selectedCall || !followUpTitle.trim() || !followUpDue) return;
    setError(null);
    setCrmFeedback(null);
    try {
      const dueAtUtc = orgLocalDateTimeToUtcIso(followUpDue, orgTimezone);
      await createFollowUp(apiBaseUrl, accessToken, orgId, {
        callEventId: selectedCall.id,
        contactId: selectedCall.contactId ?? undefined,
        title: followUpTitle.trim(),
        dueAt: dueAtUtc,
      });
      setFollowUpTitle("");
      setFollowUpDue("");
      setCrmFeedback(`Follow-up scheduled in ${orgTimezone}.`);
      await loadCalls();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to schedule follow-up"));
    }
  };

  const handleAddAmendment = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !selectedCall) return;
    setSubmittingAmendment(true);
    setError(null);
    try {
      await addCallAmendment(apiBaseUrl, accessToken, orgId, selectedCall.id, {
        fieldName: amendField,
        amendedValue: amendValue,
        reason: amendReason,
      });
      setAmendValue("");
      setAmendReason("");
      const refreshed = await fetchCallDetail(
        apiBaseUrl,
        accessToken,
        orgId,
        selectedCall.id,
      );
      setSelectedCall(refreshed);
    } catch (err) {
      setError(toErrorAlert(err, "Unable to save amendment"));
    } finally {
      setSubmittingAmendment(false);
    }
  };

  if (!loading && !canReadCalls) {
    return (
      <AppShell>
        <div
          role="alert"
          className="rounded-xl border border-amber-300 bg-amber-50 p-6 text-sm text-amber-950"
        >
          <strong>Permission Denied:</strong> Your role does not include access to Call Logs.
        </div>
      </AppShell>
    );
  }

  return (
    <AppShell>
      <div className="space-y-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h1 className="text-2xl font-bold text-slate-900">Call Logs</h1>
            <p className="mt-1 text-xs text-slate-600">
              Showing timestamps in <strong>{orgTimezone}</strong>
              {data?.phoneMaskingApplied && " • Phone masking enabled for your role"}
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <div className="relative" ref={columnMenuRef}>
              <button
                type="button"
                aria-expanded={showColumnMenu}
                onClick={() => setShowColumnMenu((s) => !s)}
                className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
              >
                <Columns3 className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Columns</span>
              </button>
              {showColumnMenu && (
                <div className="absolute right-0 z-20 mt-1 w-48 rounded-lg border border-slate-200 bg-white p-2 shadow-lg">
                  {(Object.keys(COLUMN_LABELS) as ColumnKey[]).map((key) => (
                    <label
                      key={key}
                      className="flex cursor-pointer items-center gap-2 rounded px-2 py-1 text-xs text-slate-700 hover:bg-slate-50"
                    >
                      <input
                        id={`col-toggle-${key}`}
                        name={`col_${key}`}
                        type="checkbox"
                        checked={visibleColumns[key]}
                        onChange={(e) =>
                          setVisibleColumns((prev) => ({
                            ...prev,
                            [key]: e.target.checked,
                          }))
                        }
                      />
                      <span>{COLUMN_LABELS[key]}</span>
                    </label>
                  ))}
                </div>
              )}
            </div>

            <button
              type="button"
              onClick={handleResetLayout}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
            >
              <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Reset Layout</span>
            </button>

            {canExport && (
              <button
                type="button"
                disabled={exporting}
                onClick={() => void handleExport()}
                className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-60"
              >
                <Download className="h-3.5 w-3.5" aria-hidden="true" />
                <span>{exporting ? "Exporting..." : "Export CSV"}</span>
              </button>
            )}
          </div>
        </div>

        {/* Filters bar */}
        <section className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
            <form
              onSubmit={(e) => {
                e.preventDefault();
                setPage(0);
                setSearch(searchInput.trim());
              }}
              className="flex gap-1.5"
            >
              <div className="relative flex-1">
                <Search
                  className="pointer-events-none absolute left-2.5 top-2.5 h-3.5 w-3.5 text-slate-400"
                  aria-hidden="true"
                />
                <input
                  id="calls-search"
                  name="search"
                  type="text"
                  aria-label="Search phone number or contact"
                  placeholder="Search phone or contact"
                  value={searchInput}
                  onChange={(e) => setSearchInput(e.target.value)}
                  className="w-full rounded-lg border border-slate-300 py-1.5 pl-8 pr-2 text-xs text-slate-900"
                />
              </div>
              <button
                type="submit"
                className="rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
              >
                Go
              </button>
            </form>

            <div className="flex items-center gap-1.5">
              <input
                id="calls-from-date"
                name="fromDate"
                type="date"
                aria-label="From date"
                value={fromDate}
                onChange={(e) => {
                  setPage(0);
                  setFromDate(e.target.value);
                }}
                className="w-full rounded-lg border border-slate-300 px-2 py-1.5 text-xs text-slate-900"
              />
              <span className="text-xs text-slate-400">to</span>
              <input
                id="calls-to-date"
                name="toDate"
                type="date"
                aria-label="To date"
                value={toDate}
                onChange={(e) => {
                  setPage(0);
                  setToDate(e.target.value);
                }}
                className="w-full rounded-lg border border-slate-300 px-2 py-1.5 text-xs text-slate-900"
              />
            </div>

            <select
              id="calls-call-type"
              name="callType"
              aria-label="Filter by call type"
              value={callType}
              onChange={(e) => {
                setPage(0);
                setCallType(e.target.value as CallType | "");
              }}
              className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
            >
              <option value="">All Call Types</option>
              <option value="INCOMING">Incoming</option>
              <option value="OUTGOING">Outgoing</option>
              <option value="MISSED">Missed</option>
              <option value="REJECTED">Rejected</option>
              <option value="BLOCKED">Blocked</option>
              <option value="UNKNOWN">Unknown</option>
            </select>

            <div className="flex gap-2">
              {canFilterEmployees && (
                <select
                  id="calls-employee"
                  name="employeeId"
                  aria-label="Filter by employee"
                  value={employeeId}
                  onChange={(e) => {
                    setPage(0);
                    setEmployeeId(e.target.value);
                  }}
                  className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
                >
                  <option value="">All Employees</option>
                  {members.map((m) => (
                    <option key={m.userId} value={m.userId}>
                      {m.fullName}
                    </option>
                  ))}
                </select>
              )}

              <select
                id="calls-device"
                name="deviceId"
                aria-label="Filter by device"
                value={deviceId}
                onChange={(e) => {
                  setPage(0);
                  setDeviceId(e.target.value);
                }}
                className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
              >
                <option value="">All Devices</option>
                {devices.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.model}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="mt-3 flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap items-center gap-2">
              <select
                id="calls-recording-filter"
                name="recordingFilter"
                aria-label="Filter by recording availability"
                value={recordingFilter}
                onChange={(e) => {
                  setPage(0);
                  setRecordingFilter(e.target.value as "" | "true" | "false");
                }}
                className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
              >
                <option value="">All Recording States</option>
                <option value="true">Recording Available</option>
                <option value="false">Metadata Only</option>
              </select>

              <select
                id="calls-lead-status-filter"
                name="leadStatusFilter"
                aria-label="Filter by lead status"
                value={leadStatusFilter}
                onChange={(e) => {
                  setPage(0);
                  setLeadStatusFilter(e.target.value);
                }}
                className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
              >
                <option value="">All Lead Statuses</option>
                {leadStatuses.map((s) => (
                  <option key={s.id} value={s.code}>
                    {s.label}
                  </option>
                ))}
              </select>

              <select
                id="calls-deal-status-filter"
                name="dealStatusFilter"
                aria-label="Filter by deal status"
                value={dealStatusFilter}
                onChange={(e) => {
                  setPage(0);
                  setDealStatusFilter(e.target.value);
                }}
                className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
              >
                <option value="">All Deal Statuses</option>
                <option value="OPEN">Open</option>
                <option value="CLOSED_WON">Closed Won</option>
                <option value="CLOSED_LOST">Closed Lost</option>
                <option value="REOPENED">Reopened</option>
              </select>
            </div>

            <button
              type="button"
              onClick={handleClearFilters}
              className="text-xs font-medium text-slate-600 underline hover:text-slate-900"
            >
              Clear Filters
            </button>
          </div>
        </section>

        <ErrorAlert error={error} onDismiss={() => setError(null)} />

        <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
          {loading ? (
            <div role="status" className="p-6 text-sm text-slate-600">
              Loading call logs...
            </div>
          ) : !data || data.items.length === 0 ? (
            <div className="p-8 text-center text-sm text-slate-600">
              {!data?.hasEnrolledDevice ? (
                <div className="space-y-2">
                  <p className="font-semibold text-slate-900">
                    No Android device has synchronized yet.
                  </p>
                  <p className="text-xs text-slate-500">
                    Pair an Android device to start capturing permitted call events.
                  </p>
                  <Link
                    href="/org/devices"
                    className="inline-block rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800"
                  >
                    Pair Android Device
                  </Link>
                </div>
              ) : (
                <p>No calls match your selected date range or filters.</p>
              )}
            </div>
          ) : (
            <>
              <table className="min-w-full text-left text-xs">
                <thead className="border-b border-slate-200 bg-slate-50 uppercase text-slate-600">
                  <tr>
                    {visibleColumns.action && <th className="whitespace-nowrap px-3 py-3">Action</th>}
                    {visibleColumns.date && (
                      <th className="whitespace-nowrap px-3 py-3">
                        <button
                          type="button"
                          onClick={() => toggleSort("eventTimestamp")}
                          className="inline-flex items-center gap-1 font-semibold"
                        >
                          <span>Date</span>
                          <ArrowUpDown className="h-3 w-3" aria-hidden="true" />
                        </button>
                      </th>
                    )}
                    {visibleColumns.callType && (
                      <th className="whitespace-nowrap px-3 py-3">
                        <button
                          type="button"
                          onClick={() => toggleSort("callType")}
                          className="inline-flex items-center gap-1 font-semibold"
                        >
                          <span>Call Type</span>
                          <ArrowUpDown className="h-3 w-3" aria-hidden="true" />
                        </button>
                      </th>
                    )}
                    {visibleColumns.phoneNumber && (
                      <th className="whitespace-nowrap px-3 py-3">
                        <button
                          type="button"
                          onClick={() => toggleSort("phoneOriginal")}
                          className="inline-flex items-center gap-1 font-semibold"
                        >
                          <span>Phone Number</span>
                          <ArrowUpDown className="h-3 w-3" aria-hidden="true" />
                        </button>
                      </th>
                    )}
                    {visibleColumns.contact && <th className="whitespace-nowrap px-3 py-3">Contact</th>}
                    {visibleColumns.employee && <th className="whitespace-nowrap px-3 py-3">Employee</th>}
                    {visibleColumns.duration && (
                      <th className="whitespace-nowrap px-3 py-3">
                        <button
                          type="button"
                          onClick={() => toggleSort("durationSeconds")}
                          className="inline-flex items-center gap-1 font-semibold"
                        >
                          <span>Duration</span>
                          <ArrowUpDown className="h-3 w-3" aria-hidden="true" />
                        </button>
                      </th>
                    )}
                    {visibleColumns.source && <th className="whitespace-nowrap px-3 py-3">Source</th>}
                    {visibleColumns.device && <th className="whitespace-nowrap px-3 py-3">Device</th>}
                    {visibleColumns.recording && <th className="whitespace-nowrap px-3 py-3">Recording</th>}
                    {visibleColumns.leadStatus && <th className="whitespace-nowrap px-3 py-3">Lead Status</th>}
                    {visibleColumns.followUp && <th className="whitespace-nowrap px-3 py-3">Follow-up</th>}
                    {visibleColumns.notes && <th className="whitespace-nowrap px-3 py-3">Notes</th>}
                    {visibleColumns.dealStatus && <th className="whitespace-nowrap px-3 py-3">Deal Status</th>}
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200">
                  {data.items.map((item) => (
                    <tr key={item.id} className="hover:bg-slate-50">
                      {visibleColumns.action && (
                        <td className="whitespace-nowrap px-3 py-2.5">
                          <button
                            type="button"
                            onClick={() => void openDetail(item)}
                            className="inline-flex items-center gap-1 rounded border border-slate-300 px-2 py-1 text-xs font-medium text-slate-700 hover:bg-white"
                          >
                            <Eye className="h-3 w-3" aria-hidden="true" />
                            <span>View</span>
                          </button>
                        </td>
                      )}
                      {visibleColumns.date && (
                        <td className="whitespace-nowrap px-3 py-2.5 text-slate-700">
                          {formatInOrgTimezone(item.eventTimestamp, orgTimezone)}
                        </td>
                      )}
                      {visibleColumns.callType && (
                        <td className="whitespace-nowrap px-3 py-2.5 font-semibold text-slate-800">
                          {item.callType}
                        </td>
                      )}
                      {visibleColumns.phoneNumber && (
                        <td className="whitespace-nowrap px-3 py-2.5 font-mono text-slate-900">
                          {item.phoneNumber}
                        </td>
                      )}
                      {visibleColumns.contact && (
                        <td className="whitespace-nowrap px-3 py-2.5 text-slate-600">
                          {item.contactName ?? "Unmatched"}
                        </td>
                      )}
                      {visibleColumns.employee && (
                        <td className="whitespace-nowrap px-3 py-2.5 text-slate-800">
                          {item.employeeName}
                        </td>
                      )}
                      {visibleColumns.duration && (
                        <td className="whitespace-nowrap px-3 py-2.5 font-mono text-slate-700">
                          {formatDuration(item.durationSeconds)}
                        </td>
                      )}
                      {visibleColumns.source && (
                        <td className="whitespace-nowrap px-3 py-2.5 text-slate-600">
                          {item.source ?? "—"}
                        </td>
                      )}
                      {visibleColumns.device && (
                        <td className="whitespace-nowrap px-3 py-2.5 text-slate-600">
                          {item.deviceModel}
                        </td>
                      )}
                      {visibleColumns.recording && (
                        <td className="whitespace-nowrap px-3 py-2.5 text-slate-600">
                          {item.recordingAvailable ? (
                            <Link
                              href={`/recordings?callEventId=${item.id}`}
                              className="font-medium text-sky-700 underline hover:text-sky-900"
                            >
                              Available
                            </Link>
                          ) : (
                            "Unavailable"
                          )}
                        </td>
                      )}
                      {visibleColumns.leadStatus && (
                        <td className="whitespace-nowrap px-3 py-2.5 text-slate-500">
                          {item.leadStatus ?? "—"}
                        </td>
                      )}
                      {visibleColumns.followUp && (
                        <td className="whitespace-nowrap px-3 py-2.5 text-slate-500">
                          {item.nextFollowUpAt
                            ? formatInOrgTimezone(item.nextFollowUpAt, orgTimezone)
                            : "—"}
                        </td>
                      )}
                      {visibleColumns.notes && (
                        <td className="max-w-xs truncate px-3 py-2.5 text-slate-500">
                          {item.notesPreview ?? "—"}
                        </td>
                      )}
                      {visibleColumns.dealStatus && (
                        <td className="whitespace-nowrap px-3 py-2.5 text-slate-500">
                          {item.dealStatus ?? "—"}
                        </td>
                      )}
                    </tr>
                  ))}
                </tbody>
              </table>

              <div className="flex items-center justify-between border-t border-slate-200 px-4 py-3 text-xs text-slate-600">
                <span>
                  Page {data.page + 1} of {Math.max(1, data.totalPages)} ({data.totalElements}{" "}
                  calls)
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

        {/* Slide-Over Call Detail & Amendments Drawer */}
        {(loadingDetail || selectedCall) && (
          <div className="fixed inset-0 z-40 flex justify-end">
            <div
              className="fixed inset-0 bg-slate-900/40"
              onClick={() => setSelectedCall(null)}
            />
            <section
              role="dialog"
              aria-modal="true"
              aria-label="Call detail"
              className="relative z-10 h-full w-full max-w-2xl overflow-y-auto border-l border-slate-200 bg-white p-6 shadow-2xl"
            >
              <div className="flex items-center justify-between border-b border-slate-200 pb-4">
                <h2 className="text-base font-semibold text-slate-900">
                  Call Detail &amp; Audited Amendments
                </h2>
                <button
                  type="button"
                  aria-label="Close call detail"
                  onClick={() => setSelectedCall(null)}
                  className="rounded p-1 text-slate-500 hover:bg-slate-100"
                >
                  <X className="h-4 w-4" aria-hidden="true" />
                </button>
              </div>

              {loadingDetail || !selectedCall ? (
                <p className="mt-4 text-sm text-slate-600">Loading call detail...</p>
              ) : (
                <div className="mt-4 space-y-5 text-sm">
                  <dl className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                    <div>
                      <dt className="text-xs text-slate-500">Phone Number</dt>
                      <dd className="font-mono font-medium text-slate-900">
                        {selectedCall.phoneNumber}
                      </dd>
                    </div>
                    <div>
                      <dt className="text-xs text-slate-500">Call Type &amp; Duration</dt>
                      <dd className="text-slate-900">
                        {selectedCall.callType} ({formatDuration(selectedCall.durationSeconds)})
                      </dd>
                    </div>
                    <div>
                      <dt className="text-xs text-slate-500">Device &amp; SIM</dt>
                      <dd className="text-slate-900">
                        {selectedCall.deviceModel} (Android {selectedCall.deviceOsVersion}) •{" "}
                        {selectedCall.source ?? "Unknown SIM"}
                      </dd>
                    </div>
                    <div>
                      <dt className="text-xs text-slate-500">Event Timestamp</dt>
                      <dd className="text-slate-800">
                        {formatInOrgTimezone(selectedCall.eventTimestamp, orgTimezone)}
                      </dd>
                    </div>
                    <div>
                      <dt className="text-xs text-slate-500">Client Event UUID</dt>
                      <dd className="break-all font-mono text-xs text-slate-600">
                        {selectedCall.clientEventUuid}
                      </dd>
                    </div>
                    <div>
                      <dt className="text-xs text-slate-500">Recording</dt>
                      <dd className="text-slate-800">
                        {selectedCall.recordingAvailable ? (
                          <Link
                            href={`/recordings?callEventId=${selectedCall.id}`}
                            className="font-medium text-sky-700 underline hover:text-sky-900"
                          >
                            Available — Open Playback &amp; Transcript
                          </Link>
                        ) : (
                          <Link
                            href={`/recordings?callEventId=${selectedCall.id}`}
                            className="text-slate-600 underline hover:text-slate-900"
                          >
                            Unavailable — Upload Audio
                          </Link>
                        )}
                      </dd>
                    </div>
                  </dl>

                  {crmFeedback && (
                    <div
                      role="status"
                      className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-xs text-emerald-900"
                    >
                      {crmFeedback}
                    </div>
                  )}

                  {/* CRM Actions */}
                  <div className="space-y-4 border-t border-slate-200 pt-4 text-xs">
                    <div className="flex items-center justify-between">
                      <h3 className="font-semibold uppercase tracking-wider text-slate-600">
                        CRM Actions, Notes &amp; Follow-up
                      </h3>
                      {canManageContacts && !selectedCall.contactId && (
                        <button
                          type="button"
                          onClick={() => setShowQuickCreateContact((v) => !v)}
                          className="inline-flex items-center gap-1 font-medium text-sky-700 hover:underline"
                        >
                          <Plus className="h-3 w-3" aria-hidden="true" />
                          <span>New Contact from Call</span>
                        </button>
                      )}
                    </div>

                    {showQuickCreateContact && canManageContacts && (
                      <form
                        onSubmit={(e) => void handleQuickCreateContact(e)}
                        className="grid grid-cols-1 gap-2 rounded-lg border border-sky-200 bg-sky-50/70 p-3 sm:grid-cols-3"
                      >
                        <input
                          id="call-quick-contact-name"
                          name="quickContactName"
                          type="text"
                          required
                          placeholder="Contact full name *"
                          value={quickContactName}
                          onChange={(e) => setQuickContactName(e.target.value)}
                          className="rounded border border-slate-300 bg-white px-2.5 py-1.5 text-slate-900"
                        />
                        <input
                          id="call-quick-contact-company"
                          name="quickContactCompany"
                          type="text"
                          placeholder="Company (optional)"
                          value={quickContactCompany}
                          onChange={(e) => setQuickContactCompany(e.target.value)}
                          className="rounded border border-slate-300 bg-white px-2.5 py-1.5 text-slate-900"
                        />
                        <button
                          type="submit"
                          disabled={creatingContact}
                          className="rounded bg-slate-900 px-3 py-1.5 font-medium text-white disabled:opacity-60"
                        >
                          {creatingContact ? "Creating..." : "Create & Link"}
                        </button>
                      </form>
                    )}

                    {canManageContacts && (
                      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                        <form onSubmit={(e) => void handleLinkContact(e)} className="flex gap-2">
                          <select
                            id="call-link-contact"
                            name="selectedContactId"
                            aria-label="Associate contact"
                            value={selectedContactId}
                            onChange={(e) => setSelectedContactId(e.target.value)}
                            className="flex-1 rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-slate-900"
                          >
                            <option value="">Associate contact...</option>
                            {crmContacts.map((c) => (
                              <option key={c.id} value={c.id}>
                                {c.fullName} {c.primaryPhone ? `(${c.primaryPhone})` : ""}
                              </option>
                            ))}
                          </select>
                          <button
                            type="submit"
                            disabled={!selectedContactId}
                            className="rounded-lg bg-slate-900 px-3 py-1.5 font-medium text-white disabled:opacity-50"
                          >
                            Link Contact
                          </button>
                        </form>

                        <form onSubmit={(e) => void handleUpdateCallLead(e)} className="flex gap-2">
                          <select
                            id="call-update-lead-status"
                            name="selectedLeadStatus"
                            aria-label="Update call lead status"
                            value={selectedLeadStatus}
                            onChange={(e) => setSelectedLeadStatus(e.target.value)}
                            className="flex-1 rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-slate-900"
                          >
                            <option value="">Select lead status...</option>
                            {leadStatuses.map((s) => (
                              <option key={s.id} value={s.code}>
                                {s.label}
                              </option>
                            ))}
                          </select>
                          <button
                            type="submit"
                            disabled={!selectedLeadStatus}
                            className="rounded-lg bg-slate-900 px-3 py-1.5 font-medium text-white disabled:opacity-50"
                          >
                            Save Status
                          </button>
                        </form>
                      </div>
                    )}

                    <form onSubmit={(e) => void handleAddCallNoteSubmit(e)} className="flex gap-2">
                      <input
                        id="call-note-input"
                        name="newCallNote"
                        type="text"
                        required
                        placeholder="Add timestamped call note..."
                        value={newCallNote}
                        onChange={(e) => setNewCallNote(e.target.value)}
                        className="flex-1 rounded-lg border border-slate-300 px-2.5 py-1.5 text-slate-900"
                      />
                      <button
                        type="submit"
                        className="rounded-lg bg-slate-900 px-3 py-1.5 font-medium text-white"
                      >
                        Add Note
                      </button>
                    </form>

                    {callNotes.length > 0 && (
                      <ul className="space-y-1.5">
                        {callNotes.map((n) => (
                          <li key={n.id} className="rounded border border-slate-200 bg-slate-50 p-2">
                            <p className="text-slate-900">{n.body}</p>
                            <p className="mt-0.5 text-[11px] text-slate-500">
                              {n.authorName} • {formatInOrgTimezone(n.createdAt, orgTimezone)}
                            </p>
                          </li>
                        ))}
                      </ul>
                    )}

                    {canManageFollowUps && (
                      <form
                        onSubmit={(e) => void handleCreateCallFollowUp(e)}
                        className="grid grid-cols-1 gap-2 sm:grid-cols-3"
                      >
                        <input
                          id="call-followup-title"
                          name="followUpTitle"
                          type="text"
                          required
                          placeholder="Schedule follow-up title..."
                          value={followUpTitle}
                          onChange={(e) => setFollowUpTitle(e.target.value)}
                          className="rounded-lg border border-slate-300 px-2.5 py-1.5 text-slate-900"
                        />
                        <input
                          id="call-followup-due"
                          name="followUpDue"
                          type="datetime-local"
                          aria-label="Call follow-up due date"
                          required
                          value={followUpDue}
                          onChange={(e) => setFollowUpDue(e.target.value)}
                          className="rounded-lg border border-slate-300 px-2.5 py-1.5 text-slate-900"
                        />
                        <button
                          type="submit"
                          className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 font-medium text-slate-800 hover:bg-slate-50"
                        >
                          Create Follow-up
                        </button>
                      </form>
                    )}
                  </div>

                  <div className="border-t border-slate-200 pt-4">
                    <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-600">
                      Audited Amendments ({selectedCall.amendments.length})
                    </h3>
                    {selectedCall.amendments.length === 0 ? (
                      <p className="mt-2 text-xs text-slate-500">
                        No amendments recorded. Original device facts remain unmodified.
                      </p>
                    ) : (
                      <ul className="mt-2 space-y-2">
                        {selectedCall.amendments.map((am) => (
                          <li
                            key={am.id}
                            className="rounded-lg border border-slate-200 bg-slate-50 p-3 text-xs"
                          >
                            <p className="font-medium text-slate-900">
                              {am.fieldName}: {am.previousValue ?? "—"} → {am.amendedValue}
                            </p>
                            <p className="mt-0.5 text-slate-600">
                              Reason: {am.reason} • By {am.amendedByName} at{" "}
                              {formatInOrgTimezone(am.createdAt, orgTimezone)}
                            </p>
                          </li>
                        ))}
                      </ul>
                    )}

                    {canAmend && (
                      <form
                        onSubmit={(e) => void handleAddAmendment(e)}
                        className="mt-4 grid grid-cols-1 gap-2 sm:grid-cols-4"
                      >
                        <select
                          id="call-amend-field"
                          name="amendField"
                          aria-label="Amendment field"
                          value={amendField}
                          onChange={(e) => setAmendField(e.target.value)}
                          className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
                        >
                          <option value="notesCorrection">Notes Correction</option>
                          <option value="callType">Call Type</option>
                          <option value="durationSeconds">Duration (s)</option>
                          <option value="simSource">SIM / Source</option>
                        </select>
                        <input
                          id="call-amend-value"
                          name="amendValue"
                          type="text"
                          required
                          placeholder="Corrected value"
                          value={amendValue}
                          onChange={(e) => setAmendValue(e.target.value)}
                          className="rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs text-slate-900"
                        />
                        <input
                          id="call-amend-reason"
                          name="amendReason"
                          type="text"
                          required
                          placeholder="Audit reason"
                          value={amendReason}
                          onChange={(e) => setAmendReason(e.target.value)}
                          className="rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs text-slate-900"
                        />
                        <button
                          type="submit"
                          disabled={submittingAmendment}
                          className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-60"
                        >
                          {submittingAmendment ? "Saving..." : "Record Amendment"}
                        </button>
                      </form>
                    )}
                  </div>
                </div>
              )}
            </section>
          </div>
        )}
      </div>
    </AppShell>
  );
}
