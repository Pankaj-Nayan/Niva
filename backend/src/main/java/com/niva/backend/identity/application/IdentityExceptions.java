package com.niva.backend.identity.application;

import com.niva.backend.shared.web.ApiException;

import org.springframework.http.HttpStatus;

public final class IdentityExceptions {

	private IdentityExceptions() {
	}

	public static class InvalidCredentialsException extends ApiException {

		public InvalidCredentialsException() {
			super(HttpStatus.UNAUTHORIZED, "Invalid email or password");
		}

	}

	public static class InvalidRefreshTokenException extends ApiException {

		public InvalidRefreshTokenException() {
			super(HttpStatus.UNAUTHORIZED, "Invalid or expired refresh token");
		}

	}

	public static class EmailAlreadyRegisteredException extends ApiException {

		public EmailAlreadyRegisteredException() {
			super(HttpStatus.CONFLICT, "An account with this email already exists");
		}

	}

	public static class InvalidPasswordException extends ApiException {

		public InvalidPasswordException(String message) {
			super(HttpStatus.BAD_REQUEST, message);
		}

	}

	public static class InvalidMfaCodeException extends ApiException {

		public InvalidMfaCodeException() {
			super(HttpStatus.BAD_REQUEST, "The code is wrong or was already used");
		}

	}

	public static class MfaExpiredException extends ApiException {

		public MfaExpiredException() {
			super(HttpStatus.UNAUTHORIZED, "The login took too long. Start again with your password.");
		}

	}

	public static class WrongCurrentPasswordException extends ApiException {

		public WrongCurrentPasswordException() {
			super(HttpStatus.BAD_REQUEST, "The current password is wrong");
		}

	}

	public static class TooManyLoginAttemptsException extends ApiException {

		public TooManyLoginAttemptsException() {
			super(HttpStatus.TOO_MANY_REQUESTS, "Too many failed login attempts. Try again later.");
		}

	}

	public static class UserNotFoundException extends ApiException {

		public UserNotFoundException() {
			super(HttpStatus.NOT_FOUND, "User not found");
		}

	}

	public static class HospitalSuspendedException extends ApiException {

		public HospitalSuspendedException() {
			super(HttpStatus.FORBIDDEN, "This hospital is suspended. Contact the platform administrator.");
		}

	}

	public static class InvalidInviteException extends ApiException {

		public InvalidInviteException() {
			super(HttpStatus.BAD_REQUEST, "This invite is invalid, expired or already used");
		}

	}

	public static class InvalidPasswordResetException extends ApiException {

		public InvalidPasswordResetException() {
			super(HttpStatus.BAD_REQUEST, "This link is invalid, expired or already used. Request a new one.");
		}

	}

	public static class TooManyPasswordResetsException extends ApiException {

		public TooManyPasswordResetsException() {
			super(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later.");
		}

	}

	public static class InviteNotFoundException extends ApiException {

		public InviteNotFoundException() {
			super(HttpStatus.NOT_FOUND, "Invite not found");
		}

	}

	public static class InviteNotPendingException extends ApiException {

		public InviteNotPendingException() {
			super(HttpStatus.CONFLICT, "This invite has already been accepted or revoked");
		}

	}

	public static class InviteAlreadyPendingException extends ApiException {

		public InviteAlreadyPendingException() {
			super(HttpStatus.CONFLICT, "An invite for this email is already pending. Resend or revoke it.");
		}

	}

	public static class RoleNotInvitableException extends ApiException {

		public RoleNotInvitableException() {
			super(HttpStatus.FORBIDDEN, "You are not allowed to invite this role");
		}

	}

	public static class StaffNotManageableException extends ApiException {

		public StaffNotManageableException() {
			super(HttpStatus.FORBIDDEN, "This account cannot be managed here");
		}

	}

	public static class TooManyInviteAttemptsException extends ApiException {

		public TooManyInviteAttemptsException() {
			super(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later.");
		}

	}

}
