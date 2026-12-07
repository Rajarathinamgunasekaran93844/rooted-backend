package com.rooted.rooted_backend.music;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "music_tracks", uniqueConstraints = {
        @UniqueConstraint(name = "uk_music_track_slug_sound", columnNames = {"instrument_slug", "sound_number"})
})
public class MusicTrack {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "instrument_slug", nullable = false, length = 80)
    private String instrumentSlug;

    @Column(name = "sound_number", nullable = false)
    private int soundNumber;

    @Column(nullable = false, length = 140)
    private String title;

    @Column(name = "file_reference", nullable = false, length = 120)
    private String fileReference;

    @Column(name = "price_paise")
    private Integer pricePaise;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Column(nullable = false)
    private boolean active;

    protected MusicTrack() {
    }

    public MusicTrack(String instrumentSlug, int soundNumber, String title, String fileReference,
            Integer pricePaise, boolean active) {
        this.instrumentSlug = instrumentSlug;
        this.soundNumber = soundNumber;
        this.title = title;
        this.fileReference = fileReference;
        this.pricePaise = pricePaise;
        this.active = active;
    }

    public void update(String title, Integer pricePaise, boolean active) {
        this.title = title;
        this.pricePaise = pricePaise;
        this.active = active;
    }

    public void deactivate() {
        this.active = false;
    }

    public Long getId() {
        return id;
    }

    public String getInstrumentSlug() {
        return instrumentSlug;
    }

    public int getSoundNumber() {
        return soundNumber;
    }

    public String getTitle() {
        return title;
    }

    public String getFileReference() {
        return fileReference;
    }

    public Integer getPricePaise() {
        return pricePaise;
    }

    public String getCurrency() {
        return currency;
    }

    public boolean isActive() {
        return active;
    }
}
