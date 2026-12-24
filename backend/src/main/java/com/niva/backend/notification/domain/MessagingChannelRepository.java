package com.niva.backend.notification.domain;

import java.util.Optional;
import java.util.UUID;

import com.niva.backend.notification.NotificationChannel;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MessagingChannelRepository extends JpaRepository<MessagingChannel, UUID> {

	Optional<MessagingChannel> findByChannel(NotificationChannel channel);

}
