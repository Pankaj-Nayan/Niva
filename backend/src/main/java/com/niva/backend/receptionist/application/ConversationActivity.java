package com.niva.backend.receptionist.application;

import java.util.UUID;

import com.niva.backend.receptionist.domain.SessionStatus;

/** A conversation with the assistant got a message, was taken over or ended. Nothing in it identifies anybody. */
public record ConversationActivity(UUID hospitalId, UUID sessionId, SessionStatus status) {
}
