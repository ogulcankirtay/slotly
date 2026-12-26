package com.oglcnkrty.slotly.notify;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import com.oglcnkrty.slotly.config.SlotlyProperties;
import com.oglcnkrty.slotly.ical.IcalWriter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes booking notifications to the outbox table. Callers are inside the transaction that
 * booked, moved or cancelled the appointment, so a message exists if and only if that change
 * committed: no confirmation for a booking that lost the race, no lost cancellation notice.
 *
 * <p>Callers must flush JPA changes first; the details are read back with plain SQL.
 */
@Component
public class NotificationOutbox {

	public enum EventType {
		BOOKING_CONFIRMED, BOOKING_CANCELLED, BOOKING_RESCHEDULED, REMINDER_24H, REMINDER_2H, OWNER_NEW_BOOKING,
		OWNER_CANCELLED, OWNER_RESCHEDULED
	}

	public enum ReminderKind {
		H24, H2
	}

	private final JdbcTemplate jdbc;
	private final SlotlyProperties properties;
	private final Clock clock;

	NotificationOutbox(JdbcTemplate jdbc, SlotlyProperties properties, Clock clock) {
		this.jdbc = jdbc;
		this.properties = properties;
		this.clock = clock;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void bookingConfirmed(long appointmentId, String manageUrl, boolean notifyOwner) {
		AppointmentDetails d = AppointmentDetails.load(jdbc, appointmentId);
		email(d, d.customerEmail(), EventType.BOOKING_CONFIRMED, "Booking confirmed: " + d.serviceName() + " at " + d.businessName(), """
				Hi %s,

				your appointment is confirmed.

				%s
				Service: %s
				With: %s
				%s
				Need to cancel or reschedule? %s

				See you soon,
				%s""".formatted(d.customerName(), d.when(), d.serviceName(), d.staffName(), place(d), manageUrl,
				d.businessName()), true);
		sms(d, EventType.BOOKING_CONFIRMED, "%s: %s confirmed for %s. Manage: %s".formatted(d.businessName(),
				d.serviceName(), d.shortWhen(), manageUrl));
		if (!notifyOwner) {
			return;
		}
		email(d, d.ownerEmail(), EventType.OWNER_NEW_BOOKING, "New booking: " + d.customerName() + ", " + d.shortWhen(), """
				New booking at %s.

				%s
				Service: %s
				Staff: %s
				Customer: %s%s%s%s""".formatted(d.businessName(), d.when(), d.serviceName(), d.staffName(),
				d.customerName(), optional("Phone", d.customerPhone()), optional("E-mail", d.customerEmail()),
				optional("Note", d.note())), false);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void bookingCancelled(long appointmentId, boolean byCustomer) {
		AppointmentDetails d = AppointmentDetails.load(jdbc, appointmentId);
		email(d, d.customerEmail(), EventType.BOOKING_CANCELLED, "Booking cancelled: " + d.serviceName(), """
				Hi %s,

				your appointment on %s (%s with %s) has been cancelled%s.

				%s""".formatted(d.customerName(), d.when(), d.serviceName(), d.staffName(),
				byCustomer ? " as you requested" : " by " + d.businessName(), d.businessName()), false);
		sms(d, EventType.BOOKING_CANCELLED, "%s: your appointment on %s was cancelled.".formatted(d.businessName(),
				d.shortWhen()));
		if (byCustomer) {
			email(d, d.ownerEmail(), EventType.OWNER_CANCELLED, "Cancelled: " + d.customerName() + ", " + d.shortWhen(), """
					%s cancelled their appointment.

					%s
					Service: %s
					Staff: %s""".formatted(d.customerName(), d.when(), d.serviceName(), d.staffName()), false);
		}
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void bookingRescheduled(long appointmentId, Instant previousStart, String manageUrl) {
		AppointmentDetails d = AppointmentDetails.load(jdbc, appointmentId);
		email(d, d.customerEmail(), EventType.BOOKING_RESCHEDULED, "Booking moved: " + d.serviceName() + " at " + d.businessName(), """
				Hi %s,

				your appointment has been moved.

				New time: %s
				Previous time: %s
				Service: %s
				With: %s
				%s
				Manage your booking: %s

				%s""".formatted(d.customerName(), d.when(), d.when(previousStart), d.serviceName(), d.staffName(),
				place(d), manageUrl, d.businessName()), true);
		sms(d, EventType.BOOKING_RESCHEDULED, "%s: your appointment was moved to %s.".formatted(d.businessName(),
				d.shortWhen()));
		email(d, d.ownerEmail(), EventType.OWNER_RESCHEDULED, "Rescheduled: " + d.customerName() + ", " + d.shortWhen(), """
				%s moved their appointment.

				New time: %s
				Previous time: %s
				Service: %s
				Staff: %s""".formatted(d.customerName(), d.when(), d.when(previousStart), d.serviceName(),
				d.staffName()), false);
	}

	/**
	 * Reminders carry no manage link: only a hash of the manage token is stored, so it can
	 * only be sent once, in the confirmation.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void reminder(long appointmentId, ReminderKind kind) {
		AppointmentDetails d = AppointmentDetails.load(jdbc, appointmentId);
		EventType type = kind == ReminderKind.H24 ? EventType.REMINDER_24H : EventType.REMINDER_2H;
		String soon = kind == ReminderKind.H24 ? "tomorrow" : "in two hours";
		email(d, d.customerEmail(), type, "Reminder: " + d.serviceName() + " at " + d.businessName() + " " + soon, """
				Hi %s,

				a reminder of your appointment %s.

				%s
				Service: %s
				With: %s
				%s
				To cancel or reschedule, use the link in your confirmation e-mail.

				%s""".formatted(d.customerName(), soon, d.when(), d.serviceName(), d.staffName(), place(d),
				d.businessName()), false);
		sms(d, type, "Reminder: %s at %s, %s.".formatted(d.serviceName(), d.businessName(), d.shortWhen()));
	}

	private void email(AppointmentDetails d, String to, EventType type, String subject, String body,
			boolean withCalendar) {
		if (to == null || to.isBlank()) {
			return;
		}
		String attachment = withCalendar ? IcalWriter.calendar(d.businessName(),
				List.of(new IcalWriter.Event("appointment-" + d.id() + "@slotly", d.startsAt(), d.endsAt(),
						d.serviceName() + " at " + d.businessName(), "With " + d.staffName(), d.address(), d.version())),
				clock.instant()) : null;
		insert(Channel.EMAIL, to, d.id(), type, subject, body, withCalendar ? "appointment.ics" : null, attachment);
	}

	private void sms(AppointmentDetails d, EventType type, String text) {
		if (!properties.notifications().sms().enabled() || d.customerPhone() == null || d.customerPhone().isBlank()) {
			return;
		}
		insert(Channel.SMS, d.customerPhone(), d.id(), type, null, text, null, null);
	}

	private void insert(Channel channel, String recipient, long appointmentId, EventType type, String subject,
			String body, String attachmentName, String attachment) {
		jdbc.update("""
				INSERT INTO notification_outbox (channel, recipient, appointment_id, event_type, subject, body,
				                                 attachment_name, attachment)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?)""", channel.name(), recipient, appointmentId, type.name(), subject, body,
				attachmentName, attachment);
	}

	private static String place(AppointmentDetails d) {
		StringBuilder text = new StringBuilder();
		if (d.address() != null) {
			text.append("Address: ").append(d.address()).append('\n');
		}
		if (d.businessPhone() != null) {
			text.append("Phone: ").append(d.businessPhone()).append('\n');
		}
		return text.toString();
	}

	private static String optional(String label, String value) {
		return value == null || value.isBlank() ? "" : "\n" + label + ": " + value;
	}
}
