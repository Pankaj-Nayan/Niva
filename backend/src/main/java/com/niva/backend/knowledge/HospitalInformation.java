package com.niva.backend.knowledge;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.knowledge.domain.KnowledgeDocument;
import com.niva.backend.knowledge.domain.KnowledgeDocumentRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Approved texts of the current hospital, for other modules. */
@Service
@Transactional(readOnly = true)
public class HospitalInformation {

	private final KnowledgeDocumentRepository documents;

	HospitalInformation(KnowledgeDocumentRepository documents) {
		this.documents = documents;
	}

	public List<InformationText> all() {
		return this.documents.findAllByOrderByTopicAscTitleAsc().stream().map(HospitalInformation::toText).toList();
	}

	public Optional<InformationText> find(UUID id) {
		return this.documents.findOneById(id).map(HospitalInformation::toText);
	}

	private static InformationText toText(KnowledgeDocument document) {
		return new InformationText(document.getId(), document.getTitle(), document.getTopic().name(),
				document.getContent());
	}

	public record InformationText(UUID id, String title, String topic, String content) {
	}

}
