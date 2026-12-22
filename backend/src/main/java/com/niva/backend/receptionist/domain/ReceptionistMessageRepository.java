package com.niva.backend.receptionist.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReceptionistMessageRepository extends JpaRepository<ReceptionistMessage, UUID> {

	List<ReceptionistMessage> findBySessionIdOrderByPosition(UUID sessionId);

	@Modifying
	@Query("delete from ReceptionistMessage m where m.sessionId in :sessionIds")
	void deleteOf(@Param("sessionIds") Collection<UUID> sessionIds);

	/** Covers all hospitals, suspended ones included. Native queries are not tenant-filtered. */
	@Modifying
	@NativeQuery("""
			delete m from receptionist_messages m
			left join receptionist_settings s on s.hospital_id = m.hospital_id
			where m.created_at < timestampadd(day, -coalesce(s.transcript_retention_days, :defaultDays), :now)
			""")
	int deleteExpired(@Param("defaultDays") int defaultDays, @Param("now") Instant now);

}
