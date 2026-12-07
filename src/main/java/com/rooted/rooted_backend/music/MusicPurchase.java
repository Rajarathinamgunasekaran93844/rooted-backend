package com.rooted.rooted_backend.music;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "music_purchases", indexes = {
        @Index(name = "ix_music_purchase_customer", columnList = "customer_id"),
        @Index(name = "ix_music_purchase_track", columnList = "track_id"),
        @Index(name = "ix_music_purchase_status", columnList = "status")
})
public class MusicPurchase {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private MusicCustomer customer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "track_id", nullable = false)
    private MusicTrack track;

    @Column(name = "client_token_hash", nullable = false, unique = true, length = 64)
    private String clientTokenHash;

    @Column(name = "razorpay_order_id", unique = true, length = 64)
    private String razorpayOrderId;

    @Column(name = "amount_paise", nullable = false)
    private int amountPaise;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MusicPurchaseStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "download_access_expires_at")
    private Instant downloadAccessExpiresAt;

    protected MusicPurchase() {
    }

    public MusicPurchase(UUID id, MusicCustomer customer, MusicTrack track, String clientTokenHash,
            int amountPaise, String currency) {
        this.id = id;
        this.customer = customer;
        this.track = track;
        this.clientTokenHash = clientTokenHash;
        this.amountPaise = amountPaise;
        this.currency = currency;
        this.status = MusicPurchaseStatus.CREATED;
    }

    @PrePersist
    void setCreatedAt() {
        createdAt = Instant.now();
    }

    public void setRazorpayOrderId(String razorpayOrderId) {
        this.razorpayOrderId = razorpayOrderId;
    }

    public void setStatus(MusicPurchaseStatus status) {
        this.status = status;
    }

    public void markPaid(Instant paidAt, Instant accessExpiresAt) {
        boolean firstCapture = this.paidAt == null;
        this.status = MusicPurchaseStatus.PAID;
        if (firstCapture) {
            this.paidAt = paidAt;
            this.downloadAccessExpiresAt = accessExpiresAt;
        }
    }

    public UUID getId() {
        return id;
    }

    public MusicCustomer getCustomer() {
        return customer;
    }

    public MusicTrack getTrack() {
        return track;
    }

    public String getClientTokenHash() {
        return clientTokenHash;
    }

    public String getRazorpayOrderId() {
        return razorpayOrderId;
    }

    public int getAmountPaise() {
        return amountPaise;
    }

    public String getCurrency() {
        return currency;
    }

    public MusicPurchaseStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getPaidAt() {
        return paidAt;
    }

    public Instant getDownloadAccessExpiresAt() {
        return downloadAccessExpiresAt;
    }
}
