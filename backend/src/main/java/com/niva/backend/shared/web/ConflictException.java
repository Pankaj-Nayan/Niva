package com.niva.backend.shared.web;

import org.springframework.http.HttpStatus;

/** The request is valid but clashes with the current state. */
public class ConflictException extends ApiException {

	public ConflictException(String message) {
		super(HttpStatus.CONFLICT, message);
	}

}
