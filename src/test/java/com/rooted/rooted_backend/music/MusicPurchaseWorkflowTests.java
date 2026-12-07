package com.rooted.rooted_backend.music;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import com.rooted.rooted_backend.NeonDatabaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@AutoConfigureMockMvc
@SpringBootTest
@Import(MusicPurchaseWorkflowTests.GatewayConfiguration.class)
class MusicPurchaseWorkflowTests extends NeonDatabaseIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private RazorpayGateway gateway;
    @Autowired private MusicCustomerRepository customerRepository;
    @Autowired private MusicPurchaseRepository purchaseRepository;
    @Autowired private MusicTrackRepository trackRepository;
    @Autowired private MusicPaymentRepository paymentRepository;
    @Autowired private MusicDownloadRepository downloadRepository;
    @Autowired private RazorpayWebhookEventRepository webhookEventRepository;
    private FakeRazorpayGateway testGateway;

    @BeforeEach
    void configurePaymentProvider() throws Exception {
        testGateway = (FakeRazorpayGateway) gateway;
        testGateway.clearPayments();
    }

    @Test
    void priceAndOrderPersistEmailAndTrackAndAreIdempotent() throws Exception {
        assertEquals(5, trackRepository.count());
        mockMvc.perform(get("/api/music/tracks")
                        .param("instrumentSlug", "yal")
                        .param("soundNumber", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(14900))
                .andExpect(jsonPath("$.currency").value("INR"));

        String token = UUID.randomUUID().toString();
        String email = "music-buyer-" + UUID.randomUUID() + "@example.com";
        String body = orderBody("yal", 1, email);
        int ordersBefore = testGateway.orderCount();
        MvcResult first = mockMvc.perform(post("/api/music/orders")
                        .header("Idempotency-Key", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(9900))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        JsonNode created = objectMapper.readTree(first.getResponse().getContentAsString());

        mockMvc.perform(post("/api/music/orders")
                        .header("Idempotency-Key", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.purchaseId").value(created.path("purchaseId").asText()));
        assertEquals(ordersBefore + 1, testGateway.orderCount());

        MusicPurchase purchase = purchaseRepository.findById(UUID.fromString(created.path("purchaseId").asText()))
                .orElseThrow();
        assertEquals(9900, purchase.getAmountPaise());
        assertTrue(customerRepository.findByEmail(email).isPresent());
        MusicTrack savedTrack = trackRepository.findByInstrumentSlugAndSoundNumber("yal", 1).orElseThrow();
        assertEquals("yal", savedTrack.getInstrumentSlug());
        assertEquals(1, savedTrack.getSoundNumber());
        assertTrue(purchase.getCreatedAt() != null);
    }

    @Test
    void capturedPaymentUnlocksOnlyItsPrivateTrackAndLogsTheDownload() throws Exception {
        String token = UUID.randomUUID().toString();
        String email = "paid-buyer-" + UUID.randomUUID() + "@example.com";
        JsonNode order = createOrder("yal", 1, email, token);
        String paymentId = "pay_RootedTest" + UUID.randomUUID().toString().replace("-", "");
        testGateway.putPayment(paymentId, providerPayment(paymentId,
                order.path("razorpayOrderId").asText(), 9900, "INR", "captured"));

        mockMvc.perform(post("/api/music/verify")
                        .header("X-Music-Order-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(verifyBody(order, paymentId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.downloadable").value(true));

        UUID purchaseId = UUID.fromString(order.path("purchaseId").asText());
        MusicPurchase purchase = purchaseRepository.findById(purchaseId).orElseThrow();
        assertEquals(MusicPurchaseStatus.PAID, purchase.getStatus());
        assertNotNull(purchase.getPaidAt());
        assertEquals(MusicPaymentStatus.CAPTURED,
                paymentRepository.findByRazorpayPaymentId(paymentId).orElseThrow().getStatus());

        MvcResult download = mockMvc.perform(post("/api/music/downloads")
                        .header("X-Music-Order-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"purchaseId\":\"" + purchaseId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("audio/mpeg"))
                .andReturn();
        byte[] fullTrack = download.getResponse().getContentAsByteArray();
        assertTrue(fullTrack.length > 1_000_000, "Download should stream the full private recording.");
        assertEquals(1, downloadRepository.count());

        mockMvc.perform(post("/api/music/downloads")
                        .header("X-Music-Order-Token", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"purchaseId\":\"" + purchaseId + "\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void signedWebhookIsIdempotentAndConfirmsPayment() throws Exception {
        String token = UUID.randomUUID().toString();
        String email = "webhook-buyer-" + UUID.randomUUID() + "@example.com";
        JsonNode order = createOrder("panchamuga_vaathiyam", 1, email, token);
        String purchaseId = order.path("purchaseId").asText();
        String orderId = order.path("razorpayOrderId").asText();
        String paymentId = "pay_WebhookTest" + UUID.randomUUID().toString().replace("-", "");
        String eventId = "evt_" + UUID.randomUUID().toString().replace("-", "");
        String webhook = "{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{"
                + "\"id\":\"" + paymentId + "\",\"order_id\":\"" + orderId + "\","
                + "\"amount\":9900,\"currency\":\"INR\",\"status\":\"captured\"}}}}";

        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(post("/api/music/webhook")
                            .header("X-Razorpay-Event-Id", eventId)
                            .header("X-Razorpay-Signature", "a".repeat(64))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(webhook))
                    .andExpect(status().isOk());
        }

        assertEquals(MusicPurchaseStatus.PAID,
                purchaseRepository.findById(UUID.fromString(purchaseId)).orElseThrow().getStatus());
        assertEquals(MusicPaymentStatus.CAPTURED,
                paymentRepository.findByRazorpayPaymentId(paymentId).orElseThrow().getStatus());
        assertTrue(webhookEventRepository.existsById(eventId));
    }

    @Test
    void failedAndCancelledAttemptsStayLocked() throws Exception {
        String token = UUID.randomUUID().toString();
        JsonNode order = createOrder("kinnaram", 1,
                "failed-buyer-" + UUID.randomUUID() + "@example.com", token);
        String paymentId = "pay_FailedTest" + UUID.randomUUID().toString().replace("-", "");
        testGateway.putPayment(paymentId, providerPayment(paymentId,
                order.path("razorpayOrderId").asText(), 9900, "INR", "failed"));
        String purchaseId = order.path("purchaseId").asText();

        mockMvc.perform(post("/api/music/failure")
                        .header("X-Music-Order-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"purchaseId\":\"" + purchaseId + "\",\"razorpayPaymentId\":\""
                                + paymentId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.downloadable").value(false));

        JsonNode cancelled = createOrder("yal", 2,
                "cancelled-buyer-" + UUID.randomUUID() + "@example.com", UUID.randomUUID().toString());
        mockMvc.perform(post("/api/music/cancel")
                        .header("X-Music-Order-Token", cancelled.path("clientToken").asText())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"purchaseId\":\"" + cancelled.path("purchaseId").asText() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    private JsonNode createOrder(String slug, int sound, String email, String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/music/orders")
                        .header("Idempotency-Key", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(slug, sound, email)))
                .andExpect(status().isCreated())
                .andReturn();
        ObjectNode order = ((ObjectNode) objectMapper.readTree(result.getResponse().getContentAsString())).deepCopy();
        order.put("clientToken", token);
        return order;
    }

    private String orderBody(String slug, int sound, String email) {
        return "{\"instrumentSlug\":\"" + slug + "\",\"soundNumber\":" + sound
                + ",\"email\":\"" + email + "\"}";
    }

    private String verifyBody(JsonNode order, String paymentId) {
        return "{\"purchaseId\":\"" + order.path("purchaseId").asText()
                + "\",\"razorpayOrderId\":\"" + order.path("razorpayOrderId").asText()
                + "\",\"razorpayPaymentId\":\"" + paymentId
                + "\",\"razorpaySignature\":\"" + "a".repeat(64) + "\"}";
    }

    private ObjectNode providerPayment(String paymentId, String orderId, int amount,
            String currency, String status) {
        return objectMapper.createObjectNode()
                .put("id", paymentId)
                .put("order_id", orderId)
                .put("amount", amount)
                .put("currency", currency)
                .put("status", status);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class GatewayConfiguration {
        @Bean
        @Primary
        RazorpayGateway testRazorpayGateway() {
            return new FakeRazorpayGateway();
        }
    }

    static class FakeRazorpayGateway extends RazorpayGateway {
        private final AtomicInteger orderSequence = new AtomicInteger();
        private final AtomicInteger createdOrders = new AtomicInteger();
        private final Map<String, JsonNode> payments = new ConcurrentHashMap<>();
        private final ObjectMapper mapper = new ObjectMapper();

        FakeRazorpayGateway() {
            super("rzp_test_rooted", "test-only-key", "test-only-webhook");
        }

        @Override
        public JsonNode createOrder(int amountPaise, String currency, String receipt,
                String trackTitle, String purchaseId) {
            createdOrders.incrementAndGet();
            return mapper.createObjectNode()
                    .put("id", "order_RootedTest" + orderSequence.incrementAndGet())
                    .put("amount", amountPaise)
                    .put("currency", currency);
        }

        @Override
        public JsonNode fetchPayment(String paymentId) {
            return payments.get(paymentId);
        }

        @Override
        public boolean verifyCheckoutSignature(String orderId, String paymentId, String signature) {
            return true;
        }

        @Override
        public boolean verifyWebhookSignature(byte[] rawBody, String signature) {
            return true;
        }

        void putPayment(String paymentId, JsonNode payment) {
            payments.put(paymentId, payment);
        }

        void clearPayments() {
            payments.clear();
        }

        int orderCount() {
            return createdOrders.get();
        }
    }
}
