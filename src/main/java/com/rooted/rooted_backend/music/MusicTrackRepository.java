package com.rooted.rooted_backend.music;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MusicTrackRepository extends JpaRepository<MusicTrack, Long> {
    Optional<MusicTrack> findByInstrumentSlugAndSoundNumber(String instrumentSlug, int soundNumber);
}
