package com.rooted.rooted_backend.music;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class MusicApiModels {

    private MusicApiModels() {
    }

    public record CreateOrderRequest(
            @NotBlank @Pattern(regexp = "[a-z0-9_]{1,80}") String instrumentSlug,
            @Min(1) @Max(20) int soundNumber,
            @NotBlank @Email @Size(max = 254) String email) {
    }

    public record VerifyPaymentRequest(
            @NotNull UUID purchaseId,
            @NotBlank @Pattern(regexp = "order_[A-Za-z0-9]{6,60}") String razorpayOrderId,
            @NotBlank @Pattern(regexp = "pay_[A-Za-z0-9]{6,60}") String razorpayPaymentId,
            @NotBlank @Pattern(regexp = "[A-Fa-f0-9]{64}") String razorpaySignature) {
    }

    public record PurchaseRequest(@NotNull UUID purchaseId) {
    }

    public record FailedPaymentRequest(
            @NotNull UUID purchaseId,
            @NotBlank @Pattern(regexp = "pay_[A-Za-z0-9]{6,60}") String razorpayPaymentId) {
    }

    public record MusicOrderResponse(UUID purchaseId, String razorpayOrderId, int amount,
            String currency, String keyId, String email, String title, String filename,
            String status) {
    }

    public record PurchaseStatusResponse(UUID purchaseId, String status, String title,
            String filename, int amount, String currency, boolean downloadable,
            Instant createdAt, Instant paidAt) {
    }

    public record TrackPriceResponse(String instrumentSlug, int soundNumber, String title,
            int amount, String currency) {
    }

    public record DownloadedFile(org.springframework.core.io.Resource resource,
            String filename, long contentLength) {
    }
}
