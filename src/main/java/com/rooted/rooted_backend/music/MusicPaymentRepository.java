package com.rooted.rooted_backend.music;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MusicPaymentRepository extends JpaRepository<MusicPayment, Long> {
    Optional<MusicPayment> findByRazorpayPaymentId(String razorpayPaymentId);
    Optional<MusicPayment> findFirstByPurchase_IdAndStatusOrderByCreatedAtDesc(
            java.util.UUID purchaseId, MusicPaymentStatus status);
}
