package com.niva.backend.notification.domain;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface WhatsAppOptInRepository extends JpaRepository<WhatsAppOptIn, UUID> {

	Optional<WhatsAppOptIn> findByPhoneHash(String phoneHash);

	void deleteByPhoneHash(String phoneHash);

}
