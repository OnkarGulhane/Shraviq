"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useState } from "react";
import { ApiClientError, acceptInvitation } from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";

function AcceptInviteForm() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const { apiBaseUrl, status, accessToken, user, applySession } = useAuth();

  const [token, setToken] = useState(searchParams.get("token") ?? "");
  const [fullName, setFullName] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const isSignedIn = status === "authenticated" && Boolean(accessToken);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      const session = await acceptInvitation(
        apiBaseUrl,
        isSignedIn
          ? { token }
          : { token, fullName, password },
        accessToken,
      );
      applySession(session);
      router.push("/dashboard");
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Unable to accept invitation",
      );
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="w-full max-w-md rounded-xl border border-slate-200 bg-white p-8 shadow-sm">
      <h1 className="text-2xl font-bold text-slate-900">Accept invitation</h1>
      <p className="mt-1 text-sm text-slate-600">
        {isSignedIn && user
          ? `Accepting as ${user.email}.`
          : "Enter your details to create your account and join the organization."}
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
            htmlFor="invite-token"
            className="block text-sm font-medium text-slate-700"
          >
            Invitation Token
          </label>
          <input
            id="invite-token"
            type="text"
            required
            value={token}
            onChange={(e) => setToken(e.target.value)}
            className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 font-mono text-xs text-slate-900 focus:outline-none focus:ring-2 focus:ring-slate-500"
          />
        </div>

        {!isSignedIn && (
          <>
            <div>
              <label
                htmlFor="invite-name"
                className="block text-sm font-medium text-slate-700"
              >
                Full Name
              </label>
              <input
                id="invite-name"
                type="text"
                required
                minLength={2}
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:outline-none focus:ring-2 focus:ring-slate-500"
              />
            </div>

            <div>
              <label
                htmlFor="invite-password"
                className="block text-sm font-medium text-slate-700"
              >
                Password
              </label>
              <input
                id="invite-password"
                type="password"
                required
                minLength={8}
                autoComplete="new-password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:outline-none focus:ring-2 focus:ring-slate-500"
              />
            </div>
          </>
        )}

        <button
          type="submit"
          disabled={submitting}
          className="w-full rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white transition hover:bg-slate-800 disabled:opacity-60"
        >
          {submitting ? "Joining organization..." : "Accept invitation"}
        </button>
      </form>

      {!isSignedIn && (
        <p className="mt-6 text-center text-sm text-slate-600">
          Already have an account?{" "}
          <Link href="/login" className="font-medium text-slate-900 underline">
            Sign in first
          </Link>
        </p>
      )}
    </div>
  );
}

export default function AcceptInvitePage() {
  return (
    <main className="flex min-h-screen items-center justify-center bg-slate-50 px-4 py-12">
      <Suspense fallback={<div className="text-sm text-slate-600">Loading...</div>}>
        <AcceptInviteForm />
      </Suspense>
    </main>
  );
}
