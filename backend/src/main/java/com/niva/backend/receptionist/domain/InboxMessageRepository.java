package com.niva.backend.receptionist.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface InboxMessageRepository extends JpaRepository<InboxMessage, UUID> {

	/** Oldest first, skipping what another instance has locked. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query("select m from InboxMessage m where m.status = :pending and m.nextAttemptAt <= :now order by m.receivedAt")
	List<InboxMessage> findDueForUpdate(@Param("pending") InboxMessage.Status pending, @Param("now") Instant now,
			Limit limit);

	boolean existsByChatIdAndProviderMessageId(UUID chatId, String providerMessageId);

	/** Whether an older message of the chat is still unanswered: messages are answered in order. */
	@Query("select count(m) > 0 from InboxMessage m where m.chatId = :chatId and m.status = :pending "
			+ "and m.receivedAt < :receivedAt")
	boolean hasEarlier(@Param("chatId") UUID chatId, @Param("pending") InboxMessage.Status pending,
			@Param("receivedAt") Instant receivedAt);

	/** Covers all hospitals. Answered messages have no content any more. */
	@Modifying
	@NativeQuery("delete from messenger_inbox where status <> 'PENDING' and received_at < :cutoff")
	int deleteFinishedBefore(@Param("cutoff") Instant cutoff);

}
