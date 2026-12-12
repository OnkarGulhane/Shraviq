"use client";

import { useCallback, useEffect, useState } from "react";
import { AppShell } from "@/components/AppShell";
import { ConfirmActionModal } from "@/components/ConfirmActionModal";
import { ErrorAlert, type ErrorAlertState, toErrorAlert } from "@/components/ErrorAlert";
import {
  type InvitationView,
  type MemberView,
  type OrganizationRole,
  type TeamView,
  createInvitation,
  listInvitations,
  listMembers,
  listTeams,
  revokeInvitation,
  updateMember,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";
import { formatInOrgTimezone } from "@/lib/format";

export default function EmployeesPage() {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const activeMembership = user?.memberships.find((m) => m.organizationId === orgId);
  const orgTimezone = activeMembership?.timezone ?? "Asia/Kolkata";
  const canManageMembers = hasCapability("members.manage");
  const canViewTeamMembers = hasCapability("calls.read.team");

  const [members, setMembers] = useState<MemberView[]>([]);
  const [invitations, setInvitations] = useState<InvitationView[]>([]);
  const [teams, setTeams] = useState<TeamView[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<ErrorAlertState | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  const [inviteEmail, setInviteEmail] = useState("");
  const [inviteRole, setInviteRole] = useState<OrganizationRole>("EMPLOYEE");
  const [inviteTeamId, setInviteTeamId] = useState("");
  const [inviting, setInviting] = useState(false);

  const [editingManagedMemberId, setEditingManagedMemberId] = useState<string | null>(
    null,
  );
  const [managedDraftIds, setManagedDraftIds] = useState<string[]>([]);
  const [savingManagedTeams, setSavingManagedTeams] = useState(false);

  const [confirmModal, setConfirmModal] = useState<
    | { type: "deactivate"; member: MemberView }
    | { type: "revokeInvite"; invitation: InvitationView }
    | null
  >(null);
  const [confirmBusy, setConfirmBusy] = useState(false);

  const loadData = useCallback(async () => {
    if (!accessToken || !orgId || (!canManageMembers && !canViewTeamMembers)) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const [membersRes, teamsRes, invitesRes] = await Promise.all([
        listMembers(apiBaseUrl, accessToken, orgId),
        listTeams(apiBaseUrl, accessToken, orgId),
        canManageMembers
          ? listInvitations(apiBaseUrl, accessToken, orgId)
          : Promise.resolve([]),
      ]);
      setMembers(membersRes);
      setTeams(teamsRes);
      setInvitations(invitesRes);
    } catch (err) {
      setError(toErrorAlert(err, "Failed to load members"));
    } finally {
      setLoading(false);
    }
  }, [accessToken, apiBaseUrl, canManageMembers, canViewTeamMembers, orgId]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const handleInvite = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId) return;
    setError(null);
    setFeedback(null);
    setInviting(true);
    try {
      await createInvitation(apiBaseUrl, accessToken, orgId, {
        email: inviteEmail.trim(),
        role: inviteRole,
        teamId: inviteTeamId || null,
      });
      setInviteEmail("");
      setInviteTeamId("");
      setFeedback("Invitation created and queued via email adapter.");
      await loadData();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to create invitation"));
    } finally {
      setInviting(false);
    }
  };

  const applyMemberStatus = async (member: MemberView, nextStatus: "ACTIVE" | "DEACTIVATED") => {
    if (!accessToken || !orgId) return;
    setError(null);
    setFeedback(null);
    try {
      await updateMember(apiBaseUrl, accessToken, orgId, member.membershipId, {
        status: nextStatus,
      });
      setFeedback(`Updated membership status for ${member.email} to ${nextStatus}.`);
      await loadData();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to update member"));
    }
  };

  const handleStatusToggleClick = (member: MemberView) => {
    if (member.status === "ACTIVE") {
      setConfirmModal({ type: "deactivate", member });
    } else {
      void applyMemberStatus(member, "ACTIVE");
    }
  };

  const handleRoleChange = async (member: MemberView, nextRole: OrganizationRole) => {
    if (!accessToken || !orgId) return;
    setError(null);
    setFeedback(null);
    try {
      await updateMember(apiBaseUrl, accessToken, orgId, member.membershipId, {
        role: nextRole,
      });
      setFeedback(`Updated role for ${member.email} to ${nextRole}.`);
      await loadData();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to update role"));
    }
  };

  const handleTeamChange = async (member: MemberView, nextTeamId: string) => {
    if (!accessToken || !orgId) return;
    setError(null);
    try {
      await updateMember(
        apiBaseUrl,
        accessToken,
        orgId,
        member.membershipId,
        nextTeamId ? { teamId: nextTeamId } : { clearTeam: true },
      );
      await loadData();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to assign team"));
    }
  };

  const handleOpenManagedTeams = (member: MemberView) => {
    setEditingManagedMemberId(member.membershipId);
    setManagedDraftIds(member.managedTeamIds);
  };

  const handleSaveManagedTeams = async (member: MemberView) => {
    if (!accessToken || !orgId) return;
    setSavingManagedTeams(true);
    setError(null);
    setFeedback(null);
    try {
      await updateMember(apiBaseUrl, accessToken, orgId, member.membershipId, {
        managedTeamIds: managedDraftIds,
      });
      setEditingManagedMemberId(null);
      setFeedback(`Updated managed teams for ${member.fullName}.`);
      await loadData();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to update managed teams"));
    } finally {
      setSavingManagedTeams(false);
    }
  };

  const handleConfirmModal = async () => {
    if (!accessToken || !orgId || !confirmModal) return;
    setConfirmBusy(true);
    setError(null);
    try {
      if (confirmModal.type === "deactivate") {
        await applyMemberStatus(confirmModal.member, "DEACTIVATED");
      } else {
        await revokeInvitation(
          apiBaseUrl,
          accessToken,
          orgId,
          confirmModal.invitation.id,
        );
        setFeedback(`Revoked invitation for ${confirmModal.invitation.email}.`);
        await loadData();
      }
      setConfirmModal(null);
    } catch (err) {
      setError(
        toErrorAlert(
          err,
          confirmModal.type === "deactivate"
            ? "Unable to deactivate member"
            : "Unable to revoke invite",
        ),
      );
    } finally {
      setConfirmBusy(false);
    }
  };

  if (!loading && !canManageMembers && !canViewTeamMembers) {
    return (
      <AppShell>
        <div
          role="alert"
          className="rounded-xl border border-amber-300 bg-amber-50 p-6 text-sm text-amber-950"
        >
          <strong>Permission Denied:</strong> You do not have permission to view organization members.
        </div>
      </AppShell>
    );
  }

  const activeOwnerCount = members.filter(
    (m) => m.role === "OWNER" && m.status === "ACTIVE",
  ).length;

  return (
    <AppShell>
      <div className="space-y-6">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Employees &amp; Invitations</h1>
          <p className="mt-1 text-sm text-slate-600">
            Manage memberships, roles, team assignments, and pending invitations.
          </p>
        </div>

        {feedback && (
          <div
            role="status"
            className="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-2 text-sm text-emerald-900"
          >
            {feedback}
          </div>
        )}

        <ErrorAlert error={error} onDismiss={() => setError(null)} />

        {canManageMembers && (
          <form
            onSubmit={(e) => void handleInvite(e)}
            className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm"
          >
            <h2 className="text-sm font-semibold text-slate-900">Invite Employee</h2>
            <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-4">
              <input
                id="invite-email"
                name="inviteEmail"
                type="email"
                required
                aria-label="Invitee work email"
                placeholder="employee@company.com"
                value={inviteEmail}
                onChange={(e) => setInviteEmail(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
              />
              <select
                id="invite-role"
                name="inviteRole"
                aria-label="Invitee role"
                value={inviteRole}
                onChange={(e) => setInviteRole(e.target.value as OrganizationRole)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900"
              >
                <option value="EMPLOYEE">Employee</option>
                <option value="MANAGER">Manager</option>
                <option value="ADMIN">Admin</option>
                <option value="BILLING_USER">Billing User</option>
                {user?.activeRole === "OWNER" && <option value="OWNER">Owner</option>}
              </select>
              <select
                id="invite-team"
                name="inviteTeamId"
                aria-label="Invitee team"
                value={inviteTeamId}
                onChange={(e) => setInviteTeamId(e.target.value)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900"
              >
                <option value="">No Team</option>
                {teams.map((t) => (
                  <option key={t.id} value={t.id}>
                    {t.name}
                  </option>
                ))}
              </select>
              <button
                type="submit"
                disabled={inviting}
                className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white hover:bg-slate-800 disabled:opacity-60"
              >
                {inviting ? "Sending..." : "Send Invitation"}
              </button>
            </div>
          </form>
        )}

        <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
          {loading ? (
            <div role="status" className="p-6 text-sm text-slate-600">
              Loading members...
            </div>
          ) : members.length === 0 ? (
            <div className="p-6 text-sm text-slate-600">No members found in scope.</div>
          ) : (
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-600">
                <tr>
                  <th className="px-4 py-3">Name</th>
                  <th className="px-4 py-3">Email</th>
                  <th className="px-4 py-3">Role</th>
                  <th className="px-4 py-3">Team &amp; Manager Scope</th>
                  <th className="px-4 py-3">Status</th>
                  {canManageMembers && <th className="px-4 py-3">Action</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200">
                {members.map((member) => {
                  const isSelf = member.userId === user?.userId;
                  const isSoleOwner =
                    member.role === "OWNER" &&
                    member.status === "ACTIVE" &&
                    activeOwnerCount <= 1;
                  const canEditRole =
                    canManageMembers &&
                    !(member.role === "OWNER" && user?.activeRole !== "OWNER") &&
                    !isSoleOwner;
                  const managedNames = member.managedTeamIds
                    .map((id) => teams.find((t) => t.id === id)?.name)
                    .filter((n): n is string => Boolean(n));

                  return (
                    <tr key={member.membershipId}>
                      <td className="px-4 py-3 font-medium text-slate-900">
                        {member.fullName}
                        {isSelf && (
                          <span className="ml-2 rounded bg-slate-100 px-1.5 py-0.5 text-[10px] font-semibold text-slate-600">
                            You
                          </span>
                        )}
                      </td>
                      <td className="px-4 py-3 text-slate-600">{member.email}</td>
                      <td className="px-4 py-3">
                        {canEditRole ? (
                          <select
                            aria-label={`Role for ${member.email}`}
                            value={member.role}
                            onChange={(e) =>
                              void handleRoleChange(member, e.target.value as OrganizationRole)
                            }
                            className="rounded border border-slate-300 bg-white px-2 py-1 text-xs text-slate-800"
                          >
                            {user?.activeRole === "OWNER" && (
                              <option value="OWNER">OWNER</option>
                            )}
                            <option value="ADMIN">ADMIN</option>
                            <option value="MANAGER">MANAGER</option>
                            <option value="EMPLOYEE">EMPLOYEE</option>
                            <option value="BILLING_USER">BILLING_USER</option>
                          </select>
                        ) : (
                          <span
                            className="rounded bg-slate-100 px-2 py-0.5 text-xs font-medium text-slate-800"
                            title={
                              isSoleOwner
                                ? "Organization requires at least one active owner"
                                : undefined
                            }
                          >
                            {member.role}
                          </span>
                        )}
                      </td>
                      <td className="px-4 py-3">
                        <div className="space-y-1.5">
                          {canManageMembers ? (
                            <select
                              aria-label={`Team for ${member.email}`}
                              value={member.teamId ?? ""}
                              onChange={(e) => void handleTeamChange(member, e.target.value)}
                              className="rounded border border-slate-300 bg-white px-2 py-1 text-xs text-slate-800"
                            >
                              <option value="">Unassigned</option>
                              {teams.map((t) => (
                                <option key={t.id} value={t.id}>
                                  {t.name}
                                </option>
                              ))}
                            </select>
                          ) : (
                            <span className="text-xs text-slate-600">
                              {teams.find((t) => t.id === member.teamId)?.name ?? "Unassigned"}
                            </span>
                          )}

                          {member.role === "MANAGER" && canManageMembers && teams.length > 0 && (
                            <div className="text-xs">
                              {editingManagedMemberId === member.membershipId ? (
                                <div className="mt-1 space-y-1.5 rounded border border-slate-200 bg-slate-50 p-2">
                                  <p className="text-[11px] font-semibold text-slate-700">
                                    Teams Managed:
                                  </p>
                                  <div className="flex flex-wrap gap-2">
                                    {teams.map((t) => (
                                      <label
                                        key={t.id}
                                        className="inline-flex items-center gap-1 text-[11px] text-slate-700"
                                      >
                                        <input
                                          type="checkbox"
                                          checked={managedDraftIds.includes(t.id)}
                                          onChange={(e) => {
                                            setManagedDraftIds((prev) =>
                                              e.target.checked
                                                ? [...prev, t.id]
                                                : prev.filter((id) => id !== t.id),
                                            );
                                          }}
                                        />
                                        <span>{t.name}</span>
                                      </label>
                                    ))}
                                  </div>
                                  <div className="flex gap-1.5">
                                    <button
                                      type="button"
                                      disabled={savingManagedTeams}
                                      onClick={() => void handleSaveManagedTeams(member)}
                                      className="rounded bg-slate-900 px-2 py-0.5 text-[11px] font-medium text-white"
                                    >
                                      {savingManagedTeams ? "Saving..." : "Save"}
                                    </button>
                                    <button
                                      type="button"
                                      onClick={() => setEditingManagedMemberId(null)}
                                      className="rounded border border-slate-300 bg-white px-2 py-0.5 text-[11px] text-slate-700"
                                    >
                                      Cancel
                                    </button>
                                  </div>
                                </div>
                              ) : (
                                <div className="flex flex-wrap items-center gap-1.5 text-[11px] text-slate-600">
                                  <span>
                                    Manages:{" "}
                                    {managedNames.length > 0
                                      ? managedNames.join(", ")
                                      : "Primary team only"}
                                  </span>
                                  <button
                                    type="button"
                                    onClick={() => handleOpenManagedTeams(member)}
                                    className="font-medium text-indigo-700 underline hover:text-indigo-900"
                                  >
                                    Edit Scope
                                  </button>
                                </div>
                              )}
                            </div>
                          )}
                        </div>
                      </td>
                      <td className="px-4 py-3">
                        <span
                          className={`inline-flex rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                            member.status === "ACTIVE"
                              ? "bg-emerald-100 text-emerald-900"
                              : "bg-slate-200 text-slate-700"
                          }`}
                        >
                          Status: {member.status}
                        </span>
                      </td>
                      {canManageMembers && (
                        <td className="px-4 py-3">
                          <button
                            type="button"
                            disabled={
                              member.status === "ACTIVE" && (isSelf || isSoleOwner)
                            }
                            title={
                              isSelf
                                ? "You cannot deactivate your own active account"
                                : isSoleOwner
                                  ? "Organization must keep at least one active owner"
                                  : undefined
                            }
                            onClick={() => handleStatusToggleClick(member)}
                            className="rounded border border-slate-300 px-2.5 py-1 text-xs font-medium text-slate-700 hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40"
                          >
                            {member.status === "ACTIVE" ? "Deactivate" : "Reactivate"}
                          </button>
                        </td>
                      )}
                    </tr>
                  );
                })}
              </tbody>
            </table>
          )}
        </div>

        {canManageMembers && invitations.length > 0 && (
          <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
            <h2 className="border-b border-slate-200 px-4 py-3 text-sm font-semibold text-slate-900">
              Invitations
            </h2>
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-600">
                <tr>
                  <th className="px-4 py-2">Email</th>
                  <th className="px-4 py-2">Role</th>
                  <th className="px-4 py-2">Expires</th>
                  <th className="px-4 py-2">Status</th>
                  <th className="px-4 py-2">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200">
                {invitations.map((inv) => (
                  <tr key={inv.id}>
                    <td className="px-4 py-2 text-slate-800">{inv.email}</td>
                    <td className="px-4 py-2 text-xs font-medium text-slate-700">{inv.role}</td>
                    <td className="px-4 py-2 text-xs text-slate-600">
                      {formatInOrgTimezone(inv.expiresAt, orgTimezone)}
                    </td>
                    <td className="px-4 py-2 text-xs text-slate-700">Status: {inv.status}</td>
                    <td className="px-4 py-2">
                      {inv.status === "PENDING" ? (
                        <button
                          type="button"
                          onClick={() =>
                            setConfirmModal({ type: "revokeInvite", invitation: inv })
                          }
                          className="rounded border border-red-300 px-2 py-1 text-xs font-medium text-red-700 hover:bg-red-50"
                        >
                          Revoke
                        </button>
                      ) : (
                        <span className="text-xs text-slate-400">—</span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
      <ConfirmActionModal
        open={Boolean(confirmModal)}
        title={
          confirmModal?.type === "deactivate"
            ? "Deactivate Team Member"
            : "Revoke Invitation"
        }
        description={
          confirmModal?.type === "deactivate"
            ? `Deactivate ${confirmModal.member.fullName} (${confirmModal.member.email})? Their active sessions will be revoked and they will immediately lose access to this organization.`
            : confirmModal?.type === "revokeInvite"
              ? `Revoke the pending invitation for ${confirmModal.invitation.email}? The invite link will become invalid immediately.`
              : ""
        }
        confirmLabel={
          confirmModal?.type === "deactivate" ? "Deactivate Member" : "Revoke Invite"
        }
        busy={confirmBusy}
        onConfirm={() => void handleConfirmModal()}
        onCancel={() => setConfirmModal(null)}
      />
    </AppShell>
  );
}
