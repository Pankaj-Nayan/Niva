package com.niva.backend.receptionist.domain;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReceptionistSessionRepository extends JpaRepository<ReceptionistSession, UUID> {

	/** A query, so that the tenant filter applies. */
	@Query("select s from ReceptionistSession s where s.id = :id")
	Optional<ReceptionistSession> findOne(@Param("id") UUID id);

	@Query("select s from ReceptionistSession s where :status is null or s.status = :status")
	Page<ReceptionistSession> search(@Param("status") SessionStatus status, Pageable pageable);

}
