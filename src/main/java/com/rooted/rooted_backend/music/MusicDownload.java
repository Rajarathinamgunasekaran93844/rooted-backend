package com.rooted.rooted_backend.music;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "music_downloads")
public class MusicDownload {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_id", nullable = false)
    private MusicPurchase purchase;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "track_id", nullable = false)
    private MusicTrack track;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false)
    private MusicPayment payment;

    @Column(name = "downloaded_at", nullable = false, updatable = false)
    private Instant downloadedAt;

    protected MusicDownload() {
    }

    public MusicDownload(MusicPurchase purchase, MusicTrack track, MusicPayment payment) {
        this.purchase = purchase;
        this.track = track;
        this.payment = payment;
    }

    @PrePersist
    void setDownloadedAt() {
        downloadedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public MusicPurchase getPurchase() {
        return purchase;
    }

    public MusicTrack getTrack() {
        return track;
    }

    public MusicPayment getPayment() {
        return payment;
    }

    public Instant getDownloadedAt() {
        return downloadedAt;
    }
}
