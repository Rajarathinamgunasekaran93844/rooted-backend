package com.rooted.rooted_backend.subscription;

import java.util.Locale;
import java.sql.SQLException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SubscriptionService {

    private final SubscriptionRepository subscriptionRepository;

    public SubscriptionService(SubscriptionRepository subscriptionRepository) {
        this.subscriptionRepository = subscriptionRepository;
    }

    @Transactional
    public SubscriptionResponse create(CreateSubscriptionRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (subscriptionRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateSubscriptionException();
        }

        try {
            subscriptionRepository.saveAndFlush(
                    new Subscription(request.name().trim(), email, normalizeInterest(request.interest())));
        } catch (DataIntegrityViolationException exception) {
            if (hasUniqueConstraintViolation(exception)) {
                throw new DuplicateSubscriptionException();
            }
            throw exception;
        }
        return new SubscriptionResponse(SubscriptionResponse.GENERIC_MESSAGE);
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
