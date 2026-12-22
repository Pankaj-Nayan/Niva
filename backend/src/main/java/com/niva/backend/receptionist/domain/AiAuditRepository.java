package com.niva.backend.receptionist.domain;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AiAuditRepository extends JpaRepository<AiAuditEntry, UUID> {

	@Query("select e from AiAuditEntry e where :sessionId is null or e.sessionId = :sessionId")
	Page<AiAuditEntry> search(@Param("sessionId") UUID sessionId, Pageable pageable);

}
