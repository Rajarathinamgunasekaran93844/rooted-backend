package com.rooted.rooted_backend.music;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MusicDownloadRepository extends JpaRepository<MusicDownload, Long> {
}
