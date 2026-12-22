package com.niva.backend.appointment;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.niva.backend.appointment.domain.Appointment;
import com.niva.backend.appointment.domain.AppointmentRepository;
import com.niva.backend.appointment.domain.QueueToken;
import com.niva.backend.appointment.domain.QueueTokenRepository;
import com.niva.backend.audit.AccessAction;
import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.doctor.DoctorDirectory;
import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.ResourceNotFoundException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Today's queue of each doctor. Every appointment of the day has a number, given out in the order
 * of the appointments the first time somebody looks at the queue; later bookings get the next one.
 * Patients are called by the time of their appointment, not by number, so booking late in the
 * morning for a gap at noon doesn't mean waiting until the evening.
 */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class DayQueue {

	private final AppointmentRepository appointments;

	private final QueueTokenRepository tokens;

	private final DoctorDirectory doctors;

	private final HospitalDirectory hospitals;

	private final AccessTrail trail;

	private final Clock clock;

	DayQueue(AppointmentRepository appointments, QueueTokenRepository tokens, DoctorDirectory doctors,
			HospitalDirectory hospitals, AccessTrail trail, Clock clock) {
		this.appointments = appointments;
		this.tokens = tokens;
		this.doctors = doctors;
		this.hospitals = hospitals;
		this.trail = trail;
		this.clock = clock;
	}

	/**
	 * In the order of the appointments, without cancelled ones and patients who did not come.
	 * @param doctorId null for all doctors
	 */
	public List<QueueTicket> today(UUID doctorId) {
		LocalDate day = day();
		List<Appointment> expected = expected(doctorId, day);
		Map<UUID, QueueToken> byAppointment = byAppointment((doctorId != null)
				? this.tokens.findByDoctorIdAndDay(doctorId, day) : this.tokens.findByDay(day));
		// Always in the same order, so two callers can't wait for each other's lock.
		expected.stream()
			.filter(appointment -> !byAppointment.containsKey(appointment.getId()))
			.map(Appointment::getDoctorId)
			.distinct()
			.sorted()
			.forEach(id -> byAppointment.putAll(byAppointment(handOut(id, day))));

		Map<UUID, Integer> waiting = new HashMap<>();
		List<QueueTicket> tickets = new ArrayList<>();
		for (Appointment appointment : expected) {
			QueueToken token = byAppointment.get(appointment.getId());
			if (token == null) {
				continue; // moved or cancelled a moment ago
			}
			QueueStatus status = status(appointment, token);
			int ahead = 0;
			if (status == QueueStatus.WAITING) {
				ahead = waiting.merge(appointment.getDoctorId(), 1, Integer::sum) - 1;
			}
			tickets.add(new QueueTicket(appointment.getId(), appointment.getDoctorId(), token.getNumber(), status, ahead,
					token.getCalledAt()));
		}
		return tickets;
	}

	/** Calls the waiting patient with the earliest appointment. Two clicks at once call two different patients. */
	public QueueTicket callNext(UUID doctorId, UUID userId) {
		lock(doctorId);
		QueueTicket next = today(doctorId).stream()
			.filter(ticket -> ticket.status() == QueueStatus.WAITING)
			.findFirst()
			.orElseThrow(() -> new ConflictException("Nobody is waiting"));
		return call(next.appointmentId(), userId);
	}

	/** Calling again is allowed, for a patient who didn't hear it. */
	public QueueTicket call(UUID appointmentId, UUID userId) {
		Appointment appointment = this.appointments.findOneById(appointmentId)
			.orElseThrow(() -> new ResourceNotFoundException("Appointment"));
		lock(appointment.getDoctorId());
		if (appointment.getStatus() != AppointmentStatus.BOOKED) {
			throw new ConflictException("Only a patient with a booked appointment can be called");
		}
		QueueTicket ticket = today(appointment.getDoctorId()).stream()
			.filter(candidate -> candidate.appointmentId().equals(appointmentId))
			.findFirst()
			.orElseThrow(() -> new ConflictException("The appointment is not today"));
		QueueToken token = this.tokens.findByAppointmentId(appointmentId).orElseThrow();
		token.call(userId, this.clock.instant());
		this.trail.changed(AccessAction.CALLED, AccessedRecord.appointment(appointmentId, appointment.getPatientId()));
		return new QueueTicket(appointmentId, ticket.doctorId(), ticket.number(), QueueStatus.CALLED, 0,
				token.getCalledAt());
	}

	private List<QueueToken> handOut(UUID doctorId, LocalDate day) {
		lock(doctorId);
		// Read again: somebody else may have done it while this call waited.
		List<QueueToken> existing = this.tokens.findByDoctorIdAndDay(doctorId, day);
		Map<UUID, QueueToken> byAppointment = byAppointment(existing);
		int number = existing.stream().mapToInt(QueueToken::getNumber).max().orElse(0);
		List<QueueToken> added = new ArrayList<>();
		for (Appointment appointment : expected(doctorId, day)) {
			if (!byAppointment.containsKey(appointment.getId())) {
				added.add(QueueToken.of(appointment, day, ++number));
			}
		}
		existing.addAll(this.tokens.saveAllAndFlush(added));
		return existing;
	}

	private List<Appointment> expected(UUID doctorId, LocalDate day) {
		ZoneId zone = this.hospitals.current().timeZone();
		Instant from = day.atStartOfDay(zone).toInstant();
		Instant to = day.plusDays(1).atStartOfDay(zone).toInstant();
		return this.appointments.search(from, to, doctorId, null, null)
			.stream()
			.filter(appointment -> appointment.getStatus() == AppointmentStatus.BOOKED
					|| appointment.getStatus() == AppointmentStatus.COMPLETED)
			.toList();
	}

	private void lock(UUID doctorId) {
		this.doctors.lockForBooking(doctorId).orElseThrow(() -> new ResourceNotFoundException("Doctor"));
	}

	private LocalDate day() {
		return LocalDate.ofInstant(this.clock.instant(), this.hospitals.current().timeZone());
	}

	private static QueueStatus status(Appointment appointment, QueueToken token) {
		if (appointment.getStatus() == AppointmentStatus.COMPLETED) {
			return QueueStatus.DONE;
		}
		return (token.getCalledAt() != null) ? QueueStatus.CALLED : QueueStatus.WAITING;
	}

	private static Map<UUID, QueueToken> byAppointment(List<QueueToken> tokens) {
		Map<UUID, QueueToken> result = new HashMap<>();
		tokens.forEach(token -> result.put(token.getAppointmentId(), token));
		return result;
	}

}
