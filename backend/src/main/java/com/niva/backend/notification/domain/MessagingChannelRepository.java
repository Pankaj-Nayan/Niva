package com.niva.backend.notification.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.notification.Messenger;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MessagingChannelRepository extends JpaRepository<MessagingChannel, UUID> {

	Optional<MessagingChannel> findByChannel(Messenger channel);

	/** Across hospitals: call only in a platform-wide scope. */
	List<MessagingChannel> findByChannelAndAddressAndEnabledTrue(Messenger channel, String address);

}
