"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import {
  BarChart3,
  Briefcase,
  Building2,
  CalendarClock,
  ClipboardList,
  Contact,
  CreditCard,
  LayoutDashboard,
  LogOut,
  Mic,
  PhoneCall,
  Plug,
  PlusCircle,
  Settings,
  Smartphone,
  Users,
  UsersRound,
} from "lucide-react";
import { useAuth } from "@/lib/auth-context";

interface AppShellProps {
  children: React.ReactNode;
  allowWithoutOrganization?: boolean;
}

export function AppShell({
  children,
  allowWithoutOrganization = false,
}: AppShellProps) {
  const router = useRouter();
  const pathname = usePathname();
  const { status, user, logout, selectOrganization, hasCapability } = useAuth();
  const [switchError, setSwitchError] = useState<string | null>(null);
  const [switching, setSwitching] = useState(false);

  useEffect(() => {
    if (status === "unauthenticated") {
      router.replace("/login");
    }
  }, [router, status]);

  if (status === "loading" || status === "unauthenticated" || !user) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-50 px-4">
        <div
          role="status"
          aria-live="polite"
          className="rounded-xl border border-slate-200 bg-white px-6 py-4 text-sm text-slate-700 shadow-sm"
        >
          Verifying authenticated session...
        </div>
      </div>
    );
  }

  const handleOrgSwitch = async (orgId: string) => {
    setSwitchError(null);
    setSwitching(true);
    try {
      await selectOrganization(orgId);
    } catch (err) {
      setSwitchError(
        err instanceof Error ? err.message : "Unable to switch organization",
      );
    } finally {
      setSwitching(false);
    }
  };

  if (!allowWithoutOrganization && !user.activeOrganizationId) {
    return (
      <div className="mx-auto flex min-h-screen max-w-2xl flex-col justify-center gap-6 px-6 py-12">
        <div className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
          <div className="flex items-center justify-between">
            <h1 className="text-xl font-semibold text-slate-900">
              Select or Create an Organization
            </h1>
            <button
              type="button"
              onClick={() => void logout().then(() => router.push("/login"))}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
            >
              <LogOut className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Sign out</span>
            </button>
          </div>
          <p className="mt-2 text-sm text-slate-600">
            Signed in as <strong>{user.email}</strong>. Select an active workspace
            to continue, or create a new organization.
          </p>

          {switchError && (
            <div
              role="alert"
              className="mt-4 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-900"
            >
              {switchError}
            </div>
          )}

          {user.memberships.length > 0 && (
            <ul className="mt-4 space-y-2">
              {user.memberships.map((m) => (
                <li key={m.membershipId}>
                  <button
                    type="button"
                    disabled={switching}
                    onClick={() => void handleOrgSwitch(m.organizationId)}
                    className="flex w-full items-center justify-between rounded-lg border border-slate-200 px-4 py-3 text-left transition hover:border-slate-400 hover:bg-slate-50 disabled:opacity-60"
                  >
                    <div>
                      <p className="text-sm font-semibold text-slate-900">
                        {m.organizationName}
                      </p>
                      <p className="text-xs text-slate-500">
                        Code: {m.organizationCode} • Timezone: {m.timezone}
                      </p>
                    </div>
                    <span className="rounded-full bg-slate-100 px-2.5 py-1 text-xs font-medium text-slate-700">
                      {m.role}
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          )}

          <div className="mt-6 border-t border-slate-200 pt-4">
            <Link
              href="/onboarding"
              className="inline-flex items-center gap-2 rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white hover:bg-slate-800"
            >
              <PlusCircle className="h-4 w-4" aria-hidden="true" />
              <span>Create New Organization</span>
            </Link>
          </div>
        </div>
      </div>
    );
  }

  const activeMembership = user.memberships.find(
    (m) => m.organizationId === user.activeOrganizationId,
  );

  const canViewCalls =
    hasCapability("calls.read.own") ||
    hasCapability("calls.read.team") ||
    hasCapability("calls.read.organization");

  const navItems = [
    {
      href: "/dashboard",
      label: "Dashboard",
      icon: LayoutDashboard,
      visible: true,
    },
    {
      href: "/calls",
      label: "Call Logs",
      icon: PhoneCall,
      visible: canViewCalls,
    },
    {
      href: "/contacts",
      label: "Contacts",
      icon: Contact,
      visible: hasCapability("contacts.manage"),
    },
    {
      href: "/follow-ups",
      label: "Follow-ups",
      icon: CalendarClock,
      visible: hasCapability("followups.manage"),
    },
    {
      href: "/opportunities",
      label: "Deals",
      icon: Briefcase,
      visible: hasCapability("opportunities.manage"),
    },
    {
      href: "/reports",
      label: "Reports",
      icon: BarChart3,
      visible: hasCapability("reports.read"),
    },
    {
      href: "/recordings",
      label: "Recordings",
      icon: Mic,
      visible:
        hasCapability("recordings.read") || hasCapability("transcripts.read"),
    },
    {
      href: "/integrations",
      label: "Integrations",
      icon: Plug,
      visible: hasCapability("integrations.manage"),
    },
    {
      href: "/billing/subscription",
      label: "Billing",
      icon: CreditCard,
      visible: hasCapability("billing.manage"),
    },
    {
      href: "/org/employees",
      label: "Employees",
      icon: Users,
      visible:
        hasCapability("members.manage") || hasCapability("calls.read.team"),
    },
    {
      href: "/org/devices",
      label: "Devices",
      icon: Smartphone,
      visible:
        hasCapability("devices.manage") || hasCapability("calls.read.own"),
    },
    {
      href: "/org/teams",
      label: "Teams",
      icon: UsersRound,
      visible: Boolean(user.activeOrganizationId),
    },
    {
      href: "/org/audit",
      label: "Audit Logs",
      icon: ClipboardList,
      visible: hasCapability("audit.read"),
    },
    {
      href: "/settings",
      label: "Settings",
      icon: Settings,
      visible: Boolean(user.activeOrganizationId),
    },
  ].filter((item) => item.visible);

  return (
    <div className="min-h-screen bg-slate-50">
      <header className="border-b border-slate-200 bg-white">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-4 px-6 py-3">
          <div className="flex items-center gap-4">
            <Link
              href="/dashboard"
              className="flex items-center gap-2 text-base font-bold text-slate-900"
            >
              <Building2 className="h-5 w-5 text-slate-700" aria-hidden="true" />
              <span>CallOS</span>
            </Link>

            {user.memberships.length > 0 && (
              <div className="flex items-center gap-2">
                <label htmlFor="active-org-select" className="sr-only">
                  Active organization
                </label>
                <select
                  id="active-org-select"
                  value={user.activeOrganizationId ?? ""}
                  disabled={switching}
                  onChange={(e) => void handleOrgSwitch(e.target.value)}
                  className="rounded-lg border border-slate-300 bg-white px-2.5 py-1 text-xs font-medium text-slate-800 focus:outline-none focus:ring-2 focus:ring-slate-500"
                >
                  {user.memberships.map((m) => (
                    <option key={m.organizationId} value={m.organizationId}>
                      {m.organizationName} ({m.role})
                    </option>
                  ))}
                </select>
                <Link
                  href="/onboarding"
                  className="text-xs font-medium text-slate-600 underline hover:text-slate-900"
                >
                  + New Org
                </Link>
              </div>
            )}
          </div>

          <div className="flex items-center gap-3 text-xs text-slate-700">
            <span>
              {user.fullName}{" "}
              {activeMembership && (
                <span className="ml-1 rounded bg-slate-100 px-2 py-0.5 font-medium">
                  {activeMembership.role}
                </span>
              )}
            </span>
            <button
              type="button"
              onClick={() => void logout().then(() => router.push("/login"))}
              className="inline-flex items-center gap-1 rounded-lg border border-slate-300 px-2.5 py-1.5 font-medium text-slate-700 hover:bg-slate-50"
            >
              <LogOut className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Sign out</span>
            </button>
          </div>
        </div>

        <nav
          aria-label="Workspace navigation"
          className="mx-auto flex max-w-6xl gap-1 overflow-x-auto px-6 pb-2"
        >
          {navItems.map((item) => {
            const Icon = item.icon;
            const active = pathname === item.href;
            return (
              <Link
                key={item.href}
                href={item.href}
                aria-current={active ? "page" : undefined}
                className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-sm font-medium transition ${
                  active
                    ? "bg-slate-900 text-white"
                    : "text-slate-600 hover:bg-slate-100 hover:text-slate-900"
                }`}
              >
                <Icon className="h-4 w-4" aria-hidden="true" />
                <span>{item.label}</span>
              </Link>
            );
          })}
        </nav>
      </header>

      <main className="mx-auto max-w-6xl px-6 py-8">
        {switchError && (
          <div
            role="alert"
            className="mb-4 rounded-lg border border-red-200 bg-red-50 px-4 py-2 text-sm text-red-900"
          >
            {switchError}
          </div>
        )}
        {children}
      </main>
    </div>
  );
}
