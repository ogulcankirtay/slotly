package com.oglcnkrty.slotly;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.oglcnkrty.slotly.notify.ReminderService;
import jakarta.mail.Multipart;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * The whole story through the HTTP API: an owner sets up a salon, a customer books on the
 * public page, gets a confirmation (with calendar file) and reminders, moves and finally
 * cancels the appointment with the manage link.
 */
class BookingFlowIT extends IntegrationTest {

	@Autowired
	ReminderService reminders;

	@Test
	void ownerSetsUpCustomerBooksRemindersAndSelfService() throws Exception {
		Salon salon = salon();
		LocalDate day = inDays(3);
		Instant ten = at(day, "10:00");

		// --- public page
		JsonNode page = get(null, "/api/public/" + salon.slug());
		assertThat(page.get("name").asString()).isEqualTo("Test Salon");
		assertThat(page.get("timezone").asString()).isEqualTo("Europe/Istanbul");
		assertThat(page.get("rules").get("slotStepMinutes").asInt()).isEqualTo(15);
		assertThat(page.get("services").get(0).get("staffIds").get(0).asLong()).isEqualTo(salon.staffId());
		assertThat(page.get("staff").get(0).get("name").asString()).isEqualTo("Ayse");

		// --- availability: 09:00 .. 17:15 every 15 minutes (45 min service must end by 18:00)
		JsonNode slots = availability(salon, day).get("slots");
		assertThat(slots.size()).isEqualTo(34);
		assertThat(slots.get(0).get("localTime").asString()).isEqualTo("09:00");
		assertThat(startTimes(slots)).contains(ten);

		// --- book
		JsonNode booked = json(post(null, "/api/public/" + salon.slug() + "/appointments",
				booking(salon.serviceId(), null, ten, "Mehmet Yilmaz"), HttpStatus.CREATED));
		long appointmentId = booked.get("id").asLong();
		String manageToken = booked.get("manageToken").asString();
		assertThat(booked.get("status").asString()).isEqualTo("CONFIRMED");
		assertThat(booked.get("staff").get("id").asLong()).isEqualTo(salon.staffId());
		assertThat(Instant.parse(booked.get("endsAt").asString())).isEqualTo(ten.plus(Duration.ofMinutes(45)));
		assertThat(booked.get("manageUrl").asString()).endsWith("/manage/" + manageToken);
		assertThat(booked.get("price").decimalValue()).isEqualByComparingTo("450.00");

		// only the hash of the manage token is stored
		String storedHash = jdbc.queryForObject("SELECT manage_token_hash FROM appointments WHERE id = ?", String.class,
				appointmentId);
		assertThat(storedHash).hasSize(64).isNotEqualTo(manageToken);

		// 10:00 is gone, and so is everything whose 45+15 minutes would overlap it
		List<Instant> after = startTimes(availability(salon, day).get("slots"));
		assertThat(after).doesNotContain(at(day, "09:15"), ten, at(day, "10:45"))
			.contains(at(day, "09:00"), at(day, "11:00"));

		// --- confirmation e-mails (customer with .ics, owner) and SMS, delivered by the outbox
		assertThat(outboxEvents(appointmentId)).containsExactlyInAnyOrder("EMAIL:BOOKING_CONFIRMED",
				"SMS:BOOKING_CONFIRMED", "EMAIL:OWNER_NEW_BOOKING");
		awaitAllSent(appointmentId);
		MimeMessage confirmation = mail.sent().stream()
			.filter(m -> subject(m).startsWith("Booking confirmed") && recipient(m).equals("mehmet.yilmaz@customer.test"))
			.findFirst().orElseThrow();
		assertThat(confirmation.getContent()).isInstanceOf(Multipart.class);
		assertThat(attachmentNames((Multipart) confirmation.getContent())).contains("appointment.ics");

		// --- reminders: 24h once, then 2h once, never twice (repeated ticks stand in for
		// several instances running the job; other tests' appointments may be due too)
		assertThat(reminders.sendDueReminders(ten.minus(Duration.ofHours(23)))).isPositive();
		reminders.sendDueReminders(ten.minus(Duration.ofHours(23)));
		reminders.sendDueReminders(ten.minus(Duration.ofHours(22)));
		assertThat(reminderEvents(appointmentId)).containsExactlyInAnyOrder("EMAIL:REMINDER_24H", "SMS:REMINDER_24H");
		assertThat(reminders.sendDueReminders(ten.minus(Duration.ofMinutes(90)))).isPositive();
		reminders.sendDueReminders(ten.minus(Duration.ofMinutes(30)));
		assertThat(reminderEvents(appointmentId)).containsExactlyInAnyOrder("EMAIL:REMINDER_24H", "SMS:REMINDER_24H",
				"EMAIL:REMINDER_2H", "SMS:REMINDER_2H");

		// --- self-service: view, reschedule, cancel
		JsonNode view = get(null, "/api/public/manage/" + manageToken);
		assertThat(view.get("status").asString()).isEqualTo("CONFIRMED");
		assertThat(view.get("canChange").asBoolean()).isTrue();
		assertThat(view.get("business").get("slug").asString()).isEqualTo(salon.slug());

		Instant eleven = at(day, "11:00");
		JsonNode moved = json(post(null, "/api/public/manage/" + manageToken + "/reschedule",
				Map.of("startsAt", eleven.toString()), HttpStatus.OK));
		assertThat(Instant.parse(moved.get("startsAt").asString())).isEqualTo(eleven);
		assertThat(startTimes(availability(salon, day).get("slots"))).contains(ten).doesNotContain(eleven);
		// a moved appointment is owed its reminders again
		assertThat(jdbc.queryForObject("SELECT reminder_24h_sent_at IS NULL FROM appointments WHERE id = ?",
				Boolean.class, appointmentId)).isTrue();

		JsonNode cancelled = json(post(null, "/api/public/manage/" + manageToken + "/cancel", Map.of(), HttpStatus.OK));
		assertThat(cancelled.get("status").asString()).isEqualTo("CANCELLED");
		assertThat(cancelled.get("canChange").asBoolean()).isFalse();
		post(null, "/api/public/manage/" + manageToken + "/cancel", Map.of(), HttpStatus.CONFLICT);
		assertThat(startTimes(availability(salon, day).get("slots"))).contains(eleven);
		assertThat(outboxEvents(appointmentId)).contains("EMAIL:BOOKING_RESCHEDULED", "EMAIL:OWNER_RESCHEDULED",
				"EMAIL:BOOKING_CANCELLED", "SMS:BOOKING_CANCELLED", "EMAIL:OWNER_CANCELLED");

		// --- the owner sees it in the calendar
		JsonNode calendar = get(salon.token(), "/api/businesses/" + salon.businessId() + "/appointments?from=" + day
				+ "&to=" + day);
		assertThat(calendar.size()).isEqualTo(1);
		assertThat(calendar.get(0).get("status").asString()).isEqualTo("CANCELLED");
		assertThat(calendar.get(0).get("customer").get("name").asString()).isEqualTo("Mehmet Yilmaz");
		assertThat(calendar.get(0).get("source").asString()).isEqualTo("ONLINE");

		get(null, "/api/public/manage/not-a-real-token", HttpStatus.NOT_FOUND);
	}

