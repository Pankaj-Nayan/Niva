package com.niva.backend.hospital;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.hospital.domain.Hospital;
import com.niva.backend.hospital.domain.HospitalRepository;
import com.niva.backend.hospital.domain.HospitalStatus;
import com.niva.backend.shared.tenancy.MissingTenantException;
import com.niva.backend.shared.tenancy.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read access to the tenant registry for other modules. */
@Service
@Transactional(readOnly = true)
public class HospitalDirectory {

	private final HospitalRepository hospitals;

	HospitalDirectory(HospitalRepository hospitals) {
		this.hospitals = hospitals;
	}

	public Optional<HospitalInfo> find(UUID hospitalId) {
		return this.hospitals.findById(hospitalId).map(HospitalDirectory::toInfo);
	}

	/** For visitors who are not logged in: the public address of a hospital. */
	public Optional<HospitalInfo> findActiveBySlug(String slug) {
		return this.hospitals.findByCode(slug).filter(Hospital::isActive).map(HospitalDirectory::toInfo);
	}

	/** The hospital of the current tenant scope. */
	public HospitalInfo current() {
		return find(TenantContext.requireHospitalId()).orElseThrow(MissingTenantException::new);
	}

	public boolean isActive(UUID hospitalId) {
		return this.hospitals.findById(hospitalId).map(Hospital::isActive).orElse(false);
	}

	/** For background jobs that iterate hospitals. */
	public List<HospitalInfo> activeHospitals() {
		return this.hospitals.findByStatus(HospitalStatus.ACTIVE).stream().map(HospitalDirectory::toInfo).toList();
	}

	private static HospitalInfo toInfo(Hospital hospital) {
		return new HospitalInfo(hospital.getId(), hospital.getCode(), hospital.getName(), hospital.isActive(),
				hospital.zoneId(), hospital.getLanguage());
	}

}
