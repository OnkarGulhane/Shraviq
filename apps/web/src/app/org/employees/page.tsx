"use client";

import { useCallback, useEffect, useState } from "react";
import { AppShell } from "@/components/AppShell";
import {
  ApiClientError,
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

export default function EmployeesPage() {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const canManageMembers = hasCapability("members.manage");
  const canViewTeamMembers = hasCapability("calls.read.team");

  const [members, setMembers] = useState<MemberView[]>([]);
  const [invitations, setInvitations] = useState<InvitationView[]>([]);
  const [teams, setTeams] = useState<TeamView[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  const [inviteEmail, setInviteEmail] = useState("");
  const [inviteRole, setInviteRole] = useState<OrganizationRole>("EMPLOYEE");
  const [inviteTeamId, setInviteTeamId] = useState("");
  const [inviting, setInviting] = useState(false);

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
      setError(
        err instanceof ApiClientError ? err.message : "Failed to load members",
      );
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
        email: inviteEmail,
        role: inviteRole,
        teamId: inviteTeamId || null,
      });
      setInviteEmail("");
      setInviteTeamId("");
      setFeedback("Invitation created and queued via email adapter.");
      await loadData();
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Unable to create invitation",
      );
    } finally {
      setInviting(false);
    }
  };

  const handleStatusToggle = async (member: MemberView) => {
    if (!accessToken || !orgId) return;
    const nextStatus = member.status === "ACTIVE" ? "DEACTIVATED" : "ACTIVE";
    if (
      nextStatus === "DEACTIVATED" &&
      !window.confirm(
        `Deactivate ${member.fullName} (${member.email})? They will immediately lose organization access.`,
      )
    ) {
      return;
    }
    setError(null);
    setFeedback(null);
    try {
      await updateMember(apiBaseUrl, accessToken, orgId, member.membershipId, {
        status: nextStatus,
      });
      setFeedback(`Updated membership status for ${member.email} to ${nextStatus}.`);
      await loadData();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to update member",
      );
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
      setError(
        err instanceof ApiClientError ? err.message : "Unable to update role",
      );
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
      setError(
        err instanceof ApiClientError ? err.message : "Unable to assign team",
      );
    }
  };

  const handleRevokeInvite = async (inv: InvitationView) => {
    if (!accessToken || !orgId) return;
    if (!window.confirm(`Revoke invitation for ${inv.email}?`)) {
      return;
    }
    setError(null);
    try {
      await revokeInvitation(apiBaseUrl, accessToken, orgId, inv.id);
      await loadData();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to revoke invite",
      );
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

        {error && (
          <div
            role="alert"
            className="rounded-lg border border-red-200 bg-red-50 px-4 py-2 text-sm text-red-900"
          >
            {error}
          </div>
        )}

        {canManageMembers && (
          <form
            onSubmit={(e) => void handleInvite(e)}
            className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm"
          >
            <h2 className="text-sm font-semibold text-slate-900">Invite Employee</h2>
            <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-4">
              <input
                type="email"
                required
                placeholder="employee@company.com"
                value={inviteEmail}
                onChange={(e) => setInviteEmail(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
              />
              <select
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
                  <th className="px-4 py-3">Team</th>
                  <th className="px-4 py-3">Status</th>
                  {canManageMembers && <th className="px-4 py-3">Action</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200">
                {members.map((member) => (
                  <tr key={member.membershipId}>
                    <td className="px-4 py-3 font-medium text-slate-900">
                      {member.fullName}
                    </td>
                    <td className="px-4 py-3 text-slate-600">{member.email}</td>
                    <td className="px-4 py-3">
                      {canManageMembers ? (
                        <select
                          aria-label={`Role for ${member.email}`}
                          value={member.role}
                          onChange={(e) =>
                            void handleRoleChange(member, e.target.value as OrganizationRole)
                          }
                          className="rounded border border-slate-300 bg-white px-2 py-1 text-xs text-slate-800"
                        >
                          <option value="OWNER">OWNER</option>
                          <option value="ADMIN">ADMIN</option>
                          <option value="MANAGER">MANAGER</option>
                          <option value="EMPLOYEE">EMPLOYEE</option>
                          <option value="BILLING_USER">BILLING_USER</option>
                        </select>
                      ) : (
                        <span className="rounded bg-slate-100 px-2 py-0.5 text-xs font-medium">
                          {member.role}
                        </span>
                      )}
                    </td>
                    <td className="px-4 py-3">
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
                          onClick={() => void handleStatusToggle(member)}
                          className="rounded border border-slate-300 px-2.5 py-1 text-xs font-medium text-slate-700 hover:bg-slate-50"
                        >
                          {member.status === "ACTIVE" ? "Deactivate" : "Reactivate"}
                        </button>
                      </td>
                    )}
                  </tr>
                ))}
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
                  <th className="px-4 py-2">Status</th>
                  <th className="px-4 py-2">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200">
                {invitations.map((inv) => (
                  <tr key={inv.id}>
                    <td className="px-4 py-2 text-slate-800">{inv.email}</td>
                    <td className="px-4 py-2 text-xs font-medium text-slate-700">{inv.role}</td>
                    <td className="px-4 py-2 text-xs text-slate-700">Status: {inv.status}</td>
                    <td className="px-4 py-2">
                      {inv.status === "PENDING" ? (
                        <button
                          type="button"
                          onClick={() => void handleRevokeInvite(inv)}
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
    </AppShell>
  );
}