	@Test
	void slotsThatCannotBeBookedAreRejectedServerSide() {
		Salon salon = salon();
		LocalDate day = inDays(3);
		String path = "/api/public/" + salon.slug() + "/appointments";

		// off the 15-minute grid, outside working hours, beyond the horizon, in the past
		post(null, path, booking(salon.serviceId(), null, at(day, "10:05"), "A"), HttpStatus.UNPROCESSABLE_CONTENT);
		post(null, path, booking(salon.serviceId(), null, at(day, "20:00"), "A"), HttpStatus.UNPROCESSABLE_CONTENT);
		post(null, path, booking(salon.serviceId(), null, at(inDays(90), "10:00"), "A"),
				HttpStatus.UNPROCESSABLE_CONTENT);
		post(null, path, booking(salon.serviceId(), null, at(inDays(-1), "10:00"), "A"),
				HttpStatus.UNPROCESSABLE_CONTENT);
		// a staff member who does not perform the service
		long other = json(post(salon.token(), "/api/businesses/" + salon.businessId() + "/staff",
				Map.of("name", "Can"), HttpStatus.CREATED)).get("id").asLong();
		post(null, path, booking(salon.serviceId(), other, at(day, "10:00"), "A"), HttpStatus.BAD_REQUEST);
		// customer without any contact details
		post(null, path, Map.of("serviceId", salon.serviceId(), "startsAt", at(day, "10:00").toString(),
				"customer", Map.of("name", "No Contact")), HttpStatus.BAD_REQUEST);
		// unknown business / service
		post(null, "/api/public/no-such-salon/appointments", booking(salon.serviceId(), null, at(day, "10:00"), "A"),
				HttpStatus.NOT_FOUND);
		post(null, path, booking(999_999, null, at(day, "10:00"), "A"), HttpStatus.NOT_FOUND);
	}

