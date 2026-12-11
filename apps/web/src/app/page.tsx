import Link from "next/link";
import {
  ArrowRight,
  BarChart3,
  Briefcase,
  Mic,
  PhoneCall,
  Plug,
  ShieldCheck,
} from "lucide-react";
import { HealthStatusCard } from "@/components/HealthStatusCard";
import { getPublicEnv } from "@/lib/env";

const PLATFORM_CAPABILITIES = [
  {
    icon: PhoneCall,
    title: "Android Call Sync & Logs",
    description:
      "Idempotent device enrollment, offline call sync, optional phone masking, audited amendments, and filtered exports.",
  },
  {
    icon: Briefcase,
    title: "Contacts, Follow-ups & Deals",
    description:
      "Auto-matched contacts, configurable lead statuses, audited duplicate merges, follow-ups, and deal lifecycle history.",
  },
  {
    icon: BarChart3,
    title: "Analytics Reports & Exports",
    description:
      "Org-timezone working-hour analytics, summary and breakdown tabs, excluded numbers, and sync/async CSV & XLSX exports.",
  },
  {
    icon: Mic,
    title: "Recordings, STT & AI Insights",
    description:
      "Consent-attested private audio storage, verbatim transcripts, prompt-isolated AI summaries, and human-approved follow-ups.",
  },
  {
    icon: Plug,
    title: "Signed Webhooks & CRM Sync",
    description:
      "Zoho CRM (Zoho Flow), automation templates, SSRF-guarded HTTPS webhooks with HMAC-SHA256 signatures, retries, and replay.",
  },
  {
    icon: ShieldCheck,
    title: "Multi-Org RBAC, GST Billing & Ops",
    description:
      "5-role tenant isolation, Razorpay & 18% GST PDF invoices, distributed rate limits, and legal-hold retention governance.",
  },
] as const;

export default function HomePage() {
  const env = getPublicEnv();

  return (
    <main className="mx-auto flex min-h-screen max-w-5xl flex-col gap-8 px-6 py-12">
      <header className="space-y-4">
        <div className="inline-flex items-center gap-2 rounded-full border border-slate-300 bg-white px-3 py-1 text-xs font-medium text-slate-700">
          <span>Call Intelligence &amp; Sales CRM</span>
          <span aria-hidden="true">•</span>
          <span>Environment: {env.appEnv}</span>
        </div>
        <h1 className="text-3xl font-bold tracking-tight text-slate-900">
          {env.appName} Platform
        </h1>
        <p className="max-w-2xl text-sm text-slate-600">
          Multi-tenant B2B call management and conversation intelligence for inside-sales teams—with
          Android call capture, CRM workflows, analytics reports, AI transcription insights, signed
          webhooks, and GST billing.
        </p>

        <div className="flex flex-wrap gap-3 pt-1">
          <Link
            href="/login"
            className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white hover:bg-slate-800"
          >
            <span>Sign In</span>
            <ArrowRight className="h-4 w-4" aria-hidden="true" />
          </Link>
          <Link
            href="/register"
            className="inline-flex items-center rounded-lg border border-slate-300 bg-white px-4 py-2 text-sm font-medium text-slate-800 hover:bg-slate-50"
          >
            Create Account
          </Link>
          <Link
            href="/dashboard"
            className="inline-flex items-center rounded-lg border border-slate-300 bg-white px-4 py-2 text-sm font-medium text-slate-800 hover:bg-slate-50"
          >
            Open Workspace
          </Link>
        </div>
      </header>

      <HealthStatusCard apiBaseUrl={env.apiBaseUrl} />

      <section aria-labelledby="platform-capabilities-heading" className="space-y-4">
        <h2
          id="platform-capabilities-heading"
          className="text-sm font-semibold uppercase tracking-wider text-slate-500"
        >
          Platform Capabilities
        </h2>
        <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
          {PLATFORM_CAPABILITIES.map(({ icon: Icon, title, description }) => (
            <div key={title} className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
              <Icon className="h-5 w-5 text-slate-700" aria-hidden="true" />
              <h3 className="mt-3 text-sm font-semibold text-slate-900">{title}</h3>
              <p className="mt-1 text-xs text-slate-600">{description}</p>
            </div>
          ))}
        </div>
      </section>

      <section className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
        <h2 className="text-sm font-semibold text-slate-900">
          Inside the Authenticated Workspace
        </h2>
        <p className="mt-1 text-xs text-slate-600">
          Sign in or create an account and organization to unlock the full navigation shell across
          all modules:
        </p>
        <div className="mt-3 flex flex-wrap gap-2">
          {[
            "Dashboard",
            "Call Logs",
            "Contacts",
            "Follow-ups",
            "Deals",
            "Reports",
            "Recordings & AI",
            "Integrations",
            "Billing & GST",
            "Employees & Teams",
            "Devices",
            "Audit Logs",
            "Settings & Retention",
          ].map((label) => (
            <span
              key={label}
              className="rounded-full border border-slate-200 bg-slate-50 px-3 py-1 text-xs font-medium text-slate-700"
            >
              {label}
            </span>
          ))}
        </div>
      </section>
    </main>
  );
}
