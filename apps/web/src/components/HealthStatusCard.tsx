"use client";

import { useCallback, useEffect, useState } from "react";
import { Activity, AlertTriangle, CheckCircle2, RefreshCw } from "lucide-react";
import {
  ApiClientError,
  fetchSystemHealth,
  type SystemHealth,
} from "@/lib/api-client";

type HealthState =
  | { kind: "loading" }
  | { kind: "success"; health: SystemHealth; correlationId: string }
  | { kind: "error"; message: string; code: string; correlationId?: string };

interface HealthStatusCardProps {
  apiBaseUrl: string;
}

export function HealthStatusCard({ apiBaseUrl }: HealthStatusCardProps) {
  const [state, setState] = useState<HealthState>({ kind: "loading" });

  const checkHealth = useCallback(async () => {
    setState({ kind: "loading" });
    try {
      const result = await fetchSystemHealth(apiBaseUrl);
      setState({
        kind: "success",
        health: result.health,
        correlationId: result.correlationId,
      });
    } catch (error) {
      if (error instanceof ApiClientError) {
        setState({
          kind: "error",
          message: error.message,
          code: error.code,
          correlationId: error.correlationId,
        });
        return;
      }
      setState({
        kind: "error",
        message: "Backend API is unreachable. Confirm the API server and CORS origins are configured.",
        code: "NETWORK_ERROR",
      });
    }
  }, [apiBaseUrl]);

  useEffect(() => {
    void checkHealth();
  }, [checkHealth]);

  return (
    <section
      aria-labelledby="api-health-heading"
      className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm"
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          <Activity className="h-5 w-5 text-slate-700" aria-hidden="true" />
          <h2 id="api-health-heading" className="text-base font-semibold text-slate-900">
            Backend API Connectivity{" "}
            <code className="ml-1 rounded bg-slate-100 px-1.5 py-0.5 font-mono text-xs font-normal text-slate-600">
              /api/v1/system/health
            </code>
          </h2>
        </div>

        <button
          type="button"
          onClick={() => void checkHealth()}
          className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm font-medium text-slate-700 transition hover:bg-slate-50 focus:outline-none focus:ring-2 focus:ring-slate-500"
        >
          <RefreshCw className="h-4 w-4" aria-hidden="true" />
          <span>Recheck</span>
        </button>
      </div>

      <p className="mt-2 text-xs text-slate-500">
        Target API Origin: <code className="rounded bg-slate-100 px-1.5 py-0.5">{apiBaseUrl}</code>
      </p>

      {state.kind === "loading" && (
        <div
          role="status"
          aria-live="polite"
          className="mt-4 flex items-center gap-2 rounded-lg border border-slate-200 bg-slate-50 px-4 py-3 text-sm text-slate-700"
        >
          <RefreshCw className="h-4 w-4 animate-spin" aria-hidden="true" />
          <span>Status: Checking API and database readiness...</span>
        </div>
      )}

      {state.kind === "success" && (
        <div
          role="status"
          aria-live="polite"
          className="mt-4 rounded-lg border border-emerald-200 bg-emerald-50 p-4 text-sm text-emerald-950"
        >
          <div className="flex items-center gap-2 font-semibold">
            <CheckCircle2 className="h-4 w-4 text-emerald-700" aria-hidden="true" />
            <span>Status: Connected ({state.health.status})</span>
          </div>
          <dl className="mt-3 grid grid-cols-1 gap-2 sm:grid-cols-2">
            <div>
              <dt className="text-xs font-medium text-emerald-800">Service</dt>
              <dd className="font-mono text-xs">{state.health.service}</dd>
            </div>
            <div>
              <dt className="text-xs font-medium text-emerald-800">Database</dt>
              <dd className="font-mono text-xs">{state.health.database}</dd>
            </div>
            <div>
              <dt className="text-xs font-medium text-emerald-800">Environment</dt>
              <dd className="font-mono text-xs">{state.health.environment}</dd>
            </div>
            <div>
              <dt className="text-xs font-medium text-emerald-800">Correlation ID</dt>
              <dd className="font-mono text-xs break-all">{state.correlationId}</dd>
            </div>
          </dl>
        </div>
      )}

      {state.kind === "error" && (
        <div
          role="alert"
          className="mt-4 rounded-lg border border-amber-300 bg-amber-50 p-4 text-sm text-amber-950"
        >
          <div className="flex items-center gap-2 font-semibold">
            <AlertTriangle className="h-4 w-4 text-amber-700" aria-hidden="true" />
            <span>Status: Unavailable ({state.code})</span>
          </div>
          <p className="mt-1 text-sm">{state.message}</p>
          {state.correlationId && (
            <p className="mt-2 font-mono text-xs text-amber-900">
              Correlation ID: {state.correlationId}
            </p>
          )}
        </div>
      )}
    </section>
  );
}
