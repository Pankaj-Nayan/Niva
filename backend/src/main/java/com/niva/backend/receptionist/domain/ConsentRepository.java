package com.niva.backend.receptionist.domain;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsentRepository extends JpaRepository<Consent, UUID> {

	Optional<Consent> findBySessionId(UUID sessionId);

}
