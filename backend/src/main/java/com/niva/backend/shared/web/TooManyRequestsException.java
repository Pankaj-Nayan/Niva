package com.niva.backend.shared.web;

import org.springframework.http.HttpStatus;

public class TooManyRequestsException extends ApiException {

	public TooManyRequestsException() {
		super(HttpStatus.TOO_MANY_REQUESTS, "Too many requests. Try again later.");
	}

}
