package com.niva.backend.notification.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.niva.backend.notification.NotificationChannel;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

	/** {@code for update skip locked}: several instances can dispatch without sharing a row. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query("select n from Notification n where n.status = NotificationStatus.PENDING and n.nextAttemptAt <= :now "
			+ "order by n.nextAttemptAt")
	List<Notification> findDueForUpdate(@Param("now") Instant now, Limit limit);

	@Query("select n from Notification n where n.template in :templates and (:status is null or n.status = :status) "
			+ "and (:channel is null or n.channel = :channel)")
	Page<Notification> findFiltered(@Param("templates") Collection<NotificationTemplate> templates,
			@Param("status") NotificationStatus status, @Param("channel") NotificationChannel channel,
			Pageable pageable);

	List<Notification> findByReferenceIdInOrderByCreatedAt(Collection<UUID> referenceIds);

	@Modifying
	@Query("delete from Notification n where n.referenceId in :referenceIds")
	void deleteAbout(@Param("referenceIds") Collection<UUID> referenceIds);

	List<Notification> findByReferenceIdOrderByCreatedAt(UUID referenceId);

	@Modifying
	@Query("delete from Notification n where n.status <> NotificationStatus.PENDING and n.createdAt < :cutoff")
	int deleteFinishedBefore(@Param("cutoff") Instant cutoff);

	@Modifying
	@Query("update Notification n set n.variables = null where n.status <> NotificationStatus.PENDING "
			+ "and n.variables is not null and n.updatedAt < :cutoff")
	int forgetValuesOfSentBefore(@Param("cutoff") Instant cutoff);

}
