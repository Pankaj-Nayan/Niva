package com.niva.backend.receptionist.application;

import java.util.UUID;

import com.niva.backend.receptionist.domain.CareCaseState;
import com.niva.backend.receptionist.domain.Urgency;

/** A case was opened, raised, escalated, taken, handed over or resolved. Nothing in it identifies the caller. */
public record CareCaseChanged(UUID hospitalId, UUID caseId, UUID sessionId, CareCaseState state, Urgency urgency) {
}
