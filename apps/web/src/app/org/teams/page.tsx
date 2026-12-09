"use client";

import { useCallback, useEffect, useState } from "react";
import { AppShell } from "@/components/AppShell";
import {
  ApiClientError,
  type TeamView,
  createTeam,
  listTeams,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";

export default function TeamsPage() {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const canManageTeams = hasCapability("teams.manage");

  const [teams, setTeams] = useState<TeamView[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [creating, setCreating] = useState(false);

  const loadTeams = useCallback(async () => {
    if (!accessToken || !orgId) {
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const data = await listTeams(apiBaseUrl, accessToken, orgId);
      setTeams(data);
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Failed to load teams",
      );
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
    setCreating(true);
    try {
      await createTeam(apiBaseUrl, accessToken, orgId, {
        name,
        description: description || undefined,
      });
      setName("");
      setDescription("");
      await loadTeams();
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to create team",
      );
    } finally {
      setCreating(false);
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

        {error && (
          <div
            role="alert"
            className="rounded-lg border border-red-200 bg-red-50 px-4 py-2 text-sm text-red-900"
          >
            {error}
          </div>
        )}

        {canManageTeams && (
          <form
            onSubmit={(e) => void handleCreate(e)}
            className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm"
          >
            <h2 className="text-sm font-semibold text-slate-900">Create Team</h2>
            <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-3">
              <input
                type="text"
                required
                minLength={2}
                placeholder="Team name (e.g., Inbound Sales)"
                value={name}
                onChange={(e) => setName(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
              />
              <input
                type="text"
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

        <div className="rounded-xl border border-slate-200 bg-white shadow-sm">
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
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200">
                {teams.map((team) => (
                  <tr key={team.id}>
                    <td className="px-4 py-3 font-medium text-slate-900">
                      {team.name}
                    </td>
                    <td className="px-4 py-3 text-slate-600">
                      {team.description ?? "—"}
                    </td>
                    <td className="px-4 py-3 font-mono text-xs text-slate-500">
                      {team.id}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      </div>
    </AppShell>
  );
}
