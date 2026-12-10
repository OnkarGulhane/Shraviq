import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { BillingWorkspace } from "../BillingWorkspace";
import * as apiClient from "@/lib/api-client";

const replaceMock = vi.fn();
const pushMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: replaceMock, push: pushMock }),
  usePathname: () => "/billing/subscription",
}));

let mockCapabilities = ["billing.manage"];
const hasCapabilityFn = (cap: string) => mockCapabilities.includes(cap);

const stableAuthState = {
  status: "authenticated" as const,
  accessToken: "jwt-1",
  user: {
    userId: "owner-1",
    email: "owner@example.com",
    fullName: "Owner User",
    emailVerified: true,
    activeOrganizationId: "org-1",
    activeRole: "OWNER" as const,
    capabilities: mockCapabilities,
    memberships: [
      {
        membershipId: "m-1",
        organizationId: "org-1",
        organizationName: "Acme Corp",
        organizationCode: "ORG-ABC123",
        timezone: "Asia/Kolkata",
        role: "OWNER" as const,
        capabilities: mockCapabilities,
        teamId: null,
      },
    ],
  },
  apiBaseUrl: "http://localhost:8080",
  applySession: vi.fn(),
  login: vi.fn(),
  register: vi.fn(),
  logout: vi.fn().mockResolvedValue(undefined),
  selectOrganization: vi.fn(),
  reloadSession: vi.fn(),
  hasCapability: hasCapabilityFn,
};

vi.mock("@/lib/auth-context", () => ({
  useAuth: () => stableAuthState,
}));

