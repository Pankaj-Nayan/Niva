package com.niva.backend.receptionist.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.repository.query.Param;

public interface MessengerChatRepository extends JpaRepository<MessengerChat, UUID> {

	Optional<MessengerChat> findByMediumAndChatKey(SessionMedium medium, String chatKey);

	List<MessengerChat> findByPhoneHash(String phoneHash);

	/** Covers all hospitals; their messages go with them. */
	@Modifying
	@NativeQuery("delete from messenger_chats where last_message_at < :cutoff")
	int deleteQuietSince(@Param("cutoff") Instant cutoff);

}
