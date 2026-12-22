package com.niva.backend.shared.web;

import org.springframework.http.HttpStatus;

/** The request is well-formed but breaks a rule Bean Validation can't express. */
public class InvalidRequestException extends ApiException {

	public InvalidRequestException(String message) {
		super(HttpStatus.BAD_REQUEST, message);
	}

}
