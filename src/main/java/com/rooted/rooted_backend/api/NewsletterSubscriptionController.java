package com.rooted.rooted_backend.api;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rooted.rooted_backend.subscription.CreateSubscriptionRequest;
import com.rooted.rooted_backend.subscription.NewsletterSubscriptionService;
import com.rooted.rooted_backend.subscription.SubscriptionResponse;

@RestController
@RequestMapping("/api/newsletter")
public class NewsletterSubscriptionController {

    private final NewsletterSubscriptionService newsletterSubscriptionService;

    public NewsletterSubscriptionController(NewsletterSubscriptionService newsletterSubscriptionService) {
        this.newsletterSubscriptionService = newsletterSubscriptionService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SubscriptionResponse create(@Valid @RequestBody CreateSubscriptionRequest request) {
        return newsletterSubscriptionService.create(request);
    }
}
