package com.niva.backend.notification.application;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

import com.niva.backend.notification.Messenger;
import com.niva.backend.notification.SimulatedReplies;
import com.niva.backend.shared.tenancy.TenantContext;

import org.springframework.stereotype.Component;

/** Keeps the replies of the development senders in memory, per hospital, for the simulator. */
@Component
class SimulatorInbox implements SimulatedReplies {

	private static final int KEPT = 50;

	private final Map<String, Deque<Reply>> replies = new ConcurrentHashMap<>();

	private final boolean enabled;

	private final Clock clock;

	SimulatorInbox(MessagingProperties properties, Clock clock) {
		this.enabled = properties.simulator();
		this.clock = clock;
	}

	void record(Messenger messenger, String address, String text, boolean asksForContact) {
		if (!this.enabled) {
			return;
		}
		Deque<Reply> kept = this.replies.computeIfAbsent(key(TenantContext.requireHospitalId(), messenger, address),
				ignored -> new ConcurrentLinkedDeque<>());
		kept.addLast(new Reply(text, asksForContact, this.clock.instant()));
		while (kept.size() > KEPT) {
			kept.pollFirst();
		}
	}

	@Override
	public boolean isOn() {
		return this.enabled;
	}

	@Override
	public List<Reply> to(Messenger messenger, String address) {
		Deque<Reply> kept = this.replies.get(key(TenantContext.requireHospitalId(), messenger, address));
		return (kept == null) ? List.of() : List.copyOf(new ArrayList<>(kept));
	}

	private static String key(UUID hospitalId, Messenger messenger, String address) {
		return hospitalId + "/" + messenger + "/" + address;
	}

}
