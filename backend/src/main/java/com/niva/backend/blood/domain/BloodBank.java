package com.niva.backend.blood.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.TenantId;

/** A blood bank as the imported source file lists it. Public information. */
@Entity
@Table(name = "blood_banks")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BloodBank {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(nullable = false, updatable = false, length = 200)
	private String name;

	@Column(nullable = false, updatable = false, length = 300)
	private String address;

	@Column(nullable = false, updatable = false, length = 100)
	private String district;

	@Column(updatable = false, length = 30)
	private String phone;

	@Column(name = "open_all_day", nullable = false, updatable = false)
	private boolean openAllDay;

	/** Null, like the longitude, when the source doesn't say where the bank is. */
	@Column(updatable = false, precision = 9, scale = 6)
	private BigDecimal latitude;

	@Column(updatable = false, precision = 9, scale = 6)
	private BigDecimal longitude;

	@Column(nullable = false, updatable = false, length = 200)
	private String source;

	@Column(name = "verified_on", nullable = false, updatable = false)
	private LocalDate verifiedOn;

	@Column(name = "imported_at", nullable = false, updatable = false)
	private Instant importedAt;

	@Column(name = "imported_by", nullable = false, updatable = false)
	private UUID importedBy;

	public static BloodBank imported(String name, String address, String district, String phone, boolean openAllDay,
			BigDecimal latitude, BigDecimal longitude, String source, LocalDate verifiedOn, UUID importedBy, Instant now) {
		BloodBank bank = new BloodBank();
		bank.id = UUID.randomUUID();
		bank.name = name.strip();
		bank.address = address.strip();
		bank.district = district.strip();
		bank.phone = (phone == null || phone.isBlank()) ? null : phone.strip();
		bank.openAllDay = openAllDay;
		bank.latitude = latitude;
		bank.longitude = longitude;
		bank.source = source.strip();
		bank.verifiedOn = verifiedOn;
		bank.importedBy = importedBy;
		bank.importedAt = now;
		return bank;
	}

}
