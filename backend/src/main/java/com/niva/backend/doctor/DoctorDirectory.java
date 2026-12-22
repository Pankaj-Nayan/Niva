package com.niva.backend.doctor;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.niva.backend.doctor.domain.Doctor;
import com.niva.backend.doctor.domain.DoctorRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Doctors of the current hospital, for other modules. */
@Service
@Transactional(readOnly = true)
public class DoctorDirectory {

	private final DoctorRepository doctors;

	DoctorDirectory(DoctorRepository doctors) {
		this.doctors = doctors;
	}

	public Optional<DoctorInfo> find(UUID id) {
		return this.doctors.findOneById(id).map(DoctorDirectory::toInfo);
	}

	public Optional<DoctorInfo> findByUserId(UUID userId) {
		return this.doctors.findByUserId(userId).map(DoctorDirectory::toInfo);
	}

	public Map<UUID, DoctorInfo> findAll(Collection<UUID> ids) {
		return this.doctors.findAllById(ids)
			.stream()
			.map(DoctorDirectory::toInfo)
			.collect(Collectors.toMap(DoctorInfo::id, Function.identity()));
	}

	/** @param departmentId only this department, or null for all */
	public List<DoctorInfo> active(UUID departmentId) {
		return this.doctors.search(departmentId, true).stream().map(DoctorDirectory::toInfo).toList();
	}

	/**
	 * Locks the doctor until the caller's transaction ends. Everything that changes a doctor's
	 * bookings takes this lock first, so two bookings can't pass the availability check together.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public Optional<DoctorInfo> lockForBooking(UUID id) {
		return this.doctors.findByIdForUpdate(id).map(DoctorDirectory::toInfo);
	}

	private static DoctorInfo toInfo(Doctor doctor) {
		return new DoctorInfo(doctor.getId(), doctor.getDepartmentId(), doctor.getUserId(), doctor.getFullName(),
				doctor.getSpecialization(), doctor.getConsultationMinutes(), doctor.isActive());
	}

}
