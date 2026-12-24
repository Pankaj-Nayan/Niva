package com.niva.backend.blood.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ContactRevealRepository extends JpaRepository<ContactReveal, UUID> {

	long countByRequesterHashAndRevealedAtAfter(String requesterHash, Instant after);

	long countByDonorIdAndRevealedAtAfter(UUID donorId, Instant after);

	boolean existsByDonorIdAndRequesterHashAndRevealedAtAfter(UUID donorId, String requesterHash, Instant after);

	long countByDonorId(UUID donorId);

	List<ContactReveal> findByDonorIdOrderByRevealedAt(UUID donorId);

	List<ContactReveal> findByRequesterHashOrderByRevealedAt(String requesterHash);

}
