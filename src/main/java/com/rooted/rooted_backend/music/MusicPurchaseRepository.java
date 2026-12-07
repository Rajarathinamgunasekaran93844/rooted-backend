package com.rooted.rooted_backend.music;

import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MusicPurchaseRepository extends JpaRepository<MusicPurchase, UUID> {
    Optional<MusicPurchase> findByClientTokenHash(String clientTokenHash);
    Optional<MusicPurchase> findByRazorpayOrderId(String razorpayOrderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select purchase from MusicPurchase purchase where purchase.id = :id")
    Optional<MusicPurchase> findByIdForUpdate(@Param("id") UUID id);
}
