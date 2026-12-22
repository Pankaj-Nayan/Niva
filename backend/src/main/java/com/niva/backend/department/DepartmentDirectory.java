package com.niva.backend.department;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.niva.backend.department.domain.Department;
import com.niva.backend.department.domain.DepartmentRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Departments of the current hospital, for other modules. */
@Service
@Transactional(readOnly = true)
public class DepartmentDirectory {

	private final DepartmentRepository departments;

	DepartmentDirectory(DepartmentRepository departments) {
		this.departments = departments;
	}

	public Optional<DepartmentInfo> find(UUID id) {
		return this.departments.findOneById(id).map(DepartmentDirectory::toInfo);
	}

	public Map<UUID, DepartmentInfo> findAll(Collection<UUID> ids) {
		return this.departments.findAllById(ids)
			.stream()
			.map(DepartmentDirectory::toInfo)
			.collect(Collectors.toMap(DepartmentInfo::id, Function.identity()));
	}

	public List<DepartmentInfo> active() {
		return this.departments.findAllByOrderByName()
			.stream()
			.filter(Department::isActive)
			.map(DepartmentDirectory::toInfo)
			.toList();
	}

	private static DepartmentInfo toInfo(Department department) {
		return new DepartmentInfo(department.getId(), department.getName(), department.getDescription(),
				department.isActive());
	}

}
