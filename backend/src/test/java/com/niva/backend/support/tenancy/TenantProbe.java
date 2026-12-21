package com.niva.backend.support.tenancy;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/**
 * Test-only tenant-owned entity, shaped like every future business entity (a {@code @TenantId}
 * hospital column). It proves the tenancy mechanism without inventing product data. Its table
 * comes from the test-only migration in {@code db/test-migration}.
 */
@Entity
@Table(name = "test_tenant_probes")
public class TenantProbe {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(nullable = false, length = 100)
	private String label;

	protected TenantProbe() {
	}

	public TenantProbe(String label) {
		this.id = UUID.randomUUID();
		this.label = label;
	}

	public UUID getId() {
		return this.id;
	}

	public UUID getHospitalId() {
		return this.hospitalId;
	}

	public String getLabel() {
		return this.label;
	}

}
