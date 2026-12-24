package com.niva.backend.receptionist.domain;

import java.time.Instant;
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

public interface ReceptionistSessionRepository extends JpaRepository<ReceptionistSession, UUID> {

	/** A query, so that the tenant filter applies. */
	@Query("select s from ReceptionistSession s where s.id = :id")
	Optional<ReceptionistSession> findOne(@Param("id") UUID id);

	/**
	 * Forgets phone numbers when the transcript is due, after a day at the earliest. Conversations
	 * waiting for staff keep theirs: somebody has to call back. Covers all hospitals.
	 */
	@Modifying
	@NativeQuery("""
			update receptionist_sessions r
			left join receptionist_settings s on s.hospital_id = r.hospital_id
			set r.verified_phone = null
			where r.verified_phone is not null and r.status <> 'HANDOFF' and r.last_activity_at <
				timestampadd(day, -greatest(coalesce(s.transcript_retention_days, :defaultDays), 1), :now)
			""")
	int forgetExpiredPhones(@Param("defaultDays") int defaultDays, @Param("now") Instant now);

	List<ReceptionistSession> findByVerifiedPhoneOrderByStartedAt(String verifiedPhone);

	/** Open conversations that sound urgent: the most urgent first, then the oldest. */
	@Query("select s from ReceptionistSession s where s.urgency <> Urgency.NONE and s.status <> SessionStatus.ENDED "
			+ "order by case when s.urgency = Urgency.HIGH then 0 else 1 end, s.urgencyRaisedAt, s.id")
	List<ReceptionistSession> findOpenUrgent(Pageable pageable);

	/** Not ended and with a message since the given time; without patients who have only signed in. */
	@Query("select s from ReceptionistSession s where s.status <> SessionStatus.ENDED and s.lastActivityAt >= :since "
			+ "and (s.channel <> SessionChannel.PATIENT or s.messageCount > 0) order by s.lastActivityAt desc, s.id")
	List<ReceptionistSession> findOngoing(@Param("since") Instant since, Pageable pageable);

	/** Without patients who are only signed in and have not written anything. */
	@Query("select s from ReceptionistSession s where (:status is null or s.status = :status) "
			+ "and (s.channel <> SessionChannel.PATIENT or s.messageCount > 0)")
	Page<ReceptionistSession> search(@Param("status") SessionStatus status, Pageable pageable);

}
