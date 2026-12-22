package com.niva.backend.hospital;

import java.time.ZoneId;
import java.util.UUID;

/** What other modules may know about a hospital. */
public record HospitalInfo(UUID id, String slug, String name, boolean active, ZoneId timeZone) {
}
