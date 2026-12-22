package com.niva.backend.identity;

import java.util.UUID;

import com.niva.backend.shared.security.Role;

public record StaffMember(UUID id, String displayName, Role role, boolean active) {
}
