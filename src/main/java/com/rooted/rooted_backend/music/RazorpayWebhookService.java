package com.rooted.rooted_backend.music;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RazorpayWebhookService {

    private final RazorpayGateway gateway;
    private final RazorpayWebhookEventRepository eventRepository;
    private final MusicPurchaseService purchaseService;
    private final ObjectMapper objectMapper;

    public RazorpayWebhookService(RazorpayGateway gateway, RazorpayWebhookEventRepository eventRepository,
            MusicPurchaseService purchaseService, ObjectMapper objectMapper) {
        this.gateway = gateway;
        this.eventRepository = eventRepository;
        this.purchaseService = purchaseService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void accept(String eventId, String signature, byte[] rawBody) {
        if (eventId == null || eventId.isBlank() || eventId.length() > 100
                || !gateway.verifyWebhookSignature(rawBody, signature)) {
            throw MusicPaymentException.badRequest("Webhook signature is invalid.");
        }

        if (eventRepository.existsById(eventId)) return;
        try {
            JsonNode payload = objectMapper.readTree(rawBody);
            String eventType = payload.path("event").asText("");
            if (eventType.isBlank()) throw MusicPaymentException.badRequest("Webhook event is invalid.");
            eventRepository.saveAndFlush(new RazorpayWebhookEvent(eventId, eventType));
            JsonNode payment = payload.path("payload").path("payment").path("entity");
            if (!payment.isMissingNode()) purchaseService.processWebhookPayment(eventType, payment);
        } catch (MusicPaymentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw MusicPaymentException.badRequest("Webhook payload is invalid.");
        }
    }
}
