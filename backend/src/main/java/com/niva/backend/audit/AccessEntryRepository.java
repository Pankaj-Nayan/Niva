package com.niva.backend.audit;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface AccessEntryRepository extends Repository<AccessEntry, UUID> {

	@Query("select e from AccessEntry e where e.createdAt >= :from and e.createdAt < :to "
			+ "and (:patientId is null or e.patientId = :patientId) and (:actorId is null or e.actorId = :actorId) "
			+ "and (:action is null or e.action = :action) and (:reason is null or e.reason = :reason)")
	Page<AccessEntry> search(@Param("from") Instant from, @Param("to") Instant to, @Param("patientId") UUID patientId,
			@Param("actorId") UUID actorId, @Param("action") AccessAction action, @Param("reason") RevealReason reason,
			Pageable pageable);

	/** Of all hospitals. A limited number at a time, so that no request has to wait for long. */
	@Modifying
	@NativeQuery("delete from access_log where created_at < :before order by created_at limit 10000")
	int deleteSomeBefore(@Param("before") Instant before);

}
