package com.rooted.rooted_backend.subscription;

import java.sql.SQLException;
import java.util.Locale;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NewsletterSubscriptionService {

    private final NewsletterSubscriptionRepository newsletterSubscriptionRepository;

    public NewsletterSubscriptionService(NewsletterSubscriptionRepository newsletterSubscriptionRepository) {
        this.newsletterSubscriptionRepository = newsletterSubscriptionRepository;
    }

    @Transactional
    public SubscriptionResponse create(CreateSubscriptionRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (newsletterSubscriptionRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateSubscriptionException();
        }

        try {
            newsletterSubscriptionRepository.saveAndFlush(new NewsletterSubscription(
                    request.name().trim(), email, normalizeInterest(request.interest())));
        } catch (DataIntegrityViolationException exception) {
            if (hasUniqueConstraintViolation(exception)) {
                throw new DuplicateSubscriptionException();
            }
            throw exception;
        }

        return new SubscriptionResponse("Thank you. Your newsletter subscription has been received.");
    }

    private boolean hasUniqueConstraintViolation(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException && "23505".equals(sqlException.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private String normalizeInterest(String interest) {
        return interest == null || interest.isBlank() ? null : interest.trim();
    }
}
