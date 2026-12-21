package com.niva.backend.shared.tenancy;

import com.niva.backend.shared.web.ApiException;

import org.springframework.http.HttpStatus;

/** Thrown when tenant-scoped work is attempted without a hospital in the current context. */
public class MissingTenantException extends ApiException {

	public MissingTenantException() {
		super(HttpStatus.FORBIDDEN, "This operation requires a hospital context");
	}

}
