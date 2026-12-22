package com.niva.backend.department.web;

import java.util.List;
import java.util.UUID;

import com.niva.backend.department.application.DepartmentService;
import com.niva.backend.department.domain.Department;
import com.niva.backend.shared.security.Access;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/departments")
@PreAuthorize(Access.HOSPITAL_ADMIN)
@Tag(name = "Departments", description = "All staff can read; hospital admins manage.")
class DepartmentController {

	private final DepartmentService departments;

	DepartmentController(DepartmentService departments) {
		this.departments = departments;
	}

	@Operation(summary = "List departments")
	@GetMapping
	@PreAuthorize(Access.STAFF)
	List<DepartmentResponse> list() {
		return this.departments.list().stream().map(DepartmentResponse::from).toList();
	}

	@Operation(summary = "Get a department")
	@GetMapping("/{id}")
	@PreAuthorize(Access.STAFF)
	DepartmentResponse get(@PathVariable UUID id) {
		return DepartmentResponse.from(this.departments.get(id));
	}

	@Operation(summary = "Create a department")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	DepartmentResponse create(@Valid @RequestBody CreateDepartmentRequest request) {
		return DepartmentResponse.from(this.departments.create(request.name(), request.description()));
	}

	@Operation(summary = "Update, activate or deactivate a department")
	@PutMapping("/{id}")
	DepartmentResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateDepartmentRequest request) {
		return DepartmentResponse
			.from(this.departments.update(id, request.name(), request.description(), request.active()));
	}

	@Operation(summary = "Delete an unused department", description = "409 while doctors or invites refer to it.")
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable UUID id) {
		this.departments.delete(id);
	}

	record CreateDepartmentRequest(@NotBlank @Size(max = 100) String name, @Size(max = 500) String description) {
	}

	record UpdateDepartmentRequest(@NotBlank @Size(max = 100) String name, @Size(max = 500) String description,
			@NotNull Boolean active) {
	}

	record DepartmentResponse(UUID id, String name, String description, boolean active) {

		static DepartmentResponse from(Department department) {
			return new DepartmentResponse(department.getId(), department.getName(), department.getDescription(),
					department.isActive());
		}

	}

}
