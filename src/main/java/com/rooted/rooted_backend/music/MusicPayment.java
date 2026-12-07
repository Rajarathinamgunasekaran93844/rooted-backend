package com.rooted.rooted_backend.music;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "music_payments", uniqueConstraints = {
        @UniqueConstraint(name = "uk_music_payment_id", columnNames = "razorpay_payment_id")
})
public class MusicPayment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_id", nullable = false)
    private MusicPurchase purchase;

    @Column(name = "razorpay_payment_id", nullable = false, unique = true, length = 64)
    private String razorpayPaymentId;

    @Column(name = "amount_paise", nullable = false)
    private int amountPaise;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MusicPaymentStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected MusicPayment() {
    }

    public MusicPayment(MusicPurchase purchase, String razorpayPaymentId, int amountPaise,
            String currency, MusicPaymentStatus status) {
        this.purchase = purchase;
        this.razorpayPaymentId = razorpayPaymentId;
        this.amountPaise = amountPaise;
        this.currency = currency;
        this.status = status;
    }

    @PrePersist
    void setCreatedAt() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    public void updateStatus(MusicPaymentStatus status) {
        if (this.status != MusicPaymentStatus.CAPTURED || status == MusicPaymentStatus.CAPTURED) {
            this.status = status;
        }
        updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public MusicPurchase getPurchase() {
        return purchase;
    }

    public String getRazorpayPaymentId() {
        return razorpayPaymentId;
    }

    public int getAmountPaise() {
        return amountPaise;
    }

    public String getCurrency() {
        return currency;
    }

    public MusicPaymentStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
