package com.rooted.rooted_backend.api;

import java.util.UUID;

import com.rooted.rooted_backend.music.MusicApiModels.CreateOrderRequest;
import com.rooted.rooted_backend.music.MusicApiModels.DownloadedFile;
import com.rooted.rooted_backend.music.MusicApiModels.FailedPaymentRequest;
import com.rooted.rooted_backend.music.MusicApiModels.MusicOrderResponse;
import com.rooted.rooted_backend.music.MusicApiModels.PurchaseRequest;
import com.rooted.rooted_backend.music.MusicApiModels.PurchaseStatusResponse;
import com.rooted.rooted_backend.music.MusicApiModels.VerifyPaymentRequest;
import com.rooted.rooted_backend.music.MusicApiModels.TrackPriceResponse;
import com.rooted.rooted_backend.music.MusicPurchaseService;
import com.rooted.rooted_backend.music.MusicPaymentException;
import com.rooted.rooted_backend.music.RazorpayWebhookService;
import jakarta.validation.Valid;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/music")
public class MusicPurchaseController {

    private static final String CLIENT_TOKEN_HEADER = "Idempotency-Key";
    private static final String ORDER_TOKEN_HEADER = "X-Music-Order-Token";

    private final MusicPurchaseService purchaseService;
    private final RazorpayWebhookService webhookService;

    public MusicPurchaseController(MusicPurchaseService purchaseService, RazorpayWebhookService webhookService) {
        this.purchaseService = purchaseService;
        this.webhookService = webhookService;
    }

    @GetMapping("/tracks")
    public TrackPriceResponse trackPrice(@RequestParam String instrumentSlug, @RequestParam int soundNumber) {
        return purchaseService.trackPrice(instrumentSlug, soundNumber);
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public MusicOrderResponse createOrder(@Valid @RequestBody CreateOrderRequest request,
            @RequestHeader(CLIENT_TOKEN_HEADER) String clientToken) {
        if (!clientToken.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw MusicPaymentException.badRequest("A valid request key is required.");
        }
        return purchaseService.createOrder(request, clientToken);
    }

    @PostMapping("/verify")
    public ResponseEntity<PurchaseStatusResponse> verifyPayment(@Valid @RequestBody VerifyPaymentRequest request,
            @RequestHeader(ORDER_TOKEN_HEADER) String orderToken) {
        PurchaseStatusResponse status = purchaseService.verifyPayment(request.purchaseId(), orderToken,
                request.razorpayOrderId(), request.razorpayPaymentId(), request.razorpaySignature());
        return responseFor(status);
    }

    @GetMapping("/status")
    public ResponseEntity<PurchaseStatusResponse> status(@RequestParam UUID purchaseId,
            @RequestHeader(ORDER_TOKEN_HEADER) String orderToken) {
        return responseFor(purchaseService.status(purchaseId, orderToken));
    }

    @PostMapping("/cancel")
    public ResponseEntity<PurchaseStatusResponse> cancel(@Valid @RequestBody PurchaseRequest request,
            @RequestHeader(ORDER_TOKEN_HEADER) String orderToken) {
        return responseFor(purchaseService.cancel(request.purchaseId(), orderToken));
    }

    @PostMapping("/failure")
    public ResponseEntity<PurchaseStatusResponse> confirmFailedPayment(
            @Valid @RequestBody FailedPaymentRequest request,
            @RequestHeader(ORDER_TOKEN_HEADER) String orderToken) {
        return responseFor(purchaseService.confirmFailedPayment(request.purchaseId(), orderToken,
                request.razorpayPaymentId()));
    }

    @PostMapping("/downloads")
    public ResponseEntity<InputStreamResource> download(@Valid @RequestBody PurchaseRequest request,
            @RequestHeader(ORDER_TOKEN_HEADER) String orderToken) throws java.io.IOException {
        DownloadedFile downloadedFile = purchaseService.download(request.purchaseId(), orderToken);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("audio/mpeg"))
                .contentLength(downloadedFile.contentLength())
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(downloadedFile.filename()).build().toString())
                .body(new InputStreamResource(downloadedFile.resource().getInputStream()));
    }

    @PostMapping("/webhook")
    @ResponseStatus(HttpStatus.OK)
    public void webhook(@RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventId,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
            @RequestBody byte[] rawBody) {
        webhookService.accept(eventId, signature, rawBody);
    }

    private ResponseEntity<PurchaseStatusResponse> responseFor(PurchaseStatusResponse status) {
        if (status.status().equals("PENDING")) {
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(status);
        }
        return ResponseEntity.ok(status);
    }
}
