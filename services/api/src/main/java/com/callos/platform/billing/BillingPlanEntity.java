package com.callos.platform.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "billing_plans")
public class BillingPlanEntity {

    @Id
    @Column(length = 40)
    private String code;

    @Column(name = "display_name", nullable = false, length = 80)
    private String displayName;

    @Column(nullable = false, length = 255)
    private String description;

    @Column(name = "monthly_price_per_seat_paise", nullable = false)
    private long monthlyPricePerSeatPaise;

    @Column(name = "annual_price_per_seat_paise", nullable = false)
    private long annualPricePerSeatPaise;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "included_seats", nullable = false)
    private int includedSeats;

    @Column(name = "included_storage_bytes", nullable = false)
    private long includedStorageBytes;

    @Column(name = "included_transcription_minutes", nullable = false)
    private int includedTranscriptionMinutes;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected BillingPlanEntity() {}

    public BillingPlanEntity(
            String code,
            String displayName,
            String description,
            long monthlyPricePerSeatPaise,
            long annualPricePerSeatPaise,
            String currency,
            int includedSeats,
            long includedStorageBytes,
            int includedTranscriptionMinutes,
            boolean active,
            int sortOrder) {
        this.code = code;
        this.displayName = displayName;
        this.description = description;
        this.monthlyPricePerSeatPaise = monthlyPricePerSeatPaise;
        this.annualPricePerSeatPaise = annualPricePerSeatPaise;
        this.currency = currency;
        this.includedSeats = includedSeats;
        this.includedStorageBytes = includedStorageBytes;
        this.includedTranscriptionMinutes = includedTranscriptionMinutes;
        this.active = active;
        this.sortOrder = sortOrder;
    }

    public String getCode() {
        return code;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }

    public long getMonthlyPricePerSeatPaise() {
        return monthlyPricePerSeatPaise;
    }

    public long getAnnualPricePerSeatPaise() {
        return annualPricePerSeatPaise;
    }

    public String getCurrency() {
        return currency;
    }

    public int getIncludedSeats() {
        return includedSeats;
    }

    public long getIncludedStorageBytes() {
        return includedStorageBytes;
    }

    public int getIncludedTranscriptionMinutes() {
        return includedTranscriptionMinutes;
    }

    public boolean isActive() {
        return active;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