	@Test
	void anyStaffPicksTheLeastBusyFreeMember() {
		Salon salon = salon();
		String base = "/api/businesses/" + salon.businessId();
		long second = json(post(salon.token(), base + "/staff",
				Map.of("name", "Burak", "serviceIds", List.of(salon.serviceId())), HttpStatus.CREATED)).get("id").asLong();
		workEveryDay(salon.token(), salon.businessId(), second, "09:00", "18:00");
		LocalDate day = inDays(4);
		String path = "/api/public/" + salon.slug() + "/appointments";

		JsonNode slot = availability(salon, day).get("slots").get(0);
		assertThat(slot.get("staffIds").size()).isEqualTo(2);

		// both free and idle: lowest id wins; then the other one is less busy
		long first = json(post(null, path, booking(salon.serviceId(), null, at(day, "09:00"), "One"),
				HttpStatus.CREATED)).get("staff").get("id").asLong();
		long next = json(post(null, path, booking(salon.serviceId(), null, at(day, "12:00"), "Two"),
				HttpStatus.CREATED)).get("staff").get("id").asLong();
		assertThat(first).isEqualTo(Math.min(salon.staffId(), second));
		assertThat(next).isNotEqualTo(first);

		// same slot as the first booking: only the other member is still free there
		long third = json(post(null, path, booking(salon.serviceId(), null, at(day, "09:00"), "Three"),
				HttpStatus.CREATED)).get("staff").get("id").asLong();
		assertThat(third).isEqualTo(next);
		post(null, path, booking(salon.serviceId(), null, at(day, "09:00"), "Four"), HttpStatus.CONFLICT);
	}

	@Test
	void customersCannotChangeAppointmentsAfterTheCutoff() {
		// 200 hours cutoff: an appointment three days ahead is already too close
		Salon salon = salon(Map.of("cancellationCutoffHours", 200));
		JsonNode booked = json(post(null, "/api/public/" + salon.slug() + "/appointments",
				booking(salon.serviceId(), null, at(inDays(3), "10:00"), "Late"), HttpStatus.CREATED));
		String token = booked.get("manageToken").asString();

		assertThat(get(null, "/api/public/manage/" + token).get("canChange").asBoolean()).isFalse();
		post(null, "/api/public/manage/" + token + "/cancel", Map.of(), HttpStatus.CONFLICT);
		post(null, "/api/public/manage/" + token + "/reschedule", Map.of("startsAt", at(inDays(3), "12:00").toString()),
				HttpStatus.CONFLICT);
	}

	@Test
	void timeOffRemovesAvailability() {
		Salon salon = salon();
		LocalDate day = inDays(5);
		post(salon.token(), "/api/businesses/" + salon.businessId() + "/staff/" + salon.staffId() + "/time-off",
				Map.of("startDate", day.toString(), "endDate", day.toString(), "startTime", "12:00", "reason", "Dentist"),
				HttpStatus.CREATED);

		List<Instant> starts = startTimes(availability(salon, day).get("slots"));
		assertThat(starts).isNotEmpty().allMatch(s -> s.isBefore(at(day, "12:00")));
	}

	// ---------------------------------------------------------------- helpers

	JsonNode availability(Salon salon, LocalDate day) {
		return get(null, "/api/public/" + salon.slug() + "/availability?serviceId=" + salon.serviceId() + "&date=" + day);
	}

	static List<Instant> startTimes(JsonNode slots) {
		List<Instant> result = new ArrayList<>();
		slots.forEach(s -> result.add(Instant.parse(s.get("startsAt").asString())));
		return result;
	}

	List<String> outboxEvents(long appointmentId) {
		return jdbc.queryForList("SELECT channel || ':' || event_type FROM notification_outbox WHERE appointment_id = ?",
				String.class, appointmentId);
	}

	List<String> reminderEvents(long appointmentId) {
		return outboxEvents(appointmentId).stream().filter(e -> e.contains("REMINDER")).toList();
	}

	void awaitAllSent(long appointmentId) {
		await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(jdbc.queryForList(
				"SELECT status FROM notification_outbox WHERE appointment_id = ?", String.class, appointmentId))
			.isNotEmpty()
			.allMatch("SENT"::equals));
	}

	static String subject(MimeMessage message) {
		try {
			return message.getSubject();
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	static String recipient(MimeMessage message) {
		try {
			return message.getAllRecipients()[0].toString();
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	static List<String> attachmentNames(Multipart multipart) throws Exception {
		List<String> names = new ArrayList<>();
		for (int i = 0; i < multipart.getCount(); i++) {
			var part = multipart.getBodyPart(i);
			if (part.getFileName() != null) {
				names.add(part.getFileName());
			}
			if (part.getContent() instanceof Multipart nested) {
				names.addAll(attachmentNames(nested));
			}
		}
		return names;
	}
}
