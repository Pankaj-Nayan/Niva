package com.niva.backend.receptionist.application;

import java.util.UUID;

import com.niva.backend.receptionist.domain.SessionStatus;
import com.niva.backend.receptionist.domain.Urgency;

/** A conversation became more urgent, was taken over or ended. Nothing in it identifies the caller. */
public record UrgentConversationChanged(UUID hospitalId, UUID sessionId, Urgency urgency, SessionStatus status) {
}
