"use client";

import { useCallback, useEffect, useState } from "react";
import { AppShell } from "@/components/AppShell";
import { ErrorAlert, type ErrorAlertState, toErrorAlert } from "@/components/ErrorAlert";
import {
  type TeamView,
  createTeam,
  listTeams,
  updateTeam,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";

export default function TeamsPage() {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const canManageTeams = hasCapability("teams.manage");

  const [teams, setTeams] = useState<TeamView[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<ErrorAlertState | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [creating, setCreating] = useState(false);

  const [editingTeamId, setEditingTeamId] = useState<string | null>(null);
  const [editName, setEditName] = useState("");
  const [editDescription, setEditDescription] = useState("");
  const [savingEdit, setSavingEdit] = useState(false);

  const loadTeams = useCallback(async () => {
    if (!accessToken || !orgId) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const data = await listTeams(apiBaseUrl, accessToken, orgId);
      setTeams(data);
    } catch (err) {
      setError(toErrorAlert(err, "Failed to load teams"));
    } finally {
      setLoading(false);
    }
  }, [accessToken, apiBaseUrl, orgId]);

  useEffect(() => {
    void loadTeams();
  }, [loadTeams]);

  const handleCreate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId) return;
    setError(null);
    setFeedback(null);
    setCreating(true);
    try {
      const created = await createTeam(apiBaseUrl, accessToken, orgId, {
        name: name.trim(),
        description: description.trim() || undefined,
      });
      setName("");
      setDescription("");
      setFeedback(`Created team "${created.name}".`);
      await loadTeams();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to create team"));
    } finally {
      setCreating(false);
    }
  };

  const handleStartEdit = (team: TeamView) => {
    setEditingTeamId(team.id);
    setEditName(team.name);
    setEditDescription(team.description ?? "");
    setError(null);
    setFeedback(null);
  };

  const handleSaveEdit = async (teamId: string) => {
    if (!accessToken || !orgId || editName.trim().length < 2) return;
    setError(null);
    setFeedback(null);
    setSavingEdit(true);
    try {
      const updated = await updateTeam(apiBaseUrl, accessToken, orgId, teamId, {
        name: editName.trim(),
        description: editDescription.trim() || undefined,
      });
      setEditingTeamId(null);
      setFeedback(`Updated team "${updated.name}".`);
      await loadTeams();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to update team"));
    } finally {
      setSavingEdit(false);
    }
  };

  return (
    <AppShell>
      <div className="space-y-6">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Teams</h1>
          <p className="mt-1 text-sm text-slate-600">
            Organize employees into teams to define Manager visibility scope.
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

        {canManageTeams && (
          <form
            onSubmit={(e) => void handleCreate(e)}
            className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm"
          >
            <h2 className="text-sm font-semibold text-slate-900">Create Team</h2>
            <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-3">
              <input
                id="team-create-name"
                name="name"
                type="text"
                required
                minLength={2}
                aria-label="New team name"
                placeholder="Team name (e.g., Inbound Sales)"
                value={name}
                onChange={(e) => setName(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
              />
              <input
                id="team-create-description"
                name="description"
                type="text"
                aria-label="New team description"
                placeholder="Description (optional)"
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
              />
              <button
                type="submit"
                disabled={creating}
                className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white hover:bg-slate-800 disabled:opacity-60"
              >
                {creating ? "Creating..." : "Create team"}
              </button>
            </div>
          </form>
        )}

        <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
          {loading ? (
            <div role="status" className="p-6 text-sm text-slate-600">
              Loading teams...
            </div>
          ) : teams.length === 0 ? (
            <div className="p-6 text-sm text-slate-600">
              No teams have been created in this organization yet.
            </div>
          ) : (
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-600">
                <tr>
                  <th className="px-4 py-3">Team Name</th>
                  <th className="px-4 py-3">Description</th>
                  <th className="px-4 py-3">Team ID</th>
                  {canManageTeams && <th className="px-4 py-3 text-right">Action</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200">
                {teams.map((team) => {
                  const isEditing = editingTeamId === team.id;
                  return (
                    <tr key={team.id}>
                      <td className="px-4 py-3 font-medium text-slate-900">
                        {isEditing ? (
                          <input
                            id={`team-edit-name-${team.id}`}
                            name="editTeamName"
                            type="text"
                            required
                            minLength={2}
                            aria-label={`Edit name for ${team.name}`}
                            value={editName}
                            onChange={(e) => setEditName(e.target.value)}
                            className="w-full rounded border border-slate-300 px-2.5 py-1 text-sm text-slate-900"
                          />
                        ) : (
                          team.name
                        )}
                      </td>
                      <td className="px-4 py-3 text-slate-600">
                        {isEditing ? (
                          <input
                            id={`team-edit-desc-${team.id}`}
                            name="editTeamDescription"
                            type="text"
                            aria-label={`Edit description for ${team.name}`}
                            value={editDescription}
                            onChange={(e) => setEditDescription(e.target.value)}
                            placeholder="Description (optional)"
                            className="w-full rounded border border-slate-300 px-2.5 py-1 text-sm text-slate-900"
                          />
                        ) : (
                          (team.description ?? "—")
                        )}
                      </td>
                      <td className="px-4 py-3 font-mono text-xs text-slate-500">
                        {team.id}
                      </td>
                      {canManageTeams && (
                        <td className="whitespace-nowrap px-4 py-3 text-right">
                          {isEditing ? (
                            <div className="inline-flex gap-1.5">
                              <button
                                type="button"
                                disabled={savingEdit || editName.trim().length < 2}
                                onClick={() => void handleSaveEdit(team.id)}
                                className="rounded bg-slate-900 px-2.5 py-1 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-50"
                              >
                                {savingEdit ? "Saving..." : "Save"}
                              </button>
                              <button
                                type="button"
                                disabled={savingEdit}
                                onClick={() => setEditingTeamId(null)}
                                className="rounded border border-slate-300 px-2.5 py-1 text-xs font-medium text-slate-700 hover:bg-slate-50"
                              >
                                Cancel
                              </button>
                            </div>
                          ) : (
                            <button
                              type="button"
                              onClick={() => handleStartEdit(team)}
                              className="rounded border border-slate-300 px-2.5 py-1 text-xs font-medium text-slate-700 hover:bg-slate-50"
                            >
                              Edit
                            </button>
                          )}
                        </td>
                      )}
                    </tr>
                  );
                })}
              </tbody>
            </table>
          )}
        </div>
      </div>
    </AppShell>
  );
}
