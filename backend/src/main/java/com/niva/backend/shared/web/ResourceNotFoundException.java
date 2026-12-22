package com.niva.backend.shared.web;

import org.springframework.http.HttpStatus;

/** A resource does not exist, or belongs to another hospital, which looks the same. */
public class ResourceNotFoundException extends ApiException {

	public ResourceNotFoundException(String resource) {
		super(HttpStatus.NOT_FOUND, resource + " not found");
	}

}
