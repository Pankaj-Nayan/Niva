package com.niva.backend.receptionist.application;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.niva.backend.receptionist.domain.Callback;
import com.niva.backend.receptionist.domain.CallbackRepository;
import com.niva.backend.receptionist.domain.CallbackStatus;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.receptionist.domain.ReceptionistSettings;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.ResourceNotFoundException;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Questions without an approved answer: tasks for staff to call back. */
@Service
public class Callbacks {

	private static final int MAX_OPEN_PER_CONVERSATION = 5;

	private final CallbackRepository callbacks;

	private final Clock clock;

	Callbacks(CallbackRepository callbacks, Clock clock) {
		this.callbacks = callbacks;
		this.clock = clock;
	}

	/** Asking the same again in a conversation doesn't add another task. */
	@Transactional
	public Callback request(ReceptionistSession session, String question) {
		List<Callback> open = this.callbacks.findBySessionIdAndStatus(session.getId(), CallbackStatus.OPEN);
		return open.stream()
			.filter(callback -> callback.getQuestion().equalsIgnoreCase(question.strip()))
			.findFirst()
			.orElseGet(() -> {
				if (open.size() >= MAX_OPEN_PER_CONVERSATION) {
					throw new ConflictException("Staff already have several questions of this caller");
				}
				return this.callbacks.save(Callback.open(session, question.strip(), this.clock.instant()));
			});
	}

	/** Open ones oldest first, closed ones latest first. */
	@Transactional(readOnly = true)
	public Page<Callback> list(CallbackStatus status, int page, int size) {
		Sort sort = (status == CallbackStatus.OPEN) ? Sort.by("createdAt", "id")
				: Sort.by("closedAt", "id").descending();
		return this.callbacks.findByStatus(status, PageRequest.of(page, size, sort));
	}

	@Transactional(readOnly = true)
	public Callback get(UUID id) {
		return this.callbacks.findOneById(id).orElseThrow(() -> new ResourceNotFoundException("Callback"));
	}

	@Transactional
	public Callback close(UUID id, UUID userId) {
		Callback callback = this.callbacks.findOneById(id)
			.orElseThrow(() -> new ResourceNotFoundException("Callback"));
		callback.close(userId, this.clock.instant());
		return callback;
	}

	@Scheduled(cron = "${niva.receptionist.cleanup-cron:0 15 3 * * *}", zone = "UTC")
	@Transactional
	public int purgeClosed() {
		return this.callbacks.deleteExpired(ReceptionistSettings.DEFAULT_RETENTION_DAYS, this.clock.instant());
	}

}
