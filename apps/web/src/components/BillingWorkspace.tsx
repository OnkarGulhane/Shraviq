"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState } from "react";
import { AppShell } from "@/components/AppShell";
import { ConfirmActionModal } from "@/components/ConfirmActionModal";
import { ErrorAlert, type ErrorAlertState, toErrorAlert } from "@/components/ErrorAlert";
import {
  type AddonView,
  type BillingCycle,
  type BillingOverviewResponse,
  type CheckoutSessionView,
  type InvoiceView,
  type PaymentTransactionView,
  type PlanView,
  cancelBillingSubscription,
  createBillingCheckout,
  downloadInvoicePdfBlob,
  fetchBillingOverview,
  listBillingInvoices,
  listBillingPayments,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";
import { formatInOrgTimezone, formatStorageBytes } from "@/lib/format";

export type BillingTab = "subscription" | "invoices" | "payments";

function formatPaise(currency: string, paise: number): string {
  return `${currency} ${(paise / 100).toFixed(2)}`;
}

export function BillingWorkspace({ initialTab }: { initialTab: BillingTab }) {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const activeOrg = user?.memberships.find((m) => m.organizationId === orgId);
  const orgTimezone = activeOrg?.timezone ?? "Asia/Kolkata";

  const canManageBilling = hasCapability("billing.manage");

  const [tab, setTab] = useState<BillingTab>(initialTab);
  const [overview, setOverview] = useState<BillingOverviewResponse | null>(
    null,
  );
  const [payments, setPayments] = useState<PaymentTransactionView[]>([]);
  const [invoices, setInvoices] = useState<InvoiceView[]>([]);

  const [billingCycle, setBillingCycle] = useState<BillingCycle>("MONTHLY");
  const [seatInput, setSeatInput] = useState("4");
  const [extraSeatsInput, setExtraSeatsInput] = useState("1");
  const hasInitializedSeats = useRef(false);
  const [pendingCheckout, setPendingCheckout] =
    useState<CheckoutSessionView | null>(null);
  const [showCancelModal, setShowCancelModal] = useState(false);

  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [downloadingId, setDownloadingId] = useState<string | null>(null);
  const [error, setError] = useState<ErrorAlertState | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  useEffect(() => {
    setTab(initialTab);
  }, [initialTab]);

  useEffect(() => {
    hasInitializedSeats.current = false;
  }, [orgId]);

  const loadBilling = useCallback(async () => {
    if (!accessToken || !orgId || !canManageBilling) {
      setLoading(false);
      return;
    }
    setLoading((prev) => (prev ? true : false));
    setRefreshing(true);
    setError(null);
    try {
      const [ov, payList, invList] = await Promise.all([
        fetchBillingOverview(apiBaseUrl, accessToken, orgId),
        listBillingPayments(apiBaseUrl, accessToken, orgId),
        listBillingInvoices(apiBaseUrl, accessToken, orgId),
      ]);
      setOverview(ov);
      setPayments(payList);
      setInvoices(invList);
      if (!hasInitializedSeats.current) {
        hasInitializedSeats.current = true;
        setSeatInput(
          String(
            Math.max(1, ov.subscription.usedSeats, ov.subscription.seatLimit),
          ),
        );
        setBillingCycle(ov.subscription.billingCycle);
      }
    } catch (err) {
      setError(toErrorAlert(err, "Unable to load billing details"));
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, [accessToken, apiBaseUrl, canManageBilling, orgId]);

  useEffect(() => {
    void loadBilling();
  }, [loadBilling]);

  const handlePlanCheckout = async (plan: PlanView) => {
    if (!accessToken || !orgId) return;
    setSubmitting(true);
    setError(null);
    setFeedback(null);
    try {
      const parsedSeats = Math.max(1, Number.parseInt(seatInput, 10) || 1);
      const session = await createBillingCheckout(
        apiBaseUrl,
        accessToken,
        orgId,
        {
          checkoutType: "PLAN_CHANGE",
          planCode: plan.code,
          billingCycle,
          seatCount: parsedSeats,
        },
      );
      setPendingCheckout(session);
      setFeedback(
        `Checkout session ${session.providerOrderId} initialized. Complete gateway payment; entitlements unlock only after server-verified webhook confirmation.`,
      );
    } catch (err) {
      setError(toErrorAlert(err, "Unable to initiate plan checkout"));
    } finally {
      setSubmitting(false);
    }
  };

  const handleSeatAddonCheckout = async () => {
    if (!accessToken || !orgId) return;
    setSubmitting(true);
    setError(null);
    setFeedback(null);
    try {
      const seatCount = Math.max(
        1,
        Math.min(500, Number.parseInt(extraSeatsInput, 10) || 1),
      );
      const session = await createBillingCheckout(
        apiBaseUrl,
        accessToken,
        orgId,
        {
          checkoutType: "SEAT_ADDON",
          seatCount,
        },
      );
      setPendingCheckout(session);
      setFeedback(
        `Seat add-on checkout ${session.providerOrderId} created for ${seatCount} extra seat(s). Complete payment to apply extra seats.`,
      );
    } catch (err) {
      setError(toErrorAlert(err, "Unable to create extra seats checkout"));
    } finally {
      setSubmitting(false);
    }
  };

  const handleAddonCheckout = async (addon: AddonView) => {
    if (!accessToken || !orgId) return;
    setSubmitting(true);
    setError(null);
    setFeedback(null);
    try {
      const session = await createBillingCheckout(
        apiBaseUrl,
        accessToken,
        orgId,
        {
          checkoutType: "ADDON_PURCHASE",
          addonCode: addon.code,
          quantity: 1,
        },
      );
      setPendingCheckout(session);
      setFeedback(
        `Add-on checkout ${session.providerOrderId} ready for payment.`,
      );
    } catch (err) {
      setError(toErrorAlert(err, "Unable to create add-on checkout"));
    } finally {
      setSubmitting(false);
    }
  };

  const handleConfirmCancelSubscription = async (reason: string) => {
    if (!accessToken || !orgId) return;
    setSubmitting(true);
    setError(null);
    try {
      await cancelBillingSubscription(
        apiBaseUrl,
        accessToken,
        orgId,
        reason || "Cancelled via billing console",
      );
      setShowCancelModal(false);
      setFeedback("Subscription set to cancel cleanly at period end.");
      await loadBilling();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to cancel subscription"));
    } finally {
      setSubmitting(false);
    }
  };

  const handleDownloadPdf = async (inv: InvoiceView) => {
    if (!accessToken || !orgId) return;
    setDownloadingId(inv.id);
    setError(null);
    try {
      const { blob, filename } = await downloadInvoicePdfBlob(
        apiBaseUrl,
        accessToken,
        orgId,
        inv.id,
      );
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = filename;
      document.body.appendChild(link);
      link.click();
      link.remove();
      URL.revokeObjectURL(url);
    } catch (err) {
      setError(toErrorAlert(err, "Unable to download GST invoice PDF"));
    } finally {
      setDownloadingId(null);
    }
  };

  if (!canManageBilling) {
    return (
      <AppShell>
        <div
          role="alert"
          className="rounded-xl border border-red-200 bg-red-50 p-6 text-sm text-red-800"
        >
          Permission Denied: Only Organization Owners and Billing Users can
          manage subscriptions, payments, and GST invoices.
        </div>
      </AppShell>
    );
  }

  const sub = overview?.subscription ?? null;
  const activePlan =
    overview?.availablePlans.find((p) => p.code === sub?.planCode) ?? null;

  return (
    <AppShell>
      <div className="space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-slate-900">
              Billing, Subscriptions &amp; GST Invoices
            </h1>
            <p className="mt-1 text-sm text-slate-600">
              Gateway:{" "}
              <strong className="uppercase">
                {overview?.activeProvider ?? "—"}
              </strong>{" "}
              • Supplier GSTIN:{" "}
              <code>{overview?.sellerGstin ?? "—"}</code> (18% GST: CGST/SGST
              or IGST)
            </p>
          </div>
          <button
            type="button"
            disabled={refreshing}
            onClick={() => void loadBilling()}
            className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-semibold text-slate-800 hover:bg-slate-50 disabled:opacity-60"
          >
            {refreshing ? "Refreshing..." : "Refresh Status"}
          </button>
        </div>

        {/* Route Navigation Tabs */}
        <div
          role="tablist"
          aria-label="Billing sections"
          className="flex flex-wrap gap-2 border-b border-slate-200"
        >
          <Link
            href="/billing/subscription"
            role="tab"
            aria-selected={tab === "subscription"}
            onClick={() => setTab("subscription")}
            className={`border-b-2 px-4 py-2 text-sm font-semibold ${
              tab === "subscription"
                ? "border-slate-900 text-slate-900"
                : "border-transparent text-slate-500 hover:text-slate-800"
            }`}
          >
            Subscription &amp; Plans
          </Link>
          <Link
            href="/billing/invoices"
            role="tab"
            aria-selected={tab === "invoices"}
            onClick={() => setTab("invoices")}
            className={`border-b-2 px-4 py-2 text-sm font-semibold ${
              tab === "invoices"
                ? "border-slate-900 text-slate-900"
                : "border-transparent text-slate-500 hover:text-slate-800"
            }`}
          >
            GST Invoices ({invoices.length})
          </Link>
          <Link
            href="/billing/payments"
            role="tab"
            aria-selected={tab === "payments"}
            onClick={() => setTab("payments")}
            className={`border-b-2 px-4 py-2 text-sm font-semibold ${
              tab === "payments"
                ? "border-slate-900 text-slate-900"
                : "border-transparent text-slate-500 hover:text-slate-800"
            }`}
          >
            Payment History ({payments.length})
          </Link>
        </div>

        <ErrorAlert error={error} onDismiss={() => setError(null)} />

        {feedback && (
          <div className="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800">
            {feedback}
          </div>
        )}

        {pendingCheckout && (
          <section
            aria-label="Pending gateway checkout order"
            className="rounded-xl border border-indigo-200 bg-indigo-50 p-5 text-sm text-indigo-950"
          >
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="font-bold">
                Checkout Order Created ({pendingCheckout.providerOrderId})
              </h2>
              <span className="rounded bg-white px-2 py-0.5 text-xs font-semibold">
                {pendingCheckout.checkoutType} • {pendingCheckout.checkoutMode} • {pendingCheckout.status}
              </span>
            </div>
            <p className="mt-2 text-xs">
              Subtotal:{" "}
              <strong>
                {formatPaise(
                  pendingCheckout.currency,
                  pendingCheckout.subtotalPaise,
                )}
              </strong>{" "}
              • Tax (GST):{" "}
              <strong>
                {formatPaise(
                  pendingCheckout.currency,
                  pendingCheckout.taxTotalPaise,
                )}
              </strong>{" "}
              (
              {pendingCheckout.igstPaise > 0
                ? `IGST ${formatPaise(pendingCheckout.currency, pendingCheckout.igstPaise)}`
                : `CGST ${formatPaise(pendingCheckout.currency, pendingCheckout.cgstPaise)} + SGST ${formatPaise(pendingCheckout.currency, pendingCheckout.sgstPaise)}`}
              ) • Total Payable:{" "}
              <strong>
                {formatPaise(
                  pendingCheckout.currency,
                  pendingCheckout.totalPaise,
                )}
              </strong>
            </p>
            <p className="mt-1 text-[11px] text-indigo-800">
              Paid entitlements and GST invoice generation occur automatically
              only after server-verified payment gateway webhook delivery.
            </p>
          </section>
        )}

        {loading && !sub ? (
          <div className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-500">
            Loading subscription and billing records...
          </div>
        ) : null}

        {tab === "subscription" && sub && (
          <div className="space-y-6">
            {/* Current Subscription & Independent Quotas (BILL-002, BILL-003) */}
            <div className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
              <div className="flex flex-wrap items-start justify-between gap-4">
                <div>
                  <div className="flex items-center gap-2">
                    <h2 className="text-lg font-bold text-slate-900">
                      Current Plan: {sub.planCode}
                    </h2>
                    <span className="rounded bg-slate-100 px-2.5 py-0.5 text-xs font-semibold text-slate-800">
                      {sub.status} ({sub.billingCycle})
                    </span>
                    {sub.cancelAtPeriodEnd && (
                      <span className="rounded bg-amber-100 px-2 py-0.5 text-xs font-semibold text-amber-900">
                        Cancels at period end
                      </span>
                    )}
                  </div>
                  <p className="mt-1 text-xs text-slate-500">
                    Current Period:{" "}
                    {formatInOrgTimezone(sub.currentPeriodStart, orgTimezone)} –{" "}
                    {formatInOrgTimezone(sub.currentPeriodEnd, orgTimezone)}
                  </p>
                  {sub.status === "PAST_DUE" && sub.graceUntil && (
                    <p className="mt-1 text-xs font-semibold text-red-700">
                      Payment past due — 7-day grace period active until{" "}
                      {formatInOrgTimezone(sub.graceUntil, orgTimezone)}
                    </p>
                  )}
                </div>
                {sub.planCode !== "TRIAL" && !sub.cancelAtPeriodEnd && (
                  <button
                    type="button"
                    disabled={submitting}
                    onClick={() => setShowCancelModal(true)}
                    className="rounded-lg border border-red-300 px-3 py-1.5 text-xs font-semibold text-red-700 hover:bg-red-50"
                  >
                    Cancel at Period End
                  </button>
                )}
              </div>

              <div className="mt-5 grid gap-4 md:grid-cols-3">
                <div className="rounded-lg border border-slate-100 bg-slate-50 p-4">
                  <div className="text-xs font-medium text-slate-500">
                    User Seats (Active + Pending)
                  </div>
                  <div className="mt-1 text-xl font-bold text-slate-900">
                    {sub.usedSeats} / {sub.seatLimit}
                  </div>
                </div>
                <div className="rounded-lg border border-slate-100 bg-slate-50 p-4">
                  <div className="text-xs font-medium text-slate-500">
                    Encrypted Audio Storage
                  </div>
                  <div className="mt-1 text-xl font-bold text-slate-900">
                    {formatStorageBytes(sub.usedStorageBytes)} /{" "}
                    {formatStorageBytes(sub.totalStorageBytes)}
                  </div>
                </div>
                <div className="rounded-lg border border-slate-100 bg-slate-50 p-4">
                  <div className="text-xs font-medium text-slate-500">
                    AI Transcription Minutes (Period)
                  </div>
                  <div className="mt-1 text-xl font-bold text-slate-900">
                    {sub.usedTranscriptionMinutes} /{" "}
                    {sub.totalTranscriptionMinutes} mins
                  </div>
                </div>
              </div>
            </div>

            {sub.planCode !== "TRIAL" && (
              <div className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
                <div>
                  <h2 className="text-sm font-bold text-slate-900">
                    Add Extra User Seats ({sub.billingCycle})
                  </h2>
                  <p className="mt-1 text-xs text-slate-600">
                    Expand team seat capacity immediately on your active {sub.planCode} plan
                    {activePlan
                      ? ` (${formatPaise(
                          activePlan.currency,
                          sub.billingCycle === "ANNUAL"
                            ? activePlan.annualPricePerSeatPaise
                            : activePlan.monthlyPricePerSeatPaise,
                        )} / seat + 18% GST)`
                      : ""}.
                  </p>
                </div>
                <div className="flex items-center gap-3 text-xs">
                  <label
                    htmlFor="extra-seats-input"
                    className="font-medium text-slate-700"
                  >
                    Extra Seats:
                  </label>
                  <input
                    id="extra-seats-input"
                    name="extraSeats"
                    type="number"
                    min={1}
                    max={500}
                    value={extraSeatsInput}
                    onChange={(e) => setExtraSeatsInput(e.target.value)}
                    className="w-20 rounded border border-slate-300 bg-white px-2.5 py-1.5"
                  />
                  <button
                    type="button"
                    disabled={submitting}
                    onClick={() => void handleSeatAddonCheckout()}
                    className="rounded-lg bg-slate-900 px-3 py-1.5 font-semibold text-white hover:bg-slate-800 disabled:opacity-50"
                  >
                    Purchase Extra Seats
                  </button>
                </div>
              </div>
            )}

            {/* Available Plans */}
            <div className="space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-4">
                <h2 className="text-base font-bold text-slate-900">
                  Available Plans
                </h2>
                <div className="flex flex-wrap items-center gap-4 text-xs">
                  <label className="flex items-center gap-2 font-medium text-slate-700">
                    <span>Billing Cycle:</span>
                    <select
                      id="billing-cycle-select"
                      name="billingCycle"
                      value={billingCycle}
                      onChange={(e) =>
                        setBillingCycle(e.target.value as BillingCycle)
                      }
                      className="rounded border border-slate-300 bg-white px-2.5 py-1"
                    >
                      <option value="MONTHLY">Monthly</option>
                      <option value="ANNUAL">Annual (2 Months Free)</option>
                    </select>
                  </label>
                  <label className="flex items-center gap-2 font-medium text-slate-700">
                    <span>Seats:</span>
                    <input
                      id="plan-seats-input"
                      name="seatCount"
                      type="number"
                      min={1}
                      max={1000}
                      value={seatInput}
                      onChange={(e) => setSeatInput(e.target.value)}
                      className="w-20 rounded border border-slate-300 bg-white px-2.5 py-1"
                    />
                  </label>
                </div>
              </div>

              <div className="grid gap-4 md:grid-cols-3">
                {(overview?.availablePlans ?? []).map((plan) => (
                  <div
                    key={plan.code}
                    className={`flex flex-col justify-between rounded-xl border bg-white p-5 shadow-sm ${
                      plan.currentPlan
                        ? "border-slate-900 ring-1 ring-slate-900"
                        : "border-slate-200"
                    }`}
                  >
                    <div>
                      <div className="flex items-center justify-between">
                        <h3 className="text-sm font-bold text-slate-900">
                          {plan.displayName}
                        </h3>
                        {plan.currentPlan && (
                          <span className="rounded bg-slate-900 px-2 py-0.5 text-[10px] font-semibold text-white">
                            CURRENT
                          </span>
                        )}
                      </div>
                      <p className="mt-1 text-xs text-slate-600">
                        {plan.description}
                      </p>
                      <div className="mt-3 text-lg font-extrabold text-slate-900">
                        {billingCycle === "ANNUAL"
                          ? `${formatPaise(plan.currency, plan.annualPricePerSeatPaise)} / seat / yr`
                          : `${formatPaise(plan.currency, plan.monthlyPricePerSeatPaise)} / seat / mo`}
                      </div>
                      <ul className="mt-3 space-y-1 text-xs text-slate-600">
                        <li>• Storage: {formatStorageBytes(plan.includedStorageBytes)}</li>
                        <li>
                          • AI Transcription:{" "}
                          {plan.includedTranscriptionMinutes} mins/mo
                        </li>
                      </ul>
                    </div>
                    {plan.selectable && (
                      <button
                        type="button"
                        disabled={submitting}
                        onClick={() => void handlePlanCheckout(plan)}
                        className="mt-4 w-full rounded-lg bg-slate-900 px-3 py-2 text-xs font-semibold text-white hover:bg-slate-800 disabled:opacity-50"
                      >
                        Checkout {plan.displayName}
                      </button>
                    )}
                  </div>
                ))}
              </div>
            </div>

            {/* Paid Add-on Packs (BILL-005) */}
            <div className="space-y-3">
              <h2 className="text-base font-bold text-slate-900">
                Capacity Add-on Packs
              </h2>
              <div className="grid gap-4 md:grid-cols-2">
                {(overview?.availableAddons ?? []).map((addon) => (
                  <div
                    key={addon.code}
                    className="flex items-center justify-between gap-4 rounded-xl border border-slate-200 bg-white p-5 shadow-sm"
                  >
                    <div>
                      <h3 className="text-sm font-bold text-slate-900">
                        {addon.displayName}
                      </h3>
                      <p className="mt-1 text-xs text-slate-600">
                        {addon.description}
                      </p>
                      <p className="mt-1 text-xs font-semibold text-slate-800">
                        {formatPaise(addon.currency, addon.monthlyPricePaise)} /
                        mo (+ 18% GST)
                      </p>
                    </div>
                    <button
                      type="button"
                      disabled={submitting || sub.planCode === "TRIAL"}
                      onClick={() => void handleAddonCheckout(addon)}
                      className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-semibold text-slate-800 hover:bg-slate-50 disabled:opacity-40"
                    >
                      Purchase Add-on
                    </button>
                  </div>
                ))}
              </div>
            </div>
          </div>
        )}

        {tab === "invoices" && (
          <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
            {invoices.length === 0 ? (
              <div className="p-6 text-sm text-slate-500">
                No GST invoices issued yet. Verified subscription and add-on
                payments automatically generate tax invoices.
              </div>
            ) : (
              <table className="min-w-full divide-y divide-slate-200 text-left text-xs">
                <thead className="bg-slate-50 font-semibold text-slate-700">
                  <tr>
                    <th className="px-4 py-3">Invoice # / Date</th>
                    <th className="px-4 py-3">Description &amp; SAC</th>
                    <th className="px-4 py-3">Subtotal</th>
                    <th className="px-4 py-3">GST Tax</th>
                    <th className="px-4 py-3">Total &amp; Method</th>
                    <th className="px-4 py-3">Status</th>
                    <th className="px-4 py-3 text-right">PDF</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 text-slate-700">
                  {invoices.map((inv) => (
                    <tr key={inv.id}>
                      <td className="px-4 py-3">
                        <div className="font-mono font-semibold text-slate-900">
                          {inv.invoiceNumber}
                        </div>
                        <div className="text-[11px] text-slate-500">
                          {formatInOrgTimezone(inv.issuedAt, orgTimezone)}
                        </div>
                      </td>
                      <td className="px-4 py-3">
                        <div className="font-medium text-slate-900">
                          {inv.lineDescription}
                        </div>
                        <div className="text-[11px] text-slate-500">
                          SAC {inv.sacCode} • Buyer GSTIN:{" "}
                          {inv.buyerGstin ?? "—"}
                        </div>
                      </td>
                      <td className="whitespace-nowrap px-4 py-3 font-mono">
                        {formatPaise(inv.currency, inv.subtotalPaise)}
                      </td>
                      <td className="whitespace-nowrap px-4 py-3 font-mono text-[11px]">
                        {inv.igstPaise > 0
                          ? `IGST: ${formatPaise(inv.currency, inv.igstPaise)}`
                          : `CGST ${formatPaise(inv.currency, inv.cgstPaise)} + SGST ${formatPaise(inv.currency, inv.sgstPaise)}`}
                      </td>
                      <td className="whitespace-nowrap px-4 py-3 font-mono font-semibold text-slate-900">
                        <div>{formatPaise(inv.currency, inv.totalPaise)}</div>
                        <div className="text-[11px] font-normal text-slate-500">
                          {inv.paymentMethod ?? "—"}
                        </div>
                      </td>
                      <td className="px-4 py-3">
                        <span className="inline-block rounded bg-slate-100 px-2 py-0.5 font-semibold text-slate-800">
                          {inv.status}
                        </span>
                      </td>
                      <td className="px-4 py-3 text-right">
                        <button
                          type="button"
                          disabled={downloadingId === inv.id}
                          onClick={() => void handleDownloadPdf(inv)}
                          className="rounded bg-slate-900 px-2.5 py-1 font-semibold text-white hover:bg-slate-800 disabled:opacity-50"
                        >
                          {downloadingId === inv.id ? "..." : "Download PDF"}
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </div>
        )}

        {tab === "payments" && (
          <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
            {payments.length === 0 ? (
              <div className="p-6 text-sm text-slate-500">
                No payment transactions recorded yet.
              </div>
            ) : (
              <table className="min-w-full divide-y divide-slate-200 text-left text-xs">
                <thead className="bg-slate-50 font-semibold text-slate-700">
                  <tr>
                    <th className="px-4 py-3">Date</th>
                    <th className="px-4 py-3">Provider Ref</th>
                    <th className="px-4 py-3">Method</th>
                    <th className="px-4 py-3">Amount</th>
                    <th className="px-4 py-3">Status</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 text-slate-700">
                  {payments.map((p) => (
                    <tr key={p.id}>
                      <td className="whitespace-nowrap px-4 py-3">
                        {formatInOrgTimezone(p.createdAt, orgTimezone)}
                      </td>
                      <td className="px-4 py-3 font-mono text-[11px]">
                        <div>{p.providerPaymentId}</div>
                        <div className="text-slate-500">
                          {p.provider} • Order {p.providerOrderId ?? "—"}
                        </div>
                      </td>
                      <td className="px-4 py-3">{p.paymentMethod ?? "—"}</td>
                      <td className="whitespace-nowrap px-4 py-3 font-mono font-semibold text-slate-900">
                        <div>{formatPaise(p.currency, p.amountPaise)}</div>
                        {p.refundedPaise > 0 && (
                          <div className="text-[11px] font-normal text-red-700">
                            Refunded: {formatPaise(p.currency, p.refundedPaise)}
                          </div>
                        )}
                      </td>
                      <td className="px-4 py-3">
                        <span className="inline-block rounded bg-slate-100 px-2 py-0.5 font-semibold text-slate-800">
                          {p.status}
                        </span>
                        {p.failureReason && (
                          <div className="mt-1 text-[11px] text-red-700">
                            {p.failureReason}
                          </div>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </div>
        )}
      </div>
      <ConfirmActionModal
        open={showCancelModal}
        title="Cancel Subscription at Period End"
        description={
          sub
            ? `Your ${sub.planCode} plan will remain active until ${formatInOrgTimezone(sub.currentPeriodEnd, orgTimezone)} and will not auto-renew afterward.`
            : ""
        }
        confirmLabel="Confirm Cancellation"
        busy={submitting}
        reasonLabel="Cancellation reason (optional)"
        reasonPlaceholder="e.g. Consolidating workspace accounts"
        onConfirm={(reason) => void handleConfirmCancelSubscription(reason)}
        onCancel={() => setShowCancelModal(false)}
      />
    </AppShell>
  );
}
