package com.niva.backend.receptionist.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** The approved document an answer came from, copied because the document can change later. */
@Embeddable
public record MessageSource(@Column(name = "source_title", length = 150) String title,
		@Column(name = "source_quote", length = 1000) String quote) {
}
