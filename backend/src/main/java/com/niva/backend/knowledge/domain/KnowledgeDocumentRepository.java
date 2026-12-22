package com.niva.backend.knowledge.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface KnowledgeDocumentRepository extends JpaRepository<KnowledgeDocument, UUID> {

	Optional<KnowledgeDocument> findOneById(UUID id);

	List<KnowledgeDocument> findAllByOrderByTopicAscTitleAsc();

}
