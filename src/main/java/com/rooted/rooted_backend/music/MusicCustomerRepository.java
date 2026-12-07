package com.rooted.rooted_backend.music;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MusicCustomerRepository extends JpaRepository<MusicCustomer, Long> {
    Optional<MusicCustomer> findByEmail(String email);
}
