package com.niva.backend.blood.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.TenantId;

/** A donor's number given to a caller. */
@Entity
@Table(name = "blood_contact_reveals")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ContactReveal {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "donor_id", nullable = false, updatable = false)
	private UUID donorId;

	/** SHA-256 of the caller's verified number: enough to count, not to tell who it was. */
	@Column(name = "requester_hash", nullable = false, updatable = false, length = 64)
	private String requesterHash;

	@Column(name = "revealed_at", nullable = false, updatable = false)
	private Instant revealedAt;

	public static ContactReveal of(UUID donorId, String requesterHash, Instant now) {
		ContactReveal reveal = new ContactReveal();
		reveal.id = UUID.randomUUID();
		reveal.donorId = donorId;
		reveal.requesterHash = requesterHash;
		reveal.revealedAt = now;
		return reveal;
	}

}
