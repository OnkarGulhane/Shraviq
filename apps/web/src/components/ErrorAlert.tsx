"use client";

import { AlertTriangle, X } from "lucide-react";
import { ApiClientError } from "@/lib/api-client";

export interface ErrorAlertState {
  message: string;
  correlationId?: string | null;
}

export function toErrorAlert(err: unknown, fallback: string): ErrorAlertState {
  if (err instanceof ApiClientError) {
    return {
      message: err.message,
      correlationId: err.correlationId || null,
    };
  }
  if (err instanceof Error && err.message.trim().length > 0) {
    return { message: err.message };
  }
  return { message: fallback };
}

interface ErrorAlertProps {
  error: ErrorAlertState | string | null | undefined;
  onDismiss?: () => void;
  className?: string;
}

export function ErrorAlert({ error, onDismiss, className = "" }: ErrorAlertProps) {
  if (!error) return null;
  const normalized: ErrorAlertState =
    typeof error === "string" ? { message: error } : error;

  return (
    <div
      role="alert"
      className={`flex items-start justify-between gap-3 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900 ${className}`.trim()}
    >
      <div className="flex items-start gap-2.5">
        <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-red-700" aria-hidden="true" />
        <div>
          <p>{normalized.message}</p>
          {normalized.correlationId && (
            <p className="mt-1 font-mono text-xs text-red-800">
              Reference ID: {normalized.correlationId}
            </p>
          )}
        </div>
      </div>
      {onDismiss && (
        <button
          type="button"
          onClick={onDismiss}
          aria-label="Dismiss error"
          className="rounded p-0.5 text-red-700 hover:bg-red-100"
        >
          <X className="h-4 w-4" aria-hidden="true" />
        </button>
      )}
    </div>
  );
}
