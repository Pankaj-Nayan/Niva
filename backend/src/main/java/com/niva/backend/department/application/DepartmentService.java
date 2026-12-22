package com.niva.backend.department.application;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.niva.backend.department.domain.Department;
import com.niva.backend.department.domain.DepartmentRepository;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.ResourceNotFoundException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DepartmentService {

	private final DepartmentRepository departments;

	private final Clock clock;

	DepartmentService(DepartmentRepository departments, Clock clock) {
		this.departments = departments;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<Department> list() {
		return this.departments.findAllByOrderByName();
	}

	@Transactional(readOnly = true)
	public Department get(UUID id) {
		return this.departments.findOneById(id).orElseThrow(() -> new ResourceNotFoundException("Department"));
	}

	@Transactional
	public Department create(String name, String description) {
		return save(Department.create(name, description, this.clock.instant()));
	}

	@Transactional
	public Department update(UUID id, String name, String description, boolean active) {
		Department department = get(id);
		department.update(name, description, active);
		return save(department);
	}

	@Transactional
	public void delete(UUID id) {
		this.departments.delete(get(id));
		try {
			this.departments.flush();
		}
		catch (DataIntegrityViolationException ex) {
			throw new ConflictException("The department is in use. Deactivate it instead.");
		}
	}

	private Department save(Department department) {
		try {
			return this.departments.saveAndFlush(department);
		}
		catch (DataIntegrityViolationException ex) {
			throw new ConflictException("A department with this name already exists");
		}
	}

}
