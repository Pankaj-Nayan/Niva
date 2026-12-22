package com.niva.backend.department;

import java.util.UUID;

public record DepartmentInfo(UUID id, String name, String description, boolean active) {
}
