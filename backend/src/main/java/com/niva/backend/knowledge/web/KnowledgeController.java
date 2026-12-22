package com.niva.backend.knowledge.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.niva.backend.knowledge.application.KnowledgeService;
import com.niva.backend.knowledge.domain.KnowledgeDocument;
import com.niva.backend.knowledge.domain.Topic;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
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
@RequestMapping("/api/v1/information")
@PreAuthorize(Access.HOSPITAL_ADMIN)
@Tag(name = "Hospital information", description = "Approved texts, such as timings, visiting rules and fees. The AI "
		+ "receptionist answers questions about the hospital only from them and names its source. Front desk staff can "
		+ "read; hospital admins manage.")
class KnowledgeController {

	private final KnowledgeService documents;

	KnowledgeController(KnowledgeService documents) {
		this.documents = documents;
	}

	@Operation(summary = "List documents", description = "Without their text.")
	@GetMapping
	@PreAuthorize(Access.FRONT_DESK)
	List<DocumentSummary> list() {
		return this.documents.list().stream().map(DocumentSummary::from).toList();
	}

	@Operation(summary = "Get a document")
	@GetMapping("/{id}")
	@PreAuthorize(Access.FRONT_DESK)
	DocumentResponse get(@PathVariable UUID id) {
		return DocumentResponse.from(this.documents.get(id));
	}

	@Operation(summary = "Add a document", description = "It can be used in answers at once. At most 100 per hospital.")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	DocumentResponse create(@Valid @RequestBody DocumentRequest request, @AuthenticationPrincipal Jwt jwt) {
		return DocumentResponse.from(this.documents.create(request.title(), request.topic(), request.content(),
				CurrentUser.from(jwt).id()));
	}

	@Operation(summary = "Change a document")
	@PutMapping("/{id}")
	DocumentResponse update(@PathVariable UUID id, @Valid @RequestBody DocumentRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return DocumentResponse.from(this.documents.update(id, request.title(), request.topic(), request.content(),
				CurrentUser.from(jwt).id()));
	}

	@Operation(summary = "Delete a document")
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		this.documents.delete(id, CurrentUser.from(jwt).id());
	}

	record DocumentRequest(@Schema(description = "Patients see it as the source",
			example = "Visiting hours") @NotBlank @Size(max = 150) String title, @NotNull Topic topic,
			@Schema(description = "Plain text. No personal data") @NotBlank @Size(
					max = KnowledgeDocument.MAX_LENGTH) String content) {
	}

	record DocumentSummary(UUID id, String title, Topic topic, Instant updatedAt) {

		static DocumentSummary from(KnowledgeDocument document) {
			return new DocumentSummary(document.getId(), document.getTitle(), document.getTopic(),
					document.getUpdatedAt());
		}

	}

	record DocumentResponse(UUID id, String title, Topic topic, String content, Instant updatedAt) {

		static DocumentResponse from(KnowledgeDocument document) {
			return new DocumentResponse(document.getId(), document.getTitle(), document.getTopic(),
					document.getContent(), document.getUpdatedAt());
		}

	}

}
