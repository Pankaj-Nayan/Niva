package com.niva.backend.shared.web;

import org.springframework.http.HttpStatus;

/**
 * Base class for expected business errors. Rendered as RFC 9457 problem details by
 * {@link GlobalExceptionHandler}; the message is shown to the client, so keep it safe.
 */
public abstract class ApiException extends RuntimeException {

	private final HttpStatus status;

	protected ApiException(HttpStatus status, String message) {
		super(message);
		this.status = status;
	}

	public HttpStatus getStatus() {
		return this.status;
	}

}
