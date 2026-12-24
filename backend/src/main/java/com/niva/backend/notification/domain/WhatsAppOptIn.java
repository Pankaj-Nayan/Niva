package com.niva.backend.notification.domain;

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

/** The holder of a number agreed to get the hospital's messages on WhatsApp, until they opt out. */
@Entity
@Table(name = "whatsapp_opt_ins")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WhatsAppOptIn {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	/** SHA-256 of the number: the number itself is with the patient already. */
	@Column(name = "phone_hash", nullable = false, updatable = false, length = 64)
	private String phoneHash;

	@Column(name = "opted_in_at", nullable = false)
	private Instant optedInAt;

	@Column(name = "opted_out_at")
	private Instant optedOutAt;

	public static WhatsAppOptIn of(String phoneHash, Instant now) {
		WhatsAppOptIn optIn = new WhatsAppOptIn();
		optIn.id = UUID.randomUUID();
		optIn.phoneHash = phoneHash;
		optIn.optedInAt = now;
		return optIn;
	}

	public boolean isActive() {
		return this.optedOutAt == null;
	}

	public void optIn(Instant now) {
		if (!isActive()) {
			this.optedInAt = now;
			this.optedOutAt = null;
		}
	}

	public void optOut(Instant now) {
		if (isActive()) {
			this.optedOutAt = now;
		}
	}

}
