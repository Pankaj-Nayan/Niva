package com.niva.backend.shared.web;

import org.springframework.http.HttpStatus;

/** A service this one depends on can't answer right now. */
public class ServiceUnavailableException extends ApiException {

	public ServiceUnavailableException(String message) {
		super(HttpStatus.SERVICE_UNAVAILABLE, message);
	}

}
