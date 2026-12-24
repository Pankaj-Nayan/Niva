package com.niva.backend.receptionist.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CareCaseRepository extends JpaRepository<CareCase, UUID> {

	/** A query, so that the tenant filter applies. */
	@Query("select c from CareCase c where c.id = :id")
	Optional<CareCase> findOne(@Param("id") UUID id);

	@Query("select c from CareCase c where c.sessionId = :sessionId and c.state <> CareCaseState.RESOLVED")
	Optional<CareCase> findOpenOfSession(@Param("sessionId") UUID sessionId);

	/** Escalated first, then the most urgent, then the oldest. */
	@Query("select c from CareCase c where c.state <> CareCaseState.RESOLVED order by "
			+ "case when c.state = CareCaseState.ESCALATED then 0 when c.state = CareCaseState.OPEN then 1 else 2 end, "
			+ "case when c.urgency = Urgency.HIGH then 0 else 1 end, c.openedAt, c.id")
	List<CareCase> findOpen(Pageable pageable);

	@Query("select c from CareCase c where c.state = CareCaseState.RESOLVED")
	Page<CareCase> findResolved(Pageable pageable);

	List<CareCase> findBySessionIdInOrderByOpenedAt(java.util.Collection<UUID> sessionIds);

	@Query("select c from CareCase c where c.state = CareCaseState.OPEN and c.dueAt <= :now")
	List<CareCase> findOverdue(@Param("now") Instant now);

	@Query("select c from CareCase c where c.openedAt >= :since")
	List<CareCase> findOpenedSince(@Param("since") Instant since);

}
