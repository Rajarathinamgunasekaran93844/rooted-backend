package com.rooted.rooted_backend.music;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import tools.jackson.databind.JsonNode;
import com.rooted.rooted_backend.music.MusicApiModels.CreateOrderRequest;
import com.rooted.rooted_backend.music.MusicApiModels.DownloadedFile;
import com.rooted.rooted_backend.music.MusicApiModels.MusicOrderResponse;
import com.rooted.rooted_backend.music.MusicApiModels.PurchaseStatusResponse;
import com.rooted.rooted_backend.music.MusicApiModels.TrackPriceResponse;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MusicPurchaseService {

    private static final Duration DOWNLOAD_ACCESS_WINDOW = Duration.ofHours(24);

    private final MusicCustomerRepository customerRepository;
    private final MusicTrackRepository trackRepository;
    private final MusicPurchaseRepository purchaseRepository;
    private final MusicPaymentRepository paymentRepository;
    private final MusicDownloadRepository downloadRepository;
    private final RazorpayGateway gateway;
    private final ResourceLoader resourceLoader;
    private final TransactionTemplate transactionTemplate;

    public MusicPurchaseService(MusicCustomerRepository customerRepository,
            MusicTrackRepository trackRepository, MusicPurchaseRepository purchaseRepository,
            MusicPaymentRepository paymentRepository, MusicDownloadRepository downloadRepository,
            RazorpayGateway gateway, ResourceLoader resourceLoader,
            PlatformTransactionManager transactionManager) {
        this.customerRepository = customerRepository;
        this.trackRepository = trackRepository;
        this.purchaseRepository = purchaseRepository;
        this.paymentRepository = paymentRepository;
        this.downloadRepository = downloadRepository;
        this.gateway = gateway;
        this.resourceLoader = resourceLoader;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public MusicOrderResponse createOrder(CreateOrderRequest request, String clientToken) {
        UUID.fromString(clientToken);
        String tokenHash = sha256(clientToken);
        String email = request.email().trim().toLowerCase(Locale.ROOT);

        Optional<MusicOrderResponse> previous = transactionTemplate.execute(status ->
                purchaseRepository.findByClientTokenHash(tokenHash).map(purchase -> {
                    if (!purchase.getCustomer().getEmail().equals(email)
                            || !purchase.getTrack().getInstrumentSlug().equals(request.instrumentSlug())
                            || purchase.getTrack().getSoundNumber() != request.soundNumber()) {
                        throw MusicPaymentException.conflict("This request key is already in use.");
                    }
                    if (purchase.getStatus() == MusicPurchaseStatus.FAILED
                            || purchase.getStatus() == MusicPurchaseStatus.CANCELLED
                            || purchase.getRazorpayOrderId() == null) {
                        throw MusicPaymentException.conflict("Start a new payment attempt for this track.");
                    }
                    return toOrderResponse(purchase);
                }));
        if (previous != null && previous.isPresent()) return previous.get();

        UUID purchaseId = UUID.randomUUID();
        MusicPurchase purchase;
        try {
            purchase = transactionTemplate.execute(status -> {
                MusicTrack track = trackRepository.findByInstrumentSlugAndSoundNumber(
                                request.instrumentSlug(), request.soundNumber())
                        .filter(MusicTrack::isActive)
                        .orElseThrow(MusicPaymentException::notFound);
                MusicCustomer customer = customerRepository.findByEmail(email)
                        .orElseGet(() -> customerRepository.saveAndFlush(new MusicCustomer(email)));
                return purchaseRepository.saveAndFlush(new MusicPurchase(purchaseId, customer, track,
                        tokenHash, track.getPricePaise(), track.getCurrency()));
            });
        } catch (DataIntegrityViolationException exception) {
            Optional<MusicOrderResponse> raced = transactionTemplate.execute(status ->
                    purchaseRepository.findByClientTokenHash(tokenHash).map(this::toOrderResponse));
            if (raced != null && raced.isPresent() && raced.get().razorpayOrderId() != null) {
                return raced.get();
            }
            throw MusicPaymentException.conflict(
                    "This payment request is already being prepared. Please try again shortly.");
        }

        try {
            String receipt = "ROOTED-" + purchaseId.toString().replace("-", "").substring(0, 24);
            JsonNode providerOrder = gateway.createOrder(purchase.getAmountPaise(), purchase.getCurrency(),
                    receipt, purchase.getTrack().getTitle(), purchaseId.toString());
            String orderId = providerOrder == null ? "" : providerOrder.path("id").asText("");
            if (!orderId.matches("order_[A-Za-z0-9]{6,60}")
                    || providerOrder.path("amount").asInt(-1) != purchase.getAmountPaise()
                    || !providerOrder.path("currency").asText("").equals(purchase.getCurrency())) {
                throw MusicPaymentException.unavailable();
            }
            transactionTemplate.executeWithoutResult(status -> {
                MusicPurchase stored = purchaseRepository.findByIdForUpdate(purchaseId)
                        .orElseThrow(MusicPaymentException::notFound);
                stored.setRazorpayOrderId(orderId);
                stored.setStatus(MusicPurchaseStatus.PENDING);
                purchaseRepository.save(stored);
            });
        } catch (RuntimeException exception) {
            transactionTemplate.executeWithoutResult(status -> purchaseRepository.findByIdForUpdate(purchaseId)
                    .ifPresent(stored -> stored.setStatus(MusicPurchaseStatus.FAILED)));
            throw exception;
        }

        return transactionTemplate.execute(status -> purchaseRepository.findById(purchaseId)
                .map(this::toOrderResponse).orElseThrow(MusicPaymentException::notFound));
    }

    public TrackPriceResponse trackPrice(String instrumentSlug, int soundNumber) {
        return trackRepository.findByInstrumentSlugAndSoundNumber(instrumentSlug, soundNumber)
                .filter(MusicTrack::isActive)
                .map(track -> new TrackPriceResponse(track.getInstrumentSlug(), track.getSoundNumber(),
                        track.getTitle(), track.getPricePaise(), track.getCurrency()))
                .orElseThrow(MusicPaymentException::notFound);
    }

    public PurchaseStatusResponse verifyPayment(UUID purchaseId, String clientToken,
            String razorpayOrderId, String razorpayPaymentId, String signature) {
        MusicPurchase snapshot = transactionTemplate.execute(status ->
                purchaseRepository.findById(purchaseId).orElseThrow(MusicPaymentException::notFound));
        authorizeClientToken(snapshot, clientToken, false);

        if (snapshot.getRazorpayOrderId() == null
                || !snapshot.getRazorpayOrderId().equals(razorpayOrderId)) {
            throw MusicPaymentException.badRequest("Payment details do not match this purchase.");
        }
        if (!gateway.verifyCheckoutSignature(snapshot.getRazorpayOrderId(), razorpayPaymentId, signature)) {
            throw MusicPaymentException.badRequest("The payment could not be verified.");
        }

        JsonNode payment = gateway.fetchPayment(razorpayPaymentId);
        PaymentDetails details = parseAndValidatePayment(snapshot, payment, razorpayPaymentId);
        persistPayment(snapshot.getId(), details);
        return status(purchaseId, clientToken);
    }

    public PurchaseStatusResponse confirmFailedPayment(UUID purchaseId, String clientToken,
            String razorpayPaymentId) {
        MusicPurchase snapshot = transactionTemplate.execute(status ->
                purchaseRepository.findById(purchaseId).orElseThrow(MusicPaymentException::notFound));
        authorizeClientToken(snapshot, clientToken, false);
        JsonNode payment = gateway.fetchPayment(razorpayPaymentId);
        PaymentDetails details = parseAndValidatePayment(snapshot, payment, razorpayPaymentId);
        persistPayment(snapshot.getId(), details);
        return status(purchaseId, clientToken);
    }

    public PurchaseStatusResponse status(UUID purchaseId, String clientToken) {
        return transactionTemplate.execute(status -> {
            MusicPurchase purchase = purchaseRepository.findById(purchaseId)
                    .orElseThrow(MusicPaymentException::notFound);
            authorizeClientToken(purchase, clientToken, true);
            boolean downloadable = purchase.getStatus() == MusicPurchaseStatus.PAID
                    && purchase.getDownloadAccessExpiresAt() != null
                    && purchase.getDownloadAccessExpiresAt().isAfter(Instant.now())
                    && paymentRepository.findFirstByPurchase_IdAndStatusOrderByCreatedAtDesc(
                            purchase.getId(), MusicPaymentStatus.CAPTURED).isPresent();
            return new PurchaseStatusResponse(purchase.getId(), purchase.getStatus().name(),
                    purchase.getTrack().getTitle(), purchase.getTrack().getFileReference(),
                    purchase.getAmountPaise(), purchase.getCurrency(), downloadable,
                    purchase.getCreatedAt(), purchase.getPaidAt());
        });
    }

    public PurchaseStatusResponse cancel(UUID purchaseId, String clientToken) {
        return transactionTemplate.execute(status -> {
            MusicPurchase purchase = purchaseRepository.findByIdForUpdate(purchaseId)
                    .orElseThrow(MusicPaymentException::notFound);
            authorizeClientToken(purchase, clientToken, false);
            if (purchase.getStatus() != MusicPurchaseStatus.PAID) {
                purchase.setStatus(MusicPurchaseStatus.CANCELLED);
            }
            return toStatusResponse(purchase);
        });
    }

    public DownloadedFile download(UUID purchaseId, String clientToken) {
        return transactionTemplate.execute(status -> {
            MusicPurchase purchase = purchaseRepository.findByIdForUpdate(purchaseId)
                    .orElseThrow(MusicPaymentException::notFound);
            authorizeClientToken(purchase, clientToken, true);
            if (purchase.getStatus() != MusicPurchaseStatus.PAID
                    || purchase.getDownloadAccessExpiresAt() == null
                    || !purchase.getDownloadAccessExpiresAt().isAfter(Instant.now())) {
                throw MusicPaymentException.forbidden();
            }
            MusicPayment payment = paymentRepository.findFirstByPurchase_IdAndStatusOrderByCreatedAtDesc(
                            purchase.getId(), MusicPaymentStatus.CAPTURED)
                    .orElseThrow(MusicPaymentException::forbidden);
            MusicTrack track = purchase.getTrack();
            Resource resource = resourceLoader.getResource("classpath:/private-music/" + track.getFileReference());
            try {
                if (!resource.exists() || !resource.isReadable()) throw MusicPaymentException.notFound();
                long contentLength = resource.contentLength();
                downloadRepository.saveAndFlush(new MusicDownload(purchase, track, payment));
                return new DownloadedFile(resource, track.getFileReference(), contentLength);
            } catch (IOException exception) {
                throw MusicPaymentException.notFound();
            }
        });
    }

    public void processWebhookPayment(String eventType, JsonNode payment) {
        String paymentId = payment.path("id").asText("");
        String orderId = payment.path("order_id").asText("");
        if (paymentId.isBlank() || orderId.isBlank()) return;

        Optional<MusicPurchase> found = purchaseRepository.findByRazorpayOrderId(orderId);
        if (found.isEmpty()) return;

        MusicPurchase purchase = found.get();
        PaymentDetails details = parseAndValidatePayment(purchase, payment, paymentId);
        if (eventType.equals("payment.captured")) {
            details = details.withStatus(MusicPaymentStatus.CAPTURED);
        } else if (eventType.equals("payment.authorized")) {
            details = details.withStatus(MusicPaymentStatus.AUTHORIZED);
        } else if (eventType.equals("payment.failed")) {
            details = details.withStatus(MusicPaymentStatus.FAILED);
        } else {
            return;
        }
        persistPayment(purchase.getId(), details);
    }

    private void persistPayment(UUID purchaseId, PaymentDetails details) {
        transactionTemplate.executeWithoutResult(status -> {
            MusicPurchase purchase = purchaseRepository.findByIdForUpdate(purchaseId)
                    .orElseThrow(MusicPaymentException::notFound);
            MusicPayment payment = paymentRepository.findByRazorpayPaymentId(details.paymentId())
                    .orElse(null);
            if (payment != null && !payment.getPurchase().getId().equals(purchase.getId())) {
                throw MusicPaymentException.conflict("This payment is linked to a different purchase.");
            }
            if (payment == null) {
                payment = new MusicPayment(purchase, details.paymentId(), details.amountPaise(),
                        details.currency(), details.status());
            } else {
                payment.updateStatus(details.status());
            }
            paymentRepository.save(payment);

            if (details.status() == MusicPaymentStatus.CAPTURED) {
                Instant now = Instant.now();
                purchase.markPaid(now, now.plus(DOWNLOAD_ACCESS_WINDOW));
            } else if (purchase.getStatus() != MusicPurchaseStatus.PAID
                    && details.status() == MusicPaymentStatus.FAILED) {
                purchase.setStatus(MusicPurchaseStatus.FAILED);
            } else if (purchase.getStatus() != MusicPurchaseStatus.PAID
                    && details.status() == MusicPaymentStatus.AUTHORIZED) {
                purchase.setStatus(MusicPurchaseStatus.PENDING);
            }
            purchaseRepository.save(purchase);
        });
    }

    private PaymentDetails parseAndValidatePayment(MusicPurchase purchase, JsonNode payment,
            String expectedPaymentId) {
        if (payment == null) throw MusicPaymentException.unavailable();
        String paymentId = payment.path("id").asText("");
        String orderId = payment.path("order_id").asText("");
        int amount = payment.path("amount").asInt(-1);
        String currency = payment.path("currency").asText("");
        String providerStatus = payment.path("status").asText("pending").toLowerCase(Locale.ROOT);
        if (!paymentId.equals(expectedPaymentId)
                || !orderId.equals(purchase.getRazorpayOrderId())
                || amount != purchase.getAmountPaise()
                || !currency.equals(purchase.getCurrency())) {
            throw MusicPaymentException.badRequest("Payment details do not match this purchase.");
        }

        MusicPaymentStatus paymentStatus = switch (providerStatus) {
            case "captured" -> MusicPaymentStatus.CAPTURED;
            case "authorized" -> MusicPaymentStatus.AUTHORIZED;
            case "failed" -> MusicPaymentStatus.FAILED;
            default -> MusicPaymentStatus.PENDING;
        };
        return new PaymentDetails(paymentId, amount, currency, paymentStatus);
    }

    private void authorizeClientToken(MusicPurchase purchase, String clientToken, boolean requireUnexpired) {
        if (clientToken == null || clientToken.isBlank()
                || !MessageDigest.isEqual(purchase.getClientTokenHash().getBytes(StandardCharsets.US_ASCII),
                        sha256(clientToken).getBytes(StandardCharsets.US_ASCII))) {
            throw MusicPaymentException.forbidden();
        }
        if (requireUnexpired && purchase.getStatus() == MusicPurchaseStatus.PAID
                && (purchase.getDownloadAccessExpiresAt() == null
                        || !purchase.getDownloadAccessExpiresAt().isAfter(Instant.now()))) {
            throw new MusicPaymentException(HttpStatus.GONE, "Download access has expired.");
        }
    }

    private MusicOrderResponse toOrderResponse(MusicPurchase purchase) {
        return new MusicOrderResponse(purchase.getId(), purchase.getRazorpayOrderId(),
                purchase.getAmountPaise(), purchase.getCurrency(), gateway.getKeyId(),
                purchase.getCustomer().getEmail(), purchase.getTrack().getTitle(),
                purchase.getTrack().getFileReference(), purchase.getStatus().name());
    }

    private PurchaseStatusResponse toStatusResponse(MusicPurchase purchase) {
        boolean downloadable = purchase.getStatus() == MusicPurchaseStatus.PAID
                && purchase.getDownloadAccessExpiresAt() != null
                && purchase.getDownloadAccessExpiresAt().isAfter(Instant.now());
        return new PurchaseStatusResponse(purchase.getId(), purchase.getStatus().name(),
                purchase.getTrack().getTitle(), purchase.getTrack().getFileReference(),
                purchase.getAmountPaise(), purchase.getCurrency(), downloadable,
                purchase.getCreatedAt(), purchase.getPaidAt());
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception exception) {
            throw new IllegalStateException("The purchase session could not be initialized.");
        }
    }

    private record PaymentDetails(String paymentId, int amountPaise, String currency,
            MusicPaymentStatus status) {
        private PaymentDetails withStatus(MusicPaymentStatus newStatus) {
            return new PaymentDetails(paymentId, amountPaise, currency, newStatus);
        }
    }
}
