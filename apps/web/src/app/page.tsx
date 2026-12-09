import Link from "next/link";
import { ShieldCheck, Layers, Server, ArrowRight } from "lucide-react";
import { HealthStatusCard } from "@/components/HealthStatusCard";
import { getPublicEnv } from "@/lib/env";

export default function HomePage() {
  const env = getPublicEnv();

  return (
    <main className="mx-auto flex min-h-screen max-w-4xl flex-col gap-8 px-6 py-12">
      <header className="space-y-4">
        <div className="inline-flex items-center gap-2 rounded-full border border-slate-300 bg-white px-3 py-1 text-xs font-medium text-slate-700">
          <span>Phase 2 Identity &amp; Tenancy</span>
          <span aria-hidden="true">•</span>
          <span>Environment: {env.appEnv}</span>
        </div>
        <h1 className="text-3xl font-bold tracking-tight text-slate-900">
          {env.appName} Platform
        </h1>
        <p className="max-w-2xl text-sm text-slate-600">
          AI-Powered Call Management &amp; Conversation Intelligence Platform with multi-tenant
          organization isolation, role-based capabilities, team hierarchy, and audit logging.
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

      <section aria-labelledby="foundation-cards-heading" className="space-y-4">
        <h2
          id="foundation-cards-heading"
          className="text-sm font-semibold uppercase tracking-wider text-slate-500"
        >
          Platform Foundation Capabilities
        </h2>
        <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
          <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
            <Server className="h-5 w-5 text-slate-700" aria-hidden="true" />
            <h3 className="mt-3 text-sm font-semibold text-slate-900">
              Identity &amp; Session Security
            </h3>
            <p className="mt-1 text-xs text-slate-600">
              Short-lived bearer access tokens, HttpOnly rotating refresh cookies with reuse
              detection, and single-use password reset flows.
            </p>
          </div>
          <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
            <ShieldCheck className="h-5 w-5 text-slate-700" aria-hidden="true" />
            <h3 className="mt-3 text-sm font-semibold text-slate-900">
              Tenant Isolation &amp; RBAC
            </h3>
            <p className="mt-1 text-xs text-slate-600">
              Backend-derived organization membership, capability permissions across 5 roles, team
              scoping, and append-only audit trails.
            </p>
          </div>
          <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
            <Layers className="h-5 w-5 text-slate-700" aria-hidden="true" />
            <h3 className="mt-3 text-sm font-semibold text-slate-900">
              Portable Deployment
            </h3>
            <p className="mt-1 text-xs text-slate-600">
              Independent Vercel web build and Dockerized Render API + worker images backed by
              standard PostgreSQL.
            </p>
          </div>
        </div>
      </section>
    </main>
  );
}
