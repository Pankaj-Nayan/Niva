package com.niva.backend.receptionist.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CallbackRepository extends JpaRepository<Callback, UUID> {

	Optional<Callback> findOneById(UUID id);

	List<Callback> findBySessionIdAndStatus(UUID sessionId, CallbackStatus status);

	List<Callback> findBySessionIdOrderByCreatedAt(UUID sessionId);

	@Query("select c from Callback c where c.createdAt >= :since")
	List<Callback> findCreatedSince(@Param("since") Instant since);

	@Modifying
	@Query("delete from Callback c where c.sessionId in :sessionIds")
	void deleteOf(@Param("sessionIds") Collection<UUID> sessionIds);

	Page<Callback> findByStatus(CallbackStatus status, Pageable pageable);

	/** Closed ones, when the hospital's transcripts of that age are due, after a day at the earliest. Covers all hospitals. */
	@Modifying
	@NativeQuery("""
			delete c from receptionist_callbacks c
			left join receptionist_settings s on s.hospital_id = c.hospital_id
			where c.status = 'DONE' and c.closed_at <
				timestampadd(day, -greatest(coalesce(s.transcript_retention_days, :defaultDays), 1), :now)
			""")
	int deleteExpired(@Param("defaultDays") int defaultDays, @Param("now") Instant now);

}
