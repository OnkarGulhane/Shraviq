"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useMemo, useState } from "react";
import {
  Activity,
  BarChart3,
  Building2,
  Check,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  Copy,
  CreditCard,
  FileAudio,
  Handshake,
  LayoutDashboard,
  ListTodo,
  LogOut,
  Menu,
  PhoneCall,
  ScrollText,
  Settings,
  Smartphone,
  Users,
  UsersRound,
  Webhook,
  X,
} from "lucide-react";
import { ErrorAlert, type ErrorAlertState, toErrorAlert } from "@/components/ErrorAlert";
import { useAuth } from "@/lib/auth-context";

interface NavItem {
  href: string;
  label: string;
  icon: React.ComponentType<{ className?: string }>;
  visible: boolean;
  matchPrefix?: string;
}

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
  const [switchError, setSwitchError] = useState<ErrorAlertState | null>(null);
  const [switching, setSwitching] = useState(false);
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);
  const [manageOpen, setManageOpen] = useState(true);
  const [copiedCode, setCopiedCode] = useState(false);

  useEffect(() => {
    setMobileMenuOpen(false);
  }, [pathname]);

  useEffect(() => {
    if (status === "unauthenticated") {
      router.replace("/login");
    } else if (
      status === "authenticated" &&
      user &&
      !allowWithoutOrganization &&
      user.memberships.length === 0
    ) {
      router.replace("/onboarding");
    }
  }, [allowWithoutOrganization, router, status, user]);

  const activeMembership = useMemo(
    () =>
      user?.memberships.find((m) => m.organizationId === user.activeOrganizationId) ??
      user?.memberships[0] ??
      null,
    [user],
  );

  const hasOrg = Boolean(user?.activeOrganizationId || activeMembership);

  const primaryNav: NavItem[] = [
    {
      href: "/dashboard",
      label: "Dashboard",
      icon: LayoutDashboard,
      visible: hasOrg || !allowWithoutOrganization,
    },
    {
      href: "/calls",
      label: "Call Logs",
      icon: PhoneCall,
      visible: hasCapability("calls.read.own"),
    },
    {
      href: "/contacts",
      label: "Contacts",
      icon: Users,
      visible: hasCapability("contacts.manage"),
    },
    {
      href: "/follow-ups",
      label: "Follow-ups",
      icon: ListTodo,
      visible: hasCapability("followups.manage"),
    },
    {
      href: "/opportunities",
      label: "Deals",
      icon: Handshake,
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
      icon: FileAudio,
      visible: hasCapability("recordings.read"),
    },
  ];

  const platformNav: NavItem[] = [
    {
      href: "/integrations",
      label: "Integrations",
      icon: Webhook,
      visible: hasCapability("integrations.manage"),
    },
    {
      href: "/billing/subscription",
      label: "Billing",
      icon: CreditCard,
      visible: hasCapability("billing.manage"),
      matchPrefix: "/billing",
    },
  ];

  const manageNav: NavItem[] = [
    {
      href: "/org/devices",
      label: "Devices",
      icon: Smartphone,
      visible: hasCapability("devices.manage") || hasCapability("calls.read.own"),
    },
    {
      href: "/org/employees",
      label: "Employees",
      icon: UsersRound,
      visible: hasCapability("members.manage"),
    },
    {
      href: "/org/teams",
      label: "Teams",
      icon: Building2,
      visible: hasOrg,
    },
    {
      href: "/org/audit",
      label: "Audit Logs",
      icon: ScrollText,
      visible: hasCapability("audit.read"),
    },
    {
      href: "/settings",
      label: "Settings",
      icon: Settings,
      visible: hasOrg,
    },
  ];

  if (status === "loading" || status === "unauthenticated" || !user) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-50">
        <div
          role="status"
          className="rounded-xl border border-slate-200 bg-white px-6 py-4 text-sm text-slate-600 shadow-sm"
        >
          Verifying authenticated workspace session...
        </div>
      </div>
    );
  }

  const handleOrgSwitch = async (organizationId: string) => {
    setSwitchError(null);
    setSwitching(true);
    try {
      await selectOrganization(organizationId);
    } catch (err) {
      setSwitchError(toErrorAlert(err, "Unable to switch organization"));
    } finally {
      setSwitching(false);
    }
  };

  const handleLogout = async () => {
    await logout();
    router.replace("/login");
  };

  const handleCopyOrgCode = async () => {
    if (!activeMembership?.organizationCode || typeof navigator === "undefined") return;
    try {
      await navigator.clipboard.writeText(activeMembership.organizationCode);
      setCopiedCode(true);
      window.setTimeout(() => setCopiedCode(false), 1800);
    } catch {
      // Clipboard unavailable in restricted contexts
    }
  };

  const isActiveItem = (item: NavItem) => {
    if (item.matchPrefix && pathname.startsWith(item.matchPrefix)) return true;
    return pathname === item.href;
  };

  const renderNavLink = (item: NavItem) => {
    const active = isActiveItem(item);
    const Icon = item.icon;
    return (
      <Link
        key={item.href}
        href={item.href}
        title={sidebarCollapsed ? item.label : undefined}
        className={`flex items-center gap-2.5 rounded-lg px-3 py-2 text-sm font-medium transition ${
          active
            ? "bg-slate-900 text-white shadow-sm"
            : "text-slate-600 hover:bg-slate-100 hover:text-slate-900"
        } ${sidebarCollapsed ? "justify-center px-2" : ""}`}
      >
        <Icon className="h-4 w-4 shrink-0" />
        {!sidebarCollapsed && <span className="truncate">{item.label}</span>}
      </Link>
    );
  };

  const sidebarContent = (
    <div className="flex h-full flex-col">
      <div className="flex h-16 items-center justify-between border-b border-slate-200 px-4">
        <Link href="/dashboard" className="flex items-center gap-2.5 overflow-hidden">
          <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-slate-900 text-sky-400">
            <Activity className="h-4 w-4" aria-hidden="true" />
          </span>
          {!sidebarCollapsed && (
            <div className="min-w-0">
              <span className="block truncate text-base font-bold tracking-tight text-slate-900">
                CallOS
              </span>
              <span className="block truncate text-[11px] font-medium text-slate-500">
                Revenue &amp; Call Ops
              </span>
            </div>
          )}
        </Link>

        <button
          type="button"
          onClick={() => setSidebarCollapsed((c) => !c)}
          aria-label={sidebarCollapsed ? "Expand sidebar" : "Collapse sidebar"}
          className="hidden rounded-md p-1 text-slate-500 hover:bg-slate-100 hover:text-slate-900 lg:inline-flex"
        >
          {sidebarCollapsed ? (
            <ChevronRight className="h-4 w-4" aria-hidden="true" />
          ) : (
            <ChevronLeft className="h-4 w-4" aria-hidden="true" />
          )}
        </button>

        <button
          type="button"
          onClick={() => setMobileMenuOpen(false)}
          aria-label="Close navigation menu"
          className="rounded-md p-1 text-slate-500 hover:bg-slate-100 lg:hidden"
        >
          <X className="h-5 w-5" aria-hidden="true" />
        </button>
      </div>

      <nav
        aria-label="Workspace navigation"
        className="flex-1 space-y-5 overflow-y-auto px-3 py-4"
      >
        <div className="space-y-1">
          {!sidebarCollapsed && (
            <p className="px-3 text-[11px] font-semibold uppercase tracking-wider text-slate-400">
              Workspace
            </p>
          )}
          {primaryNav.filter((item) => item.visible).map(renderNavLink)}
        </div>

        {platformNav.some((item) => item.visible) && (
          <div className="space-y-1">
            {!sidebarCollapsed && (
              <p className="px-3 text-[11px] font-semibold uppercase tracking-wider text-slate-400">
                Automation &amp; Billing
              </p>
            )}
            {platformNav.filter((item) => item.visible).map(renderNavLink)}
          </div>
        )}

        {manageNav.some((item) => item.visible) && (
          <div className="space-y-1">
            {!sidebarCollapsed ? (
              <button
                type="button"
                onClick={() => setManageOpen((prev) => !prev)}
                aria-expanded={manageOpen}
                className="flex w-full items-center justify-between px-3 py-1 text-[11px] font-semibold uppercase tracking-wider text-slate-400 hover:text-slate-600"
              >
                <span>Manage</span>
                <ChevronDown
                  className={`h-3.5 w-3.5 transition-transform ${
                    manageOpen ? "" : "-rotate-90"
                  }`}
                  aria-hidden="true"
                />
              </button>
            ) : (
              <div className="my-2 border-t border-slate-200" />
            )}
            {(manageOpen || sidebarCollapsed) &&
              manageNav.filter((item) => item.visible).map(renderNavLink)}
          </div>
        )}
      </nav>

      <div className="border-t border-slate-200 p-3">
        {!sidebarCollapsed ? (
          <div className="rounded-lg bg-slate-50 p-3">
            <div className="flex items-center justify-between gap-2">
              <div className="min-w-0">
                <p className="truncate text-xs font-semibold text-slate-900">
                  {user.fullName}
                </p>
                <p className="truncate text-[11px] text-slate-500">{user.email}</p>
              </div>
              {user.activeRole && (
                <span className="shrink-0 rounded bg-slate-200 px-1.5 py-0.5 text-[10px] font-semibold text-slate-700">
                  {user.activeRole}
                </span>
              )}
            </div>
            {activeMembership && (
              <p className="mt-1.5 truncate text-[11px] text-slate-500">
                TZ: {activeMembership.timezone}
              </p>
            )}
            <button
              type="button"
              onClick={() => void handleLogout()}
              className="mt-2.5 inline-flex w-full items-center justify-center gap-1.5 rounded-md border border-slate-300 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100"
            >
              <LogOut className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Sign out</span>
            </button>
          </div>
        ) : (
          <button
            type="button"
            title="Sign out"
            aria-label="Sign out"
            onClick={() => void handleLogout()}
            className="flex w-full items-center justify-center rounded-lg border border-slate-300 p-2 text-slate-700 hover:bg-slate-100"
          >
            <LogOut className="h-4 w-4" aria-hidden="true" />
          </button>
        )}
      </div>
    </div>
  );

  return (
    <div className="flex min-h-screen bg-slate-50 text-slate-900">
      {/* Desktop sidebar */}
      <aside
        className={`hidden shrink-0 border-r border-slate-200 bg-white transition-all lg:sticky lg:top-0 lg:block lg:h-screen ${
          sidebarCollapsed ? "w-16" : "w-64"
        }`}
      >
        {sidebarContent}
      </aside>

      {/* Mobile slide-over navigation drawer */}
      {mobileMenuOpen && (
        <div className="fixed inset-0 z-50 flex lg:hidden">
          <div
            className="fixed inset-0 bg-slate-900/50"
            onClick={() => setMobileMenuOpen(false)}
          />
          <aside className="relative z-10 flex h-full w-72 max-w-[85vw] flex-col bg-white shadow-xl">
            {sidebarContent}
          </aside>
        </div>
      )}

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-20 border-b border-slate-200 bg-white/95 backdrop-blur">
          <div className="flex h-16 items-center justify-between gap-3 px-4 sm:px-6 lg:px-8">
            <div className="flex items-center gap-3">
              <button
                type="button"
                onClick={() => setMobileMenuOpen(true)}
                aria-label="Open navigation menu"
                className="inline-flex rounded-lg border border-slate-300 p-2 text-slate-700 hover:bg-slate-100 lg:hidden"
              >
                <Menu className="h-4 w-4" aria-hidden="true" />
              </button>

              {user.memberships.length > 0 && (
                <div className="flex items-center gap-2">
                  <label htmlFor="header-org-switcher" className="sr-only">
                    Active organization
                  </label>
                  <select
                    id="header-org-switcher"
                    name="activeOrganizationId"
                    aria-label="Active organization"
                    disabled={switching}
                    value={activeMembership?.organizationId ?? ""}
                    onChange={(e) => void handleOrgSwitch(e.target.value)}
                    className="max-w-[220px] truncate rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-800 sm:max-w-xs"
                  >
                    {user.memberships.map((m) => (
                      <option key={m.organizationId} value={m.organizationId}>
                        {m.organizationName} ({m.role})
                      </option>
                    ))}
                  </select>
                </div>
              )}
            </div>

            <div className="flex items-center gap-2.5">
              {activeMembership?.organizationCode && (
                <button
                  type="button"
                  onClick={() => void handleCopyOrgCode()}
                  title="Copy Organization Code for Android device pairing"
                  className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100"
                >
                  <span className="hidden text-slate-500 sm:inline">Org Code:</span>
                  <span className="font-mono font-semibold text-slate-900">
                    {activeMembership.organizationCode}
                  </span>
                  {copiedCode ? (
                    <Check className="h-3.5 w-3.5 text-emerald-600" aria-hidden="true" />
                  ) : (
                    <Copy className="h-3.5 w-3.5 text-slate-400" aria-hidden="true" />
                  )}
                </button>
              )}

              <button
                type="button"
                onClick={() => void handleLogout()}
                className="inline-flex items-center gap-1 rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50 sm:hidden"
              >
                <LogOut className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Sign out</span>
              </button>
            </div>
          </div>

          {switchError && (
            <div className="border-t border-slate-100 px-4 py-2 sm:px-6 lg:px-8">
              <ErrorAlert error={switchError} onDismiss={() => setSwitchError(null)} />
            </div>
          )}
        </header>

        <main className="mx-auto w-full max-w-7xl flex-1 px-4 py-6 sm:px-6 lg:px-8">
          <div key={user.activeOrganizationId ?? "no-org"}>{children}</div>
        </main>
      </div>
    </div>
  );
}
