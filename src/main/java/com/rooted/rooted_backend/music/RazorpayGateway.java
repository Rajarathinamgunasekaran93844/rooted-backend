package com.rooted.rooted_backend.music;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import tools.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Service
public class RazorpayGateway {

    private static final Logger LOGGER = LoggerFactory.getLogger(RazorpayGateway.class);

    private final String keyId;
    private final String keySecret;
    private final String webhookSecret;
    private final RestClient restClient;

    public RazorpayGateway(
            @Value("${rooted.razorpay.key-id:}") String keyId,
            @Value("${rooted.razorpay.key-secret:}") String keySecret,
            @Value("${rooted.razorpay.webhook-secret:}") String webhookSecret) {
        this.keyId = keyId.trim();
        this.keySecret = keySecret.trim();
        this.webhookSecret = webhookSecret.trim();
        this.restClient = RestClient.builder()
                .baseUrl("https://api.razorpay.com/v1")
                .defaultHeaders(headers -> headers.setBasicAuth(this.keyId, this.keySecret))
                .build();
        LOGGER.info("Razorpay credentials loaded: keyIdPresent={}, keySecretPresent={}, webhookSecretPresent={}",
                !this.keyId.isBlank(), !this.keySecret.isBlank(), !this.webhookSecret.isBlank());
    }

    public boolean isConfigured() {
        return !keyId.isBlank() && !keySecret.isBlank();
    }

    public String getKeyId() {
        return keyId;
    }

    public JsonNode createOrder(int amountPaise, String currency, String receipt, String trackTitle,
            String purchaseId) {
        requirePaymentConfiguration();
        try {
            return restClient.post()
                    .uri("/orders")
                    .body(Map.of(
                            "amount", amountPaise,
                            "currency", currency,
                            "receipt", receipt,
                            "notes", Map.of("purchase_id", purchaseId, "music_title", trackTitle)))
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException exception) {
            logProviderFailure("order creation", exception);
            throw MusicPaymentException.unavailable();
        } catch (RestClientException exception) {
            LOGGER.warn("Razorpay order creation failed at the transport layer ({})",
                    exception.getClass().getSimpleName());
            throw MusicPaymentException.unavailable();
        }
    }

    public JsonNode fetchPayment(String paymentId) {
        requirePaymentConfiguration();
        try {
            return restClient.get()
                    .uri("/payments/{paymentId}", paymentId)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException exception) {
            logProviderFailure("payment lookup", exception);
            throw MusicPaymentException.unavailable();
        } catch (RestClientException exception) {
            LOGGER.warn("Razorpay payment lookup failed at the transport layer ({})",
                    exception.getClass().getSimpleName());
            throw MusicPaymentException.unavailable();
        }
    }

    private void logProviderFailure(String operation, RestClientResponseException exception) {
        String body = exception.getResponseBodyAsString().toLowerCase(Locale.ROOT);
        String category = body.contains("authentication failed") ? "authentication_failed"
                : body.contains("duplicate request") ? "duplicate_receipt"
                : body.contains("receipt") ? "receipt_validation"
                : body.contains("amount") ? "amount_validation"
                : body.contains("currency") ? "currency_validation"
                : body.contains("notes") ? "notes_validation"
                : "provider_rejected_request";
        LOGGER.warn("Razorpay {} rejected with HTTP {} ({})", operation, exception.getStatusCode().value(), category);
    }

    public boolean verifyCheckoutSignature(String orderId, String paymentId, String signature) {
        if (keySecret.isBlank() || signature == null || !signature.matches("(?i)[0-9a-f]{64}")) {
            return false;
        }
        return verifyHmac(keySecret, (orderId + "|" + paymentId).getBytes(StandardCharsets.UTF_8), signature);
    }

    public boolean verifyWebhookSignature(byte[] rawBody, String signature) {
        return !webhookSecret.isBlank()
                && verifyHmac(webhookSecret, rawBody, signature);
    }

    private boolean verifyHmac(String secret, byte[] message, String signature) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal(message);
            byte[] supplied = HexFormat.of().parseHex(signature);
            return java.security.MessageDigest.isEqual(expected, supplied);
        } catch (Exception exception) {
            return false;
        }
    }

    private void requirePaymentConfiguration() {
        if (!isConfigured()) throw MusicPaymentException.unavailable();
    }
}
