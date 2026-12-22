package com.niva.backend.notification.domain;

public enum NotificationStatus {

	/** Waiting for its first or next attempt. */
	PENDING,

	SENT,

	/** Gave up after the maximum number of attempts. */
	FAILED,

	/** Not sent on purpose: outdated, or no provider for the channel. */
	SKIPPED

}
