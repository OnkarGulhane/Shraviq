"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { AppShell } from "@/components/AppShell";
import { ApiClientError, createOrganization } from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";

export default function OnboardingPage() {
  const router = useRouter();
  const { apiBaseUrl, accessToken, selectOrganization } = useAuth();

  const [name, setName] = useState("");
  const [industry, setIndustry] = useState("Sales");
  const [teamSize, setTeamSize] = useState("1-10");
  const [timezone, setTimezone] = useState("Asia/Kolkata");
  const [currency, setCurrency] = useState("INR");
  const [workingStartTime, setWorkingStartTime] = useState("09:30");
  const [workingEndTime, setWorkingEndTime] = useState("18:30");
  const [breakDurationMinutes, setBreakDurationMinutes] = useState("60");
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken) {
      return;
    }
    setError(null);
    setSubmitting(true);
    try {
      const org = await createOrganization(apiBaseUrl, accessToken, {
        name,
        industry,
        teamSize,
        timezone,
        currency,
        workingStartTime: `${workingStartTime}:00`,
        workingEndTime: `${workingEndTime}:00`,
        breakDurationMinutes: Number(breakDurationMinutes),
      });
      await selectOrganization(org.id);
      router.push("/dashboard");
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Unable to create organization",
      );
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <AppShell allowWithoutOrganization>
      <div className="mx-auto max-w-xl rounded-xl border border-slate-200 bg-white p-8 shadow-sm">
        <h1 className="text-2xl font-bold text-slate-900">
          Create your organization
        </h1>
        <p className="mt-1 text-sm text-slate-600">
          Set up your workspace profile, timezone, and schedule-based working hours.
        </p>

        {error && (
          <div
            role="alert"
            className="mt-4 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-900"
          >
            {error}
          </div>
        )}

        <form onSubmit={(e) => void handleSubmit(e)} className="mt-6 space-y-4">
          <div>
            <label
              htmlFor="org-name"
              className="block text-sm font-medium text-slate-700"
            >
              Company / Organization Name
            </label>
            <input
              id="org-name"
              type="text"
              required
              minLength={2}
              value={name}
              onChange={(e) => setName(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
            />
          </div>

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div>
              <label
                htmlFor="org-industry"
                className="block text-sm font-medium text-slate-700"
              >
                Industry
              </label>
              <input
                id="org-industry"
                type="text"
                value={industry}
                onChange={(e) => setIndustry(e.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
              />
            </div>

            <div>
              <label
                htmlFor="org-team-size"
                className="block text-sm font-medium text-slate-700"
              >
                Team Size
              </label>
              <select
                id="org-team-size"
                value={teamSize}
                onChange={(e) => setTeamSize(e.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900"
              >
                <option value="1-10">1-10</option>
                <option value="11-50">11-50</option>
                <option value="51-200">51-200</option>
                <option value="200+">200+</option>
              </select>
            </div>
          </div>

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div>
              <label
                htmlFor="org-timezone"
                className="block text-sm font-medium text-slate-700"
              >
                Timezone (IANA)
              </label>
              <select
                id="org-timezone"
                value={timezone}
                onChange={(e) => setTimezone(e.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900"
              >
                <option value="Asia/Kolkata">Asia/Kolkata</option>
                <option value="UTC">UTC</option>
                <option value="America/New_York">America/New_York</option>
                <option value="Europe/London">Europe/London</option>
                <option value="Asia/Dubai">Asia/Dubai</option>
                <option value="Asia/Singapore">Asia/Singapore</option>
              </select>
            </div>

            <div>
              <label
                htmlFor="org-currency"
                className="block text-sm font-medium text-slate-700"
              >
                Currency
              </label>
              <input
                id="org-currency"
                type="text"
                maxLength={3}
                value={currency}
                onChange={(e) => setCurrency(e.target.value.toUpperCase())}
                className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm uppercase text-slate-900"
              />
            </div>
          </div>

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
            <div>
              <label
                htmlFor="org-start"
                className="block text-sm font-medium text-slate-700"
              >
                Work Start
              </label>
              <input
                id="org-start"
                type="time"
                required
                value={workingStartTime}
                onChange={(e) => setWorkingStartTime(e.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
              />
            </div>
            <div>
              <label
                htmlFor="org-end"
                className="block text-sm font-medium text-slate-700"
              >
                Work End
              </label>
              <input
                id="org-end"
                type="time"
                required
                value={workingEndTime}
                onChange={(e) => setWorkingEndTime(e.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
              />
            </div>
            <div>
              <label
                htmlFor="org-break"
                className="block text-sm font-medium text-slate-700"
              >
                Break (mins)
              </label>
              <input
                id="org-break"
                type="number"
                min={0}
                max={480}
                required
                value={breakDurationMinutes}
                onChange={(e) => setBreakDurationMinutes(e.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900"
              />
            </div>
          </div>

          <button
            type="submit"
            disabled={submitting}
            className="w-full rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white hover:bg-slate-800 disabled:opacity-60"
          >
            {submitting ? "Creating workspace..." : "Create organization"}
          </button>
        </form>
      </div>
    </AppShell>
  );
}
