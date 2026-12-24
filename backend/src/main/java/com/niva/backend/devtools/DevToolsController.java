package com.niva.backend.devtools;

import java.util.List;

import com.niva.backend.devtools.OutsideServices.Mode;
import com.niva.backend.devtools.OutsideServices.ServiceStatus;
import com.niva.backend.shared.security.Access;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dev-tools")
@PreAuthorize(Access.HOSPITAL_ADMIN)
@Tag(name = "Developer tools")
class DevToolsController {

	private final OutsideServices services;

	DevToolsController(OutsideServices services) {
		this.services = services;
	}

	@Operation(summary = "Which outside services are real, simulated or off",
			description = "Asks the AI services for their health, at most a few seconds each.")
	@GetMapping("/services")
	DevToolsResponse services() {
		return new DevToolsResponse(this.services.statuses().stream().map(ServiceResponse::from).toList(),
				this.services.simulators(), this.services.apiDocs());
	}

	record DevToolsResponse(List<ServiceResponse> services,
			@Schema(description = "Admins can write as a patient on WhatsApp and Telegram") boolean simulators,
			@Schema(description = "The API description is served at /v3/api-docs") boolean apiDocs) {
	}

	record ServiceResponse(String name, String purpose, Mode mode,
			@Schema(description = "Names of environment variables to set; never their values") List<String> missingSettings,
			String detail) {

		static ServiceResponse from(ServiceStatus status) {
			return new ServiceResponse(status.name(), status.purpose(), status.mode(), status.missingSettings(),
					status.detail());
		}

	}

}
