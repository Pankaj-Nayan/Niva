package com.niva.backend.knowledge.application;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.niva.backend.knowledge.domain.KnowledgeDocument;
import com.niva.backend.knowledge.domain.KnowledgeDocumentRepository;
import com.niva.backend.knowledge.domain.Topic;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class KnowledgeService {

	private static final Logger log = LoggerFactory.getLogger(KnowledgeService.class);

	/** An AI model reads the list of titles for each question. */
	static final int MAX_DOCUMENTS = 100;

	private final KnowledgeDocumentRepository documents;

	private final Clock clock;

	KnowledgeService(KnowledgeDocumentRepository documents, Clock clock) {
		this.documents = documents;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<KnowledgeDocument> list() {
		return this.documents.findAllByOrderByTopicAscTitleAsc();
	}

	@Transactional(readOnly = true)
	public KnowledgeDocument get(UUID id) {
		return this.documents.findOneById(id).orElseThrow(() -> new ResourceNotFoundException("Document"));
	}

	@Transactional
	public KnowledgeDocument create(String title, Topic topic, String content, UUID userId) {
		if (this.documents.count() >= MAX_DOCUMENTS) {
			throw new ConflictException("There are already " + MAX_DOCUMENTS + " documents. Delete or merge some.");
		}
		return save(KnowledgeDocument.create(this.clock.instant()), title, topic, content, userId);
	}

	@Transactional
	public KnowledgeDocument update(UUID id, String title, Topic topic, String content, UUID userId) {
		return save(get(id), title, topic, content, userId);
	}

	@Transactional
	public void delete(UUID id, UUID userId) {
		this.documents.delete(get(id));
		log.info("Document {} deleted by {}", id, userId);
	}

	private KnowledgeDocument save(KnowledgeDocument document, String title, Topic topic, String content,
			UUID userId) {
		document.update(title, topic, content, userId, this.clock.instant());
		try {
			KnowledgeDocument saved = this.documents.saveAndFlush(document);
			log.info("Document {} saved by {}", saved.getId(), userId);
			return saved;
		}
		catch (DataIntegrityViolationException ex) {
			throw new ConflictException("A document with this title already exists");
		}
	}

}
