/**
 * AI receptionist: the backend side of the conversational receptionist. The conversation and
 * language model run in the Python {@code ai-services}. This module exposes the restricted "tool"
 * API those services call (look up departments and doctors, check availability, find or register
 * a patient, book or cancel an appointment). It records conversations and every action taken, for
 * audit and human handoff.
 * <p>
 * Staff use it for callers, and patients can use it on the hospital's website after verifying their
 * phone number. A patient's conversation can only touch that patient's own appointments.
 * With the same proof, patients see and change their appointments without the assistant (My Care).
 * <p>
 * Owns: {@code ai_audit_log}, {@code receptionist_sessions},
 * {@code receptionist_messages}, {@code receptionist_settings},
 * {@code receptionist_callbacks}, {@code care_cases}, {@code care_case_events}, {@code care_duty}
 * (all tenant-owned). It never
 * writes other modules' data directly. It goes through their APIs, so all business rules apply.
 */
@ApplicationModule(displayName = "AI Receptionist",
		allowedDependencies = { "shared", "audit", "hospital", "identity", "department", "doctor", "patient",
				"appointment", "knowledge", "notification", "medicine", "blood" })
package com.niva.backend.receptionist;

import org.springframework.modulith.ApplicationModule;
