package com.rooted.rooted_backend.subscription;

import org.springframework.data.jpa.repository.JpaRepository;

public interface NewsletterSubscriptionRepository extends JpaRepository<NewsletterSubscription, Long> {
    boolean existsByEmailIgnoreCase(String email);
}
