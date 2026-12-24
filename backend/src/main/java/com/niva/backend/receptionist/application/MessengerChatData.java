package com.niva.backend.receptionist.application;

import java.time.Instant;
import java.util.List;

import com.niva.backend.patient.PatientDataSource;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.receptionist.domain.MessengerChat;
import com.niva.backend.receptionist.domain.MessengerChatRepository;
import com.niva.backend.receptionist.domain.SessionMedium;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * The WhatsApp numbers and Telegram chats that wrote with the patient's own number. Their conversations are exported
 * and erased with the other conversations. A Telegram chat whose user never shared their number can't be linked to a
 * patient; it goes after the chat retention.
 */
@Component
@Order(3)
class MessengerChatData implements PatientDataSource {

	private final MessengerChatRepository chats;

	MessengerChatData(MessengerChatRepository chats) {
		this.chats = chats;
	}

	@Override
	public String name() {
		return "messengerChats";
	}

	@Override
	public List<ExportedChat> export(PatientInfo patient) {
		if (patient.phone() == null) {
			return List.of();
		}
		return this.chats.findByPhoneHash(Sha256.hex(patient.phone()))
			.stream()
			.map(chat -> new ExportedChat(chat.getMedium(), chat.getCreatedAt(), chat.getConsentedAt(),
					chat.getLastMessageAt()))
			.toList();
	}

	@Override
	public void erase(PatientInfo patient) {
		if (patient.phone() != null) {
			List<MessengerChat> found = this.chats.findByPhoneHash(Sha256.hex(patient.phone()));
			this.chats.deleteAll(found); // the inbox goes with them
		}
	}

	record ExportedChat(SessionMedium messenger, Instant firstMessageAt, Instant agreedAt, Instant lastMessageAt) {
	}

}
