package com.niva.backend.receptionist.web;

import com.niva.backend.audit.RevealReason;
import jakarta.validation.constraints.NotNull;

record RevealRequest(@NotNull RevealReason reason) {
}
