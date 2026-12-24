package com.niva.backend.blood.domain;

import java.time.Instant;
import java.util.UUID;

import com.niva.backend.blood.BloodGroup;
import com.niva.backend.shared.privacy.PersonalData;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** A volunteer who agreed to be asked for blood. One per number and hospital. */
@Entity
@Table(name = "blood_donors")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BloodDonor {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@PersonalData
	@Column(name = "full_name", nullable = false, length = 100)
	private String fullName;

	@PersonalData
	@Column(nullable = false, updatable = false, length = 16)
	private String phone;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "blood_group", nullable = false, length = 12)
	private BloodGroup bloodGroup;

	@Column(nullable = false, length = 100)
	private String district;

	/** The donor agreed that callers with a verified number get it. Otherwise only the hospital calls. */
	@Column(name = "share_phone", nullable = false)
	private boolean sharePhone;

	@Column(name = "consent_at", nullable = false)
	private Instant consentAt;

	/** Null when the donor registered themselves. */
	@Column(name = "consent_by")
	private UUID consentBy;

	@Column(name = "registered_at", nullable = false, updatable = false)
	private Instant registeredAt;

	@Column(name = "withdrawn_at")
	private Instant withdrawnAt;

	@Version
	private Long version;

	public static BloodDonor register(String phone, Instant now) {
		BloodDonor donor = new BloodDonor();
		donor.id = UUID.randomUUID();
		donor.phone = phone;
		donor.registeredAt = now;
		return donor;
	}

	/** Registers again, or changes the details. Consent is given again each time. */
	public void agree(String fullName, BloodGroup bloodGroup, String district, boolean sharePhone, UUID consentBy,
			Instant now) {
		this.fullName = fullName.strip();
		this.bloodGroup = bloodGroup;
		this.district = district.strip();
		this.sharePhone = sharePhone;
		this.consentBy = consentBy;
		this.consentAt = now;
		this.withdrawnAt = null;
	}

	public void withdraw(Instant now) {
		if (this.withdrawnAt == null) {
			this.withdrawnAt = now;
		}
	}

	public boolean isActive() {
		return this.withdrawnAt == null;
	}

	/** What callers see before getting the number: the first name only. */
	public String firstName() {
		return this.fullName.split("\\s+")[0];
	}

}
