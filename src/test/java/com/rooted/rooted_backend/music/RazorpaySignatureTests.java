package com.rooted.rooted_backend.music;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;

class RazorpaySignatureTests {

    @Test
    void checksCheckoutAndRawWebhookHmacSignatures() throws Exception {
        String secret = "test-only-secret";
        RazorpayGateway gateway = new RazorpayGateway("rzp_test_key", secret, secret);
        String orderId = "order_TestOrder123456";
        String paymentId = "pay_TestPayment123456";
        String checkoutSignature = hmac(secret, (orderId + "|" + paymentId).getBytes(StandardCharsets.UTF_8));
        byte[] rawWebhook = "{\"event\":\"payment.captured\"}".getBytes(StandardCharsets.UTF_8);
        String webhookSignature = hmac(secret, rawWebhook);

        assertTrue(gateway.verifyCheckoutSignature(orderId, paymentId, checkoutSignature));
        assertFalse(gateway.verifyCheckoutSignature(orderId, paymentId, "0".repeat(64)));
        assertTrue(gateway.verifyWebhookSignature(rawWebhook, webhookSignature));
        assertFalse(gateway.verifyWebhookSignature((" " + new String(rawWebhook, StandardCharsets.UTF_8))
                .getBytes(StandardCharsets.UTF_8), webhookSignature));
    }

    private String hmac(String secret, byte[] message) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(message));
    }
}