describe("BillingWorkspace", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    mockCapabilities = ["billing.manage"];
    URL.createObjectURL = vi.fn(() => "blob:mock-invoice-pdf");
    URL.revokeObjectURL = vi.fn();

    vi.spyOn(apiClient, "fetchBillingOverview").mockResolvedValue({
      subscription: {
        id: "sub-1",
        planCode: "STARTER",
        billingCycle: "MONTHLY",
        status: "ACTIVE",
        seatLimit: 4,
        usedSeats: 2,
        baseStorageBytes: 5368709120,
        addonStorageBytes: 0,
        totalStorageBytes: 5368709120,
        usedStorageBytes: 1024,
        baseTranscriptionMinutes: 300,
        addonTranscriptionMinutes: 0,
        totalTranscriptionMinutes: 300,
        usedTranscriptionMinutes: 12,
        currentPeriodStart: "2026-12-01T00:00:00Z",
        currentPeriodEnd: "2026-12-31T00:00:00Z",
        graceUntil: null,
        cancelAtPeriodEnd: false,
        cancelledAt: null,
      },
      availablePlans: [
        {
          code: "STARTER",
          displayName: "Starter Plan",
          description: "Per-seat starter plan",
          monthlyPricePerSeatPaise: 49900,
          annualPricePerSeatPaise: 499000,
          currency: "INR",
          includedSeats: 1,
          includedStorageBytes: 5368709120,
          includedTranscriptionMinutes: 300,
          currentPlan: true,
          selectable: true,
        },
        {
          code: "GROWTH",
          displayName: "Growth Plan",
          description: "Scale plan with webhooks",
          monthlyPricePerSeatPaise: 99900,
          annualPricePerSeatPaise: 999000,
          currency: "INR",
          includedSeats: 1,
          includedStorageBytes: 26843545600,
          includedTranscriptionMinutes: 1500,
          currentPlan: false,
          selectable: true,
        },
      ],
      availableAddons: [
        {
          code: "ADDON_STORAGE_10GB",
          displayName: "Storage Pack +10 GB",
          description: "Extra encrypted audio storage",
          addonType: "STORAGE",
          monthlyPricePaise: 29900,
          currency: "INR",
          storageDeltaBytes: 10737418240,
          transcriptionMinutesDelta: 0,
        },
      ],
      activeProvider: "razorpay",
      sellerLegalName: "Shraviq CallOS Technologies Pvt. Ltd.",
      sellerGstin: "27AABCS1429B1ZS",
      sellerState: "Maharashtra",
    });

    vi.spyOn(apiClient, "listBillingPayments").mockResolvedValue([
      {
        id: "pay-tx-1",
        checkoutSessionId: "chk-1",
        provider: "razorpay",
        providerPaymentId: "pay_rzp_001",
        providerOrderId: "order_rzp_001",
        amountPaise: 235528,
        refundedPaise: 0,
        currency: "INR",
        paymentMethod: "UPI",
        status: "PAID",
        failureCode: null,
        failureReason: null,
        paidAt: "2026-12-01T10:00:00Z",
        createdAt: "2026-12-01T10:00:00Z",
      },
    ]);

    vi.spyOn(apiClient, "listBillingInvoices").mockResolvedValue([
      {
        id: "inv-1",
        paymentTransactionId: "pay-tx-1",
        invoiceNumber: "INV-202612-000001",
        status: "PAID",
        sellerLegalName: "Shraviq CallOS Technologies Pvt. Ltd.",
        sellerGstin: "27AABCS1429B1ZS",
        sellerState: "Maharashtra",
        buyerName: "Acme Corp",
        buyerGstin: "27AAAPL1234C1ZV",
        buyerState: "Maharashtra",
        lineDescription: "CallOS STARTER Plan (MONTHLY) x 4 seats",
        sacCode: "998314",
        currency: "INR",
        subtotalPaise: 199600,
        cgstRateBps: 900,
        cgstPaise: 17964,
        sgstRateBps: 900,
        sgstPaise: 17964,
        igstRateBps: 0,
        igstPaise: 0,
        taxTotalPaise: 35928,
        totalPaise: 235528,
        paymentMethod: "UPI",
        issuedAt: "2026-12-01T10:00:00Z",
      },
    ]);
  });

  it("displays independent quotas, creates GST-calculated checkout, and downloads invoice PDF", async () => {
    const checkoutSpy = vi
      .spyOn(apiClient, "createBillingCheckout")
      .mockResolvedValue({
        id: "chk-new",
        checkoutType: "PLAN_CHANGE",
        targetPlanCode: "GROWTH",
        targetBillingCycle: "MONTHLY",
        targetSeatCount: 4,
        addonCode: null,
        addonQuantity: 1,
        subtotalPaise: 399600,
        cgstPaise: 35964,
        sgstPaise: 35964,
        igstPaise: 0,
        taxTotalPaise: 71928,
        totalPaise: 471528,
        currency: "INR",
        provider: "razorpay",
        providerOrderId: "order_rzp_999",
        providerKeyId: "rzp_test_1",
        checkoutMode: "RAZORPAY_CHECKOUT",
        status: "CREATED",
        expiresAt: "2026-12-10T19:30:00Z",
      });
    const pdfSpy = vi
      .spyOn(apiClient, "downloadInvoicePdfBlob")
      .mockResolvedValue({
        blob: new Blob(["%PDF-1.4\n"], { type: "application/pdf" }),
        filename: "INV-202612-000001.pdf",
      });

    render(<BillingWorkspace initialTab="subscription" />);

    expect(await screen.findByText(/Current Plan: STARTER/i)).toBeInTheDocument();
    expect(screen.getByText("2 / 4")).toBeInTheDocument();
    expect(screen.getByText("12 / 300 mins")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Checkout Growth Plan/i }));

    await waitFor(() => {
      expect(checkoutSpy).toHaveBeenCalledWith(
        "http://localhost:8080",
        "jwt-1",
        "org-1",
        {
          checkoutType: "PLAN_CHANGE",
          planCode: "GROWTH",
          billingCycle: "MONTHLY",
          seatCount: 4,
        },
      );
    });
    expect(
      await screen.findByText(/Checkout Order Created \(order_rzp_999\)/i),
    ).toBeInTheDocument();

    // Switch to GST Invoices tab and trigger PDF download
    fireEvent.click(screen.getByRole("tab", { name: /GST Invoices/i }));
    expect(await screen.findByText("INV-202612-000001")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Download PDF/i }));
    await waitFor(() => {
      expect(pdfSpy).toHaveBeenCalledWith(
        "http://localhost:8080",
        "jwt-1",
        "org-1",
        "inv-1",
      );
    });

    // Switch to Payment History tab
    fireEvent.click(screen.getByRole("tab", { name: /Payment History/i }));
    expect(await screen.findByText("pay_rzp_001")).toBeInTheDocument();
  });

  it("denies access when caller lacks billing.manage capability", async () => {
    mockCapabilities = [];
    render(<BillingWorkspace initialTab="subscription" />);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent(
      /Permission Denied: Only Organization Owners and Billing Users/,
    );
  });
});
