"use client";

import { useCallback, useEffect, useState } from "react";
import { Copy, KeyRound, ShieldAlert, Smartphone } from "lucide-react";
import { AppShell } from "@/components/AppShell";
import { ConfirmActionModal } from "@/components/ConfirmActionModal";
import { ErrorAlert, type ErrorAlertState, toErrorAlert } from "@/components/ErrorAlert";
import {
  type DeviceView,
  type MemberView,
  type PairingTokenView,
  createPairingToken,
  listDevices,
  listMembers,
  revokeDevice,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";
import { formatInOrgTimezone } from "@/lib/format";

export default function DevicesPage() {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const activeMembership = user?.memberships.find((m) => m.organizationId === orgId);
  const orgTimezone = activeMembership?.timezone ?? "Asia/Kolkata";
  const canManageDevices = hasCapability("devices.manage");
  const canPairSelf = canManageDevices || hasCapability("calls.read.own");

  const [devices, setDevices] = useState<DeviceView[]>([]);
  const [members, setMembers] = useState<MemberView[]>([]);
  const [selectedUserId, setSelectedUserId] = useState("");
  const [pairingResult, setPairingResult] = useState<PairingTokenView | null>(null);
  const [copied, setCopied] = useState(false);

  const [loading, setLoading] = useState(true);
  const [generating, setGenerating] = useState(false);
  const [error, setError] = useState<ErrorAlertState | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [pendingRevoke, setPendingRevoke] = useState<DeviceView | null>(null);
  const [revoking, setRevoking] = useState(false);

  const loadData = useCallback(async () => {
    if (!accessToken || !orgId || !canPairSelf) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const [devicesRes, membersRes] = await Promise.all([
        listDevices(apiBaseUrl, accessToken, orgId),
        hasCapability("members.manage")
          ? listMembers(apiBaseUrl, accessToken, orgId)
          : Promise.resolve([]),
      ]);
      setDevices(devicesRes);
      setMembers(membersRes.filter((m) => m.status === "ACTIVE"));
    } catch (err) {
      setError(toErrorAlert(err, "Failed to load devices"));
    } finally {
      setLoading(false);
    }
  }, [accessToken, apiBaseUrl, canPairSelf, hasCapability, orgId]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const handleGenerateToken = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId) return;
    setError(null);
    setFeedback(null);
    setCopied(false);
    setGenerating(true);
    try {
      const token = await createPairingToken(
        apiBaseUrl,
        accessToken,
        orgId,
        canManageDevices && selectedUserId ? selectedUserId : undefined,
      );
      setPairingResult(token);
      setFeedback("Short-lived pairing token generated (expires in 10 minutes, single use).");
    } catch (err) {
      setError(toErrorAlert(err, "Unable to generate pairing token"));
    } finally {
      setGenerating(false);
    }
  };

  const handleConfirmRevoke = async () => {
    if (!accessToken || !orgId || !pendingRevoke) return;
    setRevoking(true);
    setError(null);
    setFeedback(null);
    try {
      await revokeDevice(apiBaseUrl, accessToken, orgId, pendingRevoke.id);
      setFeedback(`Revoked device ${pendingRevoke.model}.`);
      setPendingRevoke(null);
      await loadData();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to revoke device"));
    } finally {
      setRevoking(false);
    }
  };

  if (!loading && !canPairSelf) {
    return (
      <AppShell>
        <div
          role="alert"
          className="rounded-xl border border-amber-300 bg-amber-50 p-6 text-sm text-amber-950"
        >
          <strong>Permission Denied:</strong> Your role does not include device access.
        </div>
      </AppShell>
    );
  }

  return (
    <AppShell>
      <div className="space-y-6">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Android Devices</h1>
          <p className="mt-1 text-sm text-slate-600">
            Pair Android 10–15 companion devices using short-lived tokens, monitor sync health, and
            revoke device credentials.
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

        <section className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
          <div className="flex items-center gap-2">
            <KeyRound className="h-4 w-4 text-slate-700" aria-hidden="true" />
            <h2 className="text-sm font-semibold text-slate-900">
              Generate Android Device Pairing Code
            </h2>
          </div>
          <p className="mt-1 text-xs text-slate-600">
            Pairing codes are single-use and valid for 10 minutes. Enter this code inside the CallOS
            Android app to bind the device securely.
          </p>

          <form
            onSubmit={(e) => void handleGenerateToken(e)}
            className="mt-4 flex flex-wrap items-center gap-3"
          >
            {canManageDevices && members.length > 0 && (
              <select
                id="pairing-target-user"
                name="targetUserId"
                aria-label="Target employee"
                value={selectedUserId}
                onChange={(e) => setSelectedUserId(e.target.value)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900"
              >
                <option value="">Pair for myself ({user?.email})</option>
                {members.map((m) => (
                  <option key={m.userId} value={m.userId}>
                    {m.fullName} ({m.email} — {m.role})
                  </option>
                ))}
              </select>
            )}

            <button
              type="submit"
              disabled={generating}
              className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white hover:bg-slate-800 disabled:opacity-60"
            >
              {generating ? "Generating..." : "Generate Pairing Code"}
            </button>
          </form>

          {pairingResult && (
            <div className="mt-4 rounded-lg border border-slate-300 bg-slate-50 p-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <p className="text-xs font-medium text-slate-600">
                    Single-Use Pairing Code (Org: {pairingResult.organizationCode})
                  </p>
                  <p className="mt-1 font-mono text-lg font-bold tracking-wider text-slate-900">
                    {pairingResult.pairingToken}
                  </p>
                  <p className="mt-1 text-xs text-slate-500">
                    Expires at: {formatInOrgTimezone(pairingResult.expiresAt, orgTimezone)} ({orgTimezone})
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => {
                    void navigator.clipboard.writeText(pairingResult.pairingToken);
                    setCopied(true);
                  }}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100"
                >
                  <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                  <span>{copied ? "Copied" : "Copy Code"}</span>
                </button>
              </div>
            </div>
          )}
        </section>

        <section className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
          {loading ? (
            <div role="status" className="p-6 text-sm text-slate-600">
              Loading paired devices...
            </div>
          ) : devices.length === 0 ? (
            <div className="p-6 text-sm text-slate-600">
              <div className="flex items-center gap-2 font-medium text-slate-800">
                <Smartphone className="h-4 w-4" aria-hidden="true" />
                <span>No Android devices enrolled yet.</span>
              </div>
              <p className="mt-1 text-xs text-slate-500">
                Generate a pairing code above and pair the Android companion app to start syncing
                permitted call metadata.
              </p>
            </div>
          ) : (
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-600">
                <tr>
                  <th className="px-4 py-3">Device</th>
                  <th className="px-4 py-3">Employee</th>
                  <th className="px-4 py-3">OS / App</th>
                  <th className="px-4 py-3">Recording Capability</th>
                  <th className="px-4 py-3">Last Sync</th>
                  <th className="px-4 py-3">Status</th>
                  {canManageDevices && <th className="px-4 py-3">Action</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200">
                {devices.map((device) => (
                  <tr key={device.id}>
                    <td className="px-4 py-3">
                      <p className="font-medium text-slate-900">{device.model}</p>
                      <p className="font-mono text-xs text-slate-500">
                        {device.appDeviceId}
                      </p>
                    </td>
                    <td className="px-4 py-3">
                      <p className="text-slate-900">{device.employeeName}</p>
                      <p className="text-xs text-slate-500">{device.employeeEmail}</p>
                    </td>
                    <td className="px-4 py-3 text-xs text-slate-700">
                      Android {device.osVersion} • v{device.appVersion}
                    </td>
                    <td className="px-4 py-3 text-xs">
                      {device.recordingCapable ? (
                        <span className="inline-block whitespace-nowrap rounded bg-emerald-100 px-2 py-0.5 font-medium text-emerald-900">
                          Recording Supported
                        </span>
                      ) : (
                        <span className="inline-block whitespace-nowrap rounded bg-slate-100 px-2 py-0.5 font-medium text-slate-700">
                          Metadata Only (Recording Unavailable)
                        </span>
                      )}
                      {device.capabilityNotes && (
                        <p className="mt-1 text-slate-500">{device.capabilityNotes}</p>
                      )}
                    </td>
                    <td className="px-4 py-3 text-xs text-slate-600">
                      {device.lastSyncAt ? (
                        <span className="whitespace-nowrap">
                          {formatInOrgTimezone(device.lastSyncAt, orgTimezone)}
                        </span>
                      ) : (
                        <span>Not synced yet</span>
                      )}
                      {device.lastSyncErrorCategory && (
                        <p className="mt-1 inline-flex items-center gap-1 text-amber-800">
                          <ShieldAlert className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>
                            {device.lastSyncErrorCategory}
                            {device.lastSyncErrorMessage
                              ? `: ${device.lastSyncErrorMessage}`
                              : ""}
                          </span>
                        </p>
                      )}
                    </td>
                    <td className="px-4 py-3">
                      <span
                        className={`inline-flex rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                          device.status === "ACTIVE"
                            ? "bg-emerald-100 text-emerald-900"
                            : "bg-red-100 text-red-900"
                        }`}
                      >
                        Status: {device.status}
                      </span>
                    </td>
                    {canManageDevices && (
                      <td className="px-4 py-3">
                        {device.status !== "REVOKED" ? (
                          <button
                            type="button"
                            onClick={() => setPendingRevoke(device)}
                            className="rounded border border-red-300 px-2.5 py-1 text-xs font-medium text-red-700 hover:bg-red-50"
                          >
                            Revoke
                          </button>
                        ) : (
                          <span className="text-xs text-slate-400">Revoked</span>
                        )}
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </section>
      </div>
      <ConfirmActionModal
        open={Boolean(pendingRevoke)}
        title="Revoke Paired Device"
        description={
          pendingRevoke
            ? `Revoke ${pendingRevoke.model} for ${pendingRevoke.employeeName}? Syncing from this device will stop immediately until re-paired.`
            : ""
        }
        confirmLabel="Revoke Device"
        busy={revoking}
        onConfirm={() => void handleConfirmRevoke()}
        onCancel={() => setPendingRevoke(null)}
      />
    </AppShell>
  );
}
