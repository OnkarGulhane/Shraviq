package com.callos.platform.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "billing_invoices")
public class BillingInvoiceEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "payment_transaction_id")
    private UUID paymentTransactionId;

    @Column(name = "invoice_number", nullable = false, unique = true, length = 32)
    private String invoiceNumber;

    @Column(name = "invoice_month_key", nullable = false, length = 6)
    private String invoiceMonthKey;

    @Column(name = "sequence_num", nullable = false)
    private int sequenceNum;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private InvoiceStatus status;

    @Column(name = "seller_legal_name", nullable = false, length = 160)
    private String sellerLegalName;

    @Column(name = "seller_gstin", nullable = false, length = 32)
    private String sellerGstin;

    @Column(name = "seller_state", nullable = false, length = 100)
    private String sellerState;

    @Column(name = "buyer_name", nullable = false, length = 160)
    private String buyerName;

    @Column(name = "buyer_gstin", length = 32)
    private String buyerGstin;

    @Column(name = "buyer_state", length = 100)
    private String buyerState;

    @Column(name = "buyer_address", length = 320)
    private String buyerAddress;

    @Column(name = "line_description", nullable = false, length = 255)
    private String lineDescription;

    @Column(name = "sac_code", nullable = false, length = 16)
    private String sacCode;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "subtotal_paise", nullable = false)
    private long subtotalPaise;

    @Column(name = "cgst_rate_bps", nullable = false)
    private int cgstRateBps;

    @Column(name = "cgst_paise", nullable = false)
    private long cgstPaise;

    @Column(name = "sgst_rate_bps", nullable = false)
    private int sgstRateBps;

    @Column(name = "sgst_paise", nullable = false)
    private long sgstPaise;

    @Column(name = "igst_rate_bps", nullable = false)
    private int igstRateBps;

    @Column(name = "igst_paise", nullable = false)
    private long igstPaise;

    @Column(name = "tax_total_paise", nullable = false)
    private long taxTotalPaise;

    @Column(name = "total_paise", nullable = false)
    private long totalPaise;

    @Column(name = "payment_method", length = 48)
    private String paymentMethod;

    @Column(name = "pdf_storage_key", length = 512)
    private String pdfStorageKey;

    @Column(name = "download_token_hash", length = 64)
    private String downloadTokenHash;

    @Column(name = "download_token_expires_at")
    private Instant downloadTokenExpiresAt;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected BillingInvoiceEntity() {}

    public BillingInvoiceEntity(
            UUID id,
            UUID organizationId,
            UUID paymentTransactionId,
            String invoiceNumber,
            String invoiceMonthKey,
            int sequenceNum,
            InvoiceStatus status,
            String sellerLegalName,
            String sellerGstin,
            String sellerState,
            String buyerName,
            String buyerGstin,
            String buyerState,
            String buyerAddress,
            String lineDescription,
            String sacCode,
            String currency,
            long subtotalPaise,
            int cgstRateBps,
            long cgstPaise,
            int sgstRateBps,
            long sgstPaise,
            int igstRateBps,
            long igstPaise,
            long taxTotalPaise,
            long totalPaise,
            String paymentMethod,
            String pdfStorageKey,
            Instant issuedAt,
            Instant createdAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.paymentTransactionId = paymentTransactionId;
        this.invoiceNumber = invoiceNumber;
        this.invoiceMonthKey = invoiceMonthKey;
        this.sequenceNum = sequenceNum;
        this.status = status;
        this.sellerLegalName = sellerLegalName;
        this.sellerGstin = sellerGstin;
        this.sellerState = sellerState;
        this.buyerName = buyerName;
        this.buyerGstin = buyerGstin;
        this.buyerState = buyerState;
        this.buyerAddress = buyerAddress;
        this.lineDescription = lineDescription;
        this.sacCode = sacCode;
        this.currency = currency;
        this.subtotalPaise = subtotalPaise;
        this.cgstRateBps = cgstRateBps;
        this.cgstPaise = cgstPaise;
        this.sgstRateBps = sgstRateBps;
        this.sgstPaise = sgstPaise;
        this.igstRateBps = igstRateBps;
        this.igstPaise = igstPaise;
        this.taxTotalPaise = taxTotalPaise;
        this.totalPaise = totalPaise;
        this.paymentMethod = paymentMethod;
        this.pdfStorageKey = pdfStorageKey;
        this.issuedAt = issuedAt;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getPaymentTransactionId() {
        return paymentTransactionId;
    }

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public String getInvoiceMonthKey() {
        return invoiceMonthKey;
    }

    public int getSequenceNum() {
        return sequenceNum;
    }

    public InvoiceStatus getStatus() {
        return status;
    }

    public void setStatus(InvoiceStatus status) {
        this.status = status;
    }

    public String getSellerLegalName() {
        return sellerLegalName;
    }

    public String getSellerGstin() {
        return sellerGstin;
    }

    public String getSellerState() {
        return sellerState;
    }

    public String getBuyerName() {
        return buyerName;
    }

    public String getBuyerGstin() {
        return buyerGstin;
    }

    public String getBuyerState() {
        return buyerState;
    }

    public String getBuyerAddress() {
        return buyerAddress;
    }

    public String getLineDescription() {
        return lineDescription;
    }

    public String getSacCode() {
        return sacCode;
    }

    public String getCurrency() {
        return currency;
    }

    public long getSubtotalPaise() {
        return subtotalPaise;
    }

    public int getCgstRateBps() {
        return cgstRateBps;
    }

    public long getCgstPaise() {
        return cgstPaise;
    }

    public int getSgstRateBps() {
        return sgstRateBps;
    }

    public long getSgstPaise() {
        return sgstPaise;
    }

    public int getIgstRateBps() {
        return igstRateBps;
    }

    public long getIgstPaise() {
        return igstPaise;
    }

    public long getTaxTotalPaise() {
        return taxTotalPaise;
    }

    public long getTotalPaise() {
        return totalPaise;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public String getPdfStorageKey() {
        return pdfStorageKey;
    }

    public void setPdfStorageKey(String pdfStorageKey) {
        this.pdfStorageKey = pdfStorageKey;
    }

    public String getDownloadTokenHash() {
        return downloadTokenHash;
    }

    public void setDownloadTokenHash(String downloadTokenHash) {
        this.downloadTokenHash = downloadTokenHash;
    }

    public Instant getDownloadTokenExpiresAt() {
        return downloadTokenExpiresAt;
    }

    public void setDownloadTokenExpiresAt(Instant downloadTokenExpiresAt) {
        this.downloadTokenExpiresAt = downloadTokenExpiresAt;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
