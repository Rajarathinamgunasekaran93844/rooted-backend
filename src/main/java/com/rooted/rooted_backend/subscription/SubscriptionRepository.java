package com.rooted.rooted_backend.subscription;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {
    boolean existsByEmail(String email);
    boolean existsByEmailIgnoreCase(String email);
    java.util.Optional<Subscription> findByEmail(String email);
}
