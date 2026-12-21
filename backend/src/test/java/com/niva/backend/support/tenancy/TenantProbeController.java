package com.niva.backend.support.tenancy;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Test-only endpoints exercising tenant isolation and method security end to end. */
@RestController
@RequestMapping("/api/test/tenant-probes")
class TenantProbeController {

	private final TenantProbeRepository probes;

	TenantProbeController(TenantProbeRepository probes) {
		this.probes = probes;
	}

	@PostMapping
	@Transactional
	String create(@RequestBody String label) {
		// @TenantId is stamped by Hibernate at insert time, i.e. on flush.
		return this.probes.saveAndFlush(new TenantProbe(label)).getHospitalId().toString();
	}

	@GetMapping
	@Transactional(readOnly = true)
	List<String> labels() {
		return this.probes.findAll().stream().map(TenantProbe::getLabel).sorted().toList();
	}

	@GetMapping("/admin-only")
	@PreAuthorize("hasRole('HOSPITAL_ADMIN')")
	String adminOnly() {
		return "ok";
	}

}
