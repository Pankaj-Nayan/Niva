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

	/** Marks a reveal whose caller's data was erased: it matches no number. */
	public static final String ERASED = "erased";

	/**
	 * SHA-256 of the caller's verified number: enough to count, not to tell who it was. {@link #ERASED} once the
	 * caller's data was erased.
	 */
	@Column(name = "requester_hash", nullable = false, length = 64)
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

	/** The reveal still counts for the donor's daily limit, but no longer leads to the caller. */
	public void forgetRequester() {
		this.requesterHash = ERASED;
	}

}
