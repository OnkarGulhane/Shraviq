"use client";

import Link from "next/link";
import { AppShell } from "@/components/AppShell";
import { HealthStatusCard } from "@/components/HealthStatusCard";
import { useAuth } from "@/lib/auth-context";

export default function DashboardPage() {
  const { user, apiBaseUrl, hasCapability } = useAuth();
  const activeMembership = user?.memberships.find(
    (m) => m.organizationId === user.activeOrganizationId,
  );

  return (
    <AppShell>
      <div className="space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-slate-900">
              {activeMembership?.organizationName ?? "Workspace Dashboard"}
            </h1>
            <p className="mt-1 text-sm text-slate-600">
              Organization Code:{" "}
              <code className="rounded bg-slate-200 px-1.5 py-0.5 font-mono text-xs text-slate-900">
                {activeMembership?.organizationCode ?? "—"}
              </code>{" "}
              (Workspace identifier only) • Timezone:{" "}
              <strong>{activeMembership?.timezone ?? "—"}</strong>
            </p>
          </div>
          <span className="rounded-full border border-slate-300 bg-white px-3 py-1 text-xs font-semibold text-slate-800">
            Role: {user?.activeRole ?? "—"}
          </span>
        </div>

        <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
          <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
            <h2 className="text-sm font-semibold text-slate-900">Quick Actions</h2>
            <ul className="mt-3 space-y-2 text-sm">
              {(hasCapability("calls.read.own") ||
                hasCapability("calls.read.team") ||
                hasCapability("calls.read.organization")) && (
                <li>
                  <Link href="/calls" className="text-slate-700 underline hover:text-slate-900">
                    Review Call Logs
                  </Link>
                </li>
              )}
              {hasCapability("contacts.manage") && (
                <li>
                  <Link href="/contacts" className="text-slate-700 underline hover:text-slate-900">
                    Manage Contacts &amp; Lead Statuses
                  </Link>
                </li>
              )}
              {hasCapability("followups.manage") && (
                <li>
                  <Link href="/follow-ups" className="text-slate-700 underline hover:text-slate-900">
                    Track Scheduled Follow-ups
                  </Link>
                </li>
              )}
              {hasCapability("opportunities.manage") && (
                <li>
                  <Link href="/opportunities" className="text-slate-700 underline hover:text-slate-900">
                    Manage Opportunities &amp; Deals
                  </Link>
                </li>
              )}
              {hasCapability("reports.read") && (
                <li>
                  <Link href="/reports" className="text-slate-700 underline hover:text-slate-900">
                    View Analytics Reports &amp; Exports
                  </Link>
                </li>
              )}
              {(hasCapability("recordings.read") || hasCapability("transcripts.read")) && (
                <li>
                  <Link href="/recordings" className="text-slate-700 underline hover:text-slate-900">
                    Manage Call Recordings &amp; Transcripts
                  </Link>
                </li>
              )}
              {hasCapability("integrations.manage") && (
                <li>
                  <Link href="/integrations" className="text-slate-700 underline hover:text-slate-900">
                    Configure Webhooks &amp; CRM Integrations
                  </Link>
                </li>
              )}
              {hasCapability("billing.manage") && (
                <li>
                  <Link href="/billing/subscription" className="text-slate-700 underline hover:text-slate-900">
                    Manage Subscription, GST Invoices &amp; Payments
                  </Link>
                </li>
              )}
              {(hasCapability("devices.manage") || hasCapability("calls.read.own")) && (
                <li>
                  <Link href="/org/devices" className="text-slate-700 underline hover:text-slate-900">
                    Pair &amp; Manage Android Devices
                  </Link>
                </li>
              )}
              {(hasCapability("members.manage") || hasCapability("calls.read.team")) && (
                <li>
                  <Link href="/org/employees" className="text-slate-700 underline hover:text-slate-900">
                    Manage Employees &amp; Invitations
                  </Link>
                </li>
              )}
              <li>
                <Link href="/org/teams" className="text-slate-700 underline hover:text-slate-900">
                  View Organization Teams
                </Link>
              </li>
              {hasCapability("audit.read") && (
                <li>
                  <Link href="/org/audit" className="text-slate-700 underline hover:text-slate-900">
                    Review Security Audit Logs
                  </Link>
                </li>
              )}
              <li>
                <Link href="/settings" className="text-slate-700 underline hover:text-slate-900">
                  Organization &amp; Password Settings
                </Link>
              </li>
            </ul>
          </div>

          <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm md:col-span-2">
            <h2 className="text-sm font-semibold text-slate-900">
              Granted Capabilities ({user?.capabilities.length ?? 0})
            </h2>
            <p className="mt-1 text-xs text-slate-500">
              Capabilities are resolved server-side from your active organization membership.
            </p>
            <div className="mt-3 flex flex-wrap gap-1.5">
              {(user?.capabilities ?? []).map((cap) => (
                <span
                  key={cap}
                  className="rounded border border-slate-200 bg-slate-50 px-2 py-0.5 font-mono text-xs text-slate-700"
                >
                  {cap}
                </span>
              ))}
            </div>
          </div>
        </div>

        <HealthStatusCard apiBaseUrl={apiBaseUrl} />
      </div>
    </AppShell>
  );
}
