package com.callos.platform.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "billing_addons")
public class BillingAddonEntity {

    @Id
    @Column(length = 48)
    private String code;

    @Column(name = "display_name", nullable = false, length = 80)
    private String displayName;

    @Column(nullable = false, length = 255)
    private String description;

    @Column(name = "addon_type", nullable = false, length = 32)
    private String addonType;

    @Column(name = "monthly_price_paise", nullable = false)
    private long monthlyPricePaise;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "storage_delta_bytes", nullable = false)
    private long storageDeltaBytes;

    @Column(name = "transcription_minutes_delta", nullable = false)
    private int transcriptionMinutesDelta;

    @Column(nullable = false)
    private boolean active;

    protected BillingAddonEntity() {}

    public BillingAddonEntity(
            String code,
            String displayName,
            String description,
            String addonType,
            long monthlyPricePaise,
            String currency,
            long storageDeltaBytes,
            int transcriptionMinutesDelta,
            boolean active) {
        this.code = code;
        this.displayName = displayName;
        this.description = description;
        this.addonType = addonType;
        this.monthlyPricePaise = monthlyPricePaise;
        this.currency = currency;
        this.storageDeltaBytes = storageDeltaBytes;
        this.transcriptionMinutesDelta = transcriptionMinutesDelta;
        this.active = active;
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

    public String getAddonType() {
        return addonType;
    }

    public long getMonthlyPricePaise() {
        return monthlyPricePaise;
    }

    public String getCurrency() {
        return currency;
    }

    public long getStorageDeltaBytes() {
        return storageDeltaBytes;
    }

    public int getTranscriptionMinutesDelta() {
        return transcriptionMinutesDelta;
    }

    public boolean isActive() {
        return active;
    }
}
