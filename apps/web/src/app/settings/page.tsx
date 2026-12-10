"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { AppShell } from "@/components/AppShell";
import { OpsRetentionPanel } from "@/components/OpsRetentionPanel";
import {
  ApiClientError,
  type OrganizationView,
  changePassword,
  fetchCurrentOrganization,
  updateCurrentOrganization,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";

type SettingsTab =
  | "organization"
  | "password"
  | "subscription"
  | "ops"
  | "notifications";

export default function SettingsPage() {
  const { apiBaseUrl, accessToken, user, applySession, hasCapability, reloadSession } =
    useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const canManageSettings = hasCapability("settings.manage");

  const [tab, setTab] = useState<SettingsTab>("organization");
  const [org, setOrg] = useState<OrganizationView | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  // Organization form state
  const [name, setName] = useState("");
  const [industry, setIndustry] = useState("");
  const [website, setWebsite] = useState("");
  const [taxId, setTaxId] = useState("");
  const [addressLine, setAddressLine] = useState("");
  const [city, setCity] = useState("");
  const [stateName, setStateName] = useState("");
  const [country, setCountry] = useState("");
  const [postalCode, setPostalCode] = useState("");
  const [timezone, setTimezone] = useState("Asia/Kolkata");
  const [workingStartTime, setWorkingStartTime] = useState("09:30");
  const [workingEndTime, setWorkingEndTime] = useState("18:30");
  const [breakDurationMinutes, setBreakDurationMinutes] = useState("60");
  const [phoneMaskingEnabled, setPhoneMaskingEnabled] = useState(false);
  const [recordingEnabled, setRecordingEnabled] = useState(true);
  const [recordingConsentNotice, setRecordingConsentNotice] = useState(
    "By uploading or attaching call audio, you confirm required participant notice and consent under organization policy.",
  );
  const [recordingQuotaMb, setRecordingQuotaMb] = useState("1024");
  const [recordingRetentionDays, setRecordingRetentionDays] = useState("180");
  const [savingOrg, setSavingOrg] = useState(false);

  // Change password form state
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [savingPwd, setSavingPwd] = useState(false);

  const loadOrganization = useCallback(async () => {
    if (!accessToken || !orgId) return;
    setLoading(true);
    setError(null);
    try {
      const data = await fetchCurrentOrganization(apiBaseUrl, accessToken, orgId);
      setOrg(data);
      setName(data.name);
      setIndustry(data.industry ?? "");
      setWebsite(data.website ?? "");
      setTaxId(data.taxId ?? "");
      setAddressLine(data.addressLine ?? "");
      setCity(data.city ?? "");
      setStateName(data.state ?? "");
      setCountry(data.country ?? "");
      setPostalCode(data.postalCode ?? "");
      setTimezone(data.timezone);
      setWorkingStartTime(data.workingStartTime.slice(0, 5));
      setWorkingEndTime(data.workingEndTime.slice(0, 5));
      setBreakDurationMinutes(String(data.breakDurationMinutes));
      setPhoneMaskingEnabled(data.phoneMaskingEnabled);
      setRecordingEnabled(data.recordingEnabled);
      setRecordingConsentNotice(data.recordingConsentNotice);
      setRecordingQuotaMb(
        String(Math.max(1, Math.round(data.recordingStorageQuotaBytes / (1024 * 1024)))),
      );
      setRecordingRetentionDays(String(data.recordingRetentionDays));
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Unable to load organization settings",
      );
    } finally {
      setLoading(false);
    }
  }, [accessToken, apiBaseUrl, orgId]);

  useEffect(() => {
    void loadOrganization();
  }, [loadOrganization]);

  const handleSaveOrg = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId) return;
    setError(null);
    setFeedback(null);
    setSavingOrg(true);
    try {
      const updated = await updateCurrentOrganization(apiBaseUrl, accessToken, orgId, {
        name,
        industry,
        website,
        taxId,
        addressLine,
        city,
        state: stateName,
        country,
        postalCode,
        timezone,
        workingStartTime: `${workingStartTime}:00`,
        workingEndTime: `${workingEndTime}:00`,
        breakDurationMinutes: Number(breakDurationMinutes),
        phoneMaskingEnabled,
        recordingEnabled,
        recordingConsentNotice,
        recordingStorageQuotaBytes: Math.max(1, Number(recordingQuotaMb)) * 1024 * 1024,
        recordingRetentionDays: Math.max(1, Number(recordingRetentionDays)),
      });
      setOrg(updated);
      await reloadSession();
      setFeedback("Organization settings saved.");
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to update settings",
      );
    } finally {
      setSavingOrg(false);
    }
  };

  const handleChangePassword = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken) return;
    setError(null);
    setFeedback(null);
    setSavingPwd(true);
    try {
      const session = await changePassword(apiBaseUrl, accessToken, {
        currentPassword,
        newPassword,
      });
      applySession(session);
      setCurrentPassword("");
      setNewPassword("");
      setFeedback("Password changed and active sessions rotated.");
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Unable to change password",
      );
    } finally {
      setSavingPwd(false);
    }
  };

  return (
    <AppShell>
      <div className="space-y-6">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Settings</h1>
          <p className="mt-1 text-sm text-slate-600">
            Manage organization profile, working hours, security credentials, and workspace preferences.
          </p>
        </div>

        <div className="flex flex-wrap gap-2 border-b border-slate-200 pb-2">
          {(
            [
              ["organization", "Organization"],
              ["password", "Change Password"],
              ["subscription", "Subscription & Invoices"],
              ["ops", "Data Retention & Ops"],
              ["notifications", "Email Notifications"],
            ] as const
          ).map(([id, label]) => (
            <button
              key={id}
              type="button"
              onClick={() => {
                setTab(id);
                setError(null);
                setFeedback(null);
              }}
              className={`rounded-lg px-3 py-1.5 text-sm font-medium ${
                tab === id
                  ? "bg-slate-900 text-white"
                  : "text-slate-600 hover:bg-slate-100"
              }`}
            >
              {label}
            </button>
          ))}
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

        {tab === "organization" && (
          <div className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
            {loading ? (
              <div role="status" className="text-sm text-slate-600">
                Loading organization settings...
              </div>
            ) : (
              <form onSubmit={(e) => void handleSaveOrg(e)} className="space-y-4">
                <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                  <div>
                    <label
                      htmlFor="set-org-code"
                      className="block text-xs font-medium text-slate-600"
                    >
                      Organization Code (Immutable)
                    </label>
                    <input
                      id="set-org-code"
                      type="text"
                      readOnly
                      value={org?.organizationCode ?? ""}
                      className="mt-1 w-full rounded-lg border border-slate-200 bg-slate-100 px-3 py-2 font-mono text-sm text-slate-700"
                    />
                  </div>
                  <div>
                    <label
                      htmlFor="set-org-name"
                      className="block text-xs font-medium text-slate-600"
                    >
                      Company Name
                    </label>
                    <input
                      id="set-org-name"
                      type="text"
                      disabled={!canManageSettings}
                      required
                      value={name}
                      onChange={(e) => setName(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900 disabled:bg-slate-50"
                    />
                  </div>
                </div>

                <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
                  <div>
                    <label
                      htmlFor="set-industry"
                      className="block text-xs font-medium text-slate-600"
                    >
                      Industry
                    </label>
                    <input
                      id="set-industry"
                      type="text"
                      disabled={!canManageSettings}
                      value={industry}
                      onChange={(e) => setIndustry(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900 disabled:bg-slate-50"
                    />
                  </div>
                  <div>
                    <label
                      htmlFor="set-website"
                      className="block text-xs font-medium text-slate-600"
                    >
                      Website URL
                    </label>
                    <input
                      id="set-website"
                      type="url"
                      disabled={!canManageSettings}
                      placeholder="https://company.com"
                      value={website}
                      onChange={(e) => setWebsite(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900 disabled:bg-slate-50"
                    />
                  </div>
                  <div>
                    <label
                      htmlFor="set-gstin"
                      className="block text-xs font-medium text-slate-600"
                    >
                      GST / Tax ID
                    </label>
                    <input
                      id="set-gstin"
                      type="text"
                      disabled={!canManageSettings}
                      placeholder="27AABCU9603R1ZM"
                      value={taxId}
                      onChange={(e) => setTaxId(e.target.value.toUpperCase())}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 font-mono text-sm uppercase text-slate-900 disabled:bg-slate-50"
                    />
                  </div>
                </div>

                <div className="grid grid-cols-1 gap-4 sm:grid-cols-4">
                  <div className="sm:col-span-2">
                    <label
                      htmlFor="set-address"
                      className="block text-xs font-medium text-slate-600"
                    >
                      Address
                    </label>
                    <input
                      id="set-address"
                      type="text"
                      disabled={!canManageSettings}
                      value={addressLine}
                      onChange={(e) => setAddressLine(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900 disabled:bg-slate-50"
                    />
                  </div>
                  <div>
                    <label
                      htmlFor="set-city"
                      className="block text-xs font-medium text-slate-600"
                    >
                      City
                    </label>
                    <input
                      id="set-city"
                      type="text"
                      disabled={!canManageSettings}
                      value={city}
                      onChange={(e) => setCity(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900 disabled:bg-slate-50"
                    />
                  </div>
                  <div>
                    <label
                      htmlFor="set-postal"
                      className="block text-xs font-medium text-slate-600"
                    >
                      Postal Code
                    </label>
                    <input
                      id="set-postal"
                      type="text"
                      disabled={!canManageSettings}
                      value={postalCode}
                      onChange={(e) => setPostalCode(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900 disabled:bg-slate-50"
                    />
                  </div>
                </div>

                <div className="grid grid-cols-1 gap-4 sm:grid-cols-4">
                  <div>
                    <label
                      htmlFor="set-timezone"
                      className="block text-xs font-medium text-slate-600"
                    >
                      Timezone (IANA)
                    </label>
                    <select
                      id="set-timezone"
                      disabled={!canManageSettings}
                      value={timezone}
                      onChange={(e) => setTimezone(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 disabled:bg-slate-50"
                    >
                      <option value="Asia/Kolkata">Asia/Kolkata</option>
                      <option value="UTC">UTC</option>
                      <option value="America/New_York">America/New_York</option>
                      <option value="Europe/London">Europe/London</option>
                      <option value="Asia/Dubai">Asia/Dubai</option>
                    </select>
                  </div>
                  <div>
                    <label
                      htmlFor="set-work-start"
                      className="block text-xs font-medium text-slate-600"
                    >
                      Working Start
                    </label>
                    <input
                      id="set-work-start"
                      type="time"
                      disabled={!canManageSettings}
                      value={workingStartTime}
                      onChange={(e) => setWorkingStartTime(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900 disabled:bg-slate-50"
                    />
                  </div>
                  <div>
                    <label
                      htmlFor="set-work-end"
                      className="block text-xs font-medium text-slate-600"
                    >
                      Working End
                    </label>
                    <input
                      id="set-work-end"
                      type="time"
                      disabled={!canManageSettings}
                      value={workingEndTime}
                      onChange={(e) => setWorkingEndTime(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900 disabled:bg-slate-50"
                    />
                  </div>
                  <div>
                    <label
                      htmlFor="set-break"
                      className="block text-xs font-medium text-slate-600"
                    >
                      Break Duration (mins)
                    </label>
                    <input
                      id="set-break"
                      type="number"
                      min={0}
                      max={480}
                      disabled={!canManageSettings}
                      value={breakDurationMinutes}
                      onChange={(e) => setBreakDurationMinutes(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900 disabled:bg-slate-50"
                    />
                  </div>
                </div>

                <div className="flex items-center gap-2 pt-2">
                  <input
                    id="set-phone-masking"
                    type="checkbox"
                    disabled={!canManageSettings}
                    checked={phoneMaskingEnabled}
                    onChange={(e) => setPhoneMaskingEnabled(e.target.checked)}
                    className="h-4 w-4 rounded border-slate-300"
                  />
                  <label
                    htmlFor="set-phone-masking"
                    className="text-sm text-slate-700"
                  >
                    Enable phone-number masking in Call Logs (CALL-016)
                  </label>
                </div>

                <div className="space-y-3 rounded-lg border border-slate-200 bg-slate-50 p-4">
                  <div className="flex items-center justify-between">
                    <h2 className="text-sm font-semibold text-slate-900">
                      Call Recording Policy &amp; Consent (TBD-004)
                    </h2>
                    <label className="flex items-center gap-2 text-xs font-medium text-slate-700">
                      <input
                        id="set-recording-enabled"
                        type="checkbox"
                        disabled={!canManageSettings}
                        checked={recordingEnabled}
                        onChange={(e) => setRecordingEnabled(e.target.checked)}
                        className="h-4 w-4 rounded border-slate-300"
                      />
                      <span>Enable private audio storage</span>
                    </label>
                  </div>

                  <div>
                    <label
                      htmlFor="set-consent-notice"
                      className="block text-xs font-medium text-slate-600"
                    >
                      Consent Disclosure Text (Shown Before Upload Attestation)
                    </label>
                    <textarea
                      id="set-consent-notice"
                      rows={2}
                      maxLength={500}
                      disabled={!canManageSettings}
                      value={recordingConsentNotice}
                      onChange={(e) => setRecordingConsentNotice(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 disabled:bg-slate-100"
                    />
                  </div>

                  <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                    <div>
                      <label
                        htmlFor="set-recording-quota"
                        className="block text-xs font-medium text-slate-600"
                      >
                        Storage Quota (MB)
                      </label>
                      <input
                        id="set-recording-quota"
                        type="number"
                        min={1}
                        max={1048576}
                        disabled={!canManageSettings}
                        value={recordingQuotaMb}
                        onChange={(e) => setRecordingQuotaMb(e.target.value)}
                        className="mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 disabled:bg-slate-100"
                      />
                    </div>
                    <div>
                      <label
                        htmlFor="set-recording-retention"
                        className="block text-xs font-medium text-slate-600"
                      >
                        Retention Window (Days)
                      </label>
                      <input
                        id="set-recording-retention"
                        type="number"
                        min={1}
                        max={3650}
                        disabled={!canManageSettings}
                        value={recordingRetentionDays}
                        onChange={(e) => setRecordingRetentionDays(e.target.value)}
                        className="mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 disabled:bg-slate-100"
                      />
                    </div>
                  </div>
                </div>

                {canManageSettings ? (
                  <button
                    type="submit"
                    disabled={savingOrg}
                    className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white hover:bg-slate-800 disabled:opacity-60"
                  >
                    {savingOrg ? "Saving..." : "Save Organization Settings"}
                  </button>
                ) : (
                  <p className="text-xs text-slate-500">
                    Read-only view: only Owners and Admins can modify organization settings.
                  </p>
                )}
              </form>
            )}
          </div>
        )}

        {tab === "password" && (
          <div className="max-w-md rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
            <h2 className="text-base font-semibold text-slate-900">Change Password</h2>
            <p className="mt-1 text-xs text-slate-600">
              Requires verifying your current password and rotates active sessions.
            </p>
            <form onSubmit={(e) => void handleChangePassword(e)} className="mt-4 space-y-4">
              <div>
                <label
                  htmlFor="pwd-current"
                  className="block text-sm font-medium text-slate-700"
                >
                  Current Password
                </label>
                <input
                  id="pwd-current"
                  type="password"
                  required
                  value={currentPassword}
                  onChange={(e) => setCurrentPassword(e.target.value)}
                  className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
                />
              </div>
              <div>
                <label
                  htmlFor="pwd-new"
                  className="block text-sm font-medium text-slate-700"
                >
                  New Password
                </label>
                <input
                  id="pwd-new"
                  type="password"
                  required
                  minLength={8}
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
                />
              </div>
              <button
                type="submit"
                disabled={savingPwd}
                className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white hover:bg-slate-800 disabled:opacity-60"
              >
                {savingPwd ? "Updating..." : "Update Password"}
              </button>
            </form>
          </div>
        )}

        {tab === "subscription" && (
          <div className="space-y-3 rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-700 shadow-sm">
            <h2 className="text-base font-semibold text-slate-900">
              Subscription, Payments &amp; GST Invoices
            </h2>
            {hasCapability("billing.manage") ? (
              <div className="flex flex-wrap gap-3">
                <Link
                  href="/billing/subscription"
                  className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white hover:bg-slate-800"
                >
                  Open Plan &amp; Quotas
                </Link>
                <Link
                  href="/billing/invoices"
                  className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-semibold text-slate-800 hover:bg-slate-50"
                >
                  View GST Invoices
                </Link>
                <Link
                  href="/billing/payments"
                  className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-semibold text-slate-800 hover:bg-slate-50"
                >
                  Payment History
                </Link>
              </div>
            ) : (
              <p className="text-xs text-slate-500">
                Only Owners and Finance / Billing users can access billing and invoice records.
              </p>
            )}
          </div>
        )}

        {tab === "ops" && (
          <OpsRetentionPanel
            apiBaseUrl={apiBaseUrl}
            accessToken={accessToken}
            organizationId={orgId}
            canManageSettings={canManageSettings}
          />
        )}

        {tab === "notifications" && (
          <div className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-600 shadow-sm">
            Email notification preference controls (<code>SET-006</code>) are prioritized as{" "}
            <strong>P1</strong> per approved reconciliation <code>R-04</code>.
          </div>
        )}
      </div>
    </AppShell>
  );
}
