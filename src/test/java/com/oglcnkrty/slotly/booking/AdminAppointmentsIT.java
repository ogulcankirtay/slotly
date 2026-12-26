package com.oglcnkrty.slotly.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import com.oglcnkrty.slotly.IntegrationTest;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

class AdminAppointmentsIT extends IntegrationTest {

	Map<String, Object> walkIn(Salon salon, Instant startsAt, String name) {
		Map<String, Object> body = new HashMap<>();
		body.put("serviceId", salon.serviceId());
		body.put("staffId", salon.staffId());
		body.put("startsAt", startsAt.toString());
		body.put("customer", Map.of("name", name));
		body.put("internalNote", "Walk-in");
		return body;
	}

	@Test
	void staffMayBookInsideTheMinimumNoticeButNotOverAnotherAppointment() {
		// customers need 30 days' notice here, the front desk does not
		Salon salon = salon(Map.of("minNoticeMinutes", 43_200));
		Instant slot = at(inDays(3), "10:00");
		String admin = "/api/businesses/" + salon.businessId() + "/appointments";

		post(null, "/api/public/" + salon.slug() + "/appointments", booking(salon.serviceId(), null, slot, "Online"),
				HttpStatus.UNPROCESSABLE_CONTENT);
		JsonNode created = json(post(salon.token(), admin, walkIn(salon, slot, "Walk In"), HttpStatus.CREATED));
		assertThat(created.get("source").asString()).isEqualTo("ADMIN");
		assertThat(created.get("internalNote").asString()).isEqualTo("Walk-in");
		assertThat(created.get("staff").get("name").asString()).isEqualTo("Ayse");

		// the constraint still applies to staff bookings
		post(salon.token(), admin, walkIn(salon, at(inDays(3), "10:30"), "Overlap"), HttpStatus.CONFLICT);
		// admin availability ignores the notice period, the public one does not
		String query = "?serviceId=" + salon.serviceId() + "&date=" + inDays(3);
		assertThat(get(salon.token(), "/api/businesses/" + salon.businessId() + "/availability" + query).get("slots").size())
			.isPositive();
		assertThat(get(null, "/api/public/" + salon.slug() + "/availability" + query).get("slots").size()).isZero();
	}

	@Test
	void statusChangesNotesAndDashboard() {
		Salon salon = salon();
		LocalDate day = inDays(10);
		String admin = "/api/businesses/" + salon.businessId() + "/appointments";
		long confirmed = json(post(salon.token(), admin, walkIn(salon, at(day, "10:00"), "A"), HttpStatus.CREATED)).get("id").asLong();
		long completed = json(post(salon.token(), admin, walkIn(salon, at(day, "11:00"), "B"), HttpStatus.CREATED)).get("id").asLong();
		long noShow = json(post(salon.token(), admin, walkIn(salon, at(day, "12:00"), "C"), HttpStatus.CREATED)).get("id").asLong();
		long cancelled = json(post(salon.token(), admin, walkIn(salon, at(day, "13:00"), "D"), HttpStatus.CREATED)).get("id").asLong();

		patch(salon.token(), admin + "/" + completed + "/status", Map.of("status", "COMPLETED"), HttpStatus.OK);
		patch(salon.token(), admin + "/" + noShow + "/status", Map.of("status", "NO_SHOW"), HttpStatus.OK);
		JsonNode c = json(patch(salon.token(), admin + "/" + cancelled + "/status", Map.of("status", "CANCELLED"),
				HttpStatus.OK));
		assertThat(c.get("cancelledAt").isNull()).isFalse();
		// final states stay final
		patch(salon.token(), admin + "/" + completed + "/status", Map.of("status", "CANCELLED"), HttpStatus.CONFLICT);
		patch(salon.token(), admin + "/" + confirmed + "/status", Map.of("status", "CONFIRMED"), HttpStatus.CONFLICT);

		JsonNode noted = json(put(salon.token(), admin + "/" + confirmed + "/internal-note",
				Map.of("internalNote", "Prefers scissors"), HttpStatus.OK));
		assertThat(noted.get("internalNote").asString()).isEqualTo("Prefers scissors");

		// the cancelled slot is free again
		post(salon.token(), admin, walkIn(salon, at(day, "13:00"), "E"), HttpStatus.CREATED);
		patch(salon.token(), admin + "/" + json(get(salon.token(), admin + "?from=" + day + "&to=" + day, HttpStatus.OK))
			.get(4).get("id").asLong() + "/status", Map.of("status", "CANCELLED"), HttpStatus.OK);

		JsonNode list = get(salon.token(), admin + "?from=" + day + "&to=" + day + "&staffId=" + salon.staffId());
		assertThat(list.size()).isEqualTo(5);
		assertThat(get(salon.token(), admin + "?from=" + day + "&to=" + day + "&staffId=999999").size()).isZero();

		JsonNode stats = get(salon.token(), "/api/businesses/" + salon.businessId() + "/stats?from=" + day + "&to=" + day);
		assertThat(stats.get("bookings").asLong()).isEqualTo(5);
		assertThat(stats.get("confirmed").asLong()).isEqualTo(1);
		assertThat(stats.get("completed").asLong()).isEqualTo(1);
		assertThat(stats.get("noShows").asLong()).isEqualTo(1);
		assertThat(stats.get("cancellations").asLong()).isEqualTo(2);
		assertThat(stats.get("noShowRate").asDouble()).isEqualTo(0.5);
		assertThat(stats.get("cancellationRate").asDouble()).isEqualTo(0.4);
		// completed + upcoming confirmed
		assertThat(stats.get("estimatedRevenue").get(0).get("currency").asString()).isEqualTo("TRY");
		assertThat(stats.get("estimatedRevenue").get(0).get("amount").decimalValue()).isEqualByComparingTo("900.00");
		assertThat(stats.get("busiestWeekday").asString()).isEqualTo(day.getDayOfWeek().name());
		assertThat(stats.get("busiestHour").asInt()).isEqualTo(10);
		assertThat(stats.get("bookingsByHour").get(12).asLong()).isEqualTo(1);
		assertThat(stats.get("bookingsByHour").get(13).asLong()).isZero();
		// 3 x 45 booked minutes of 9 working hours
		JsonNode staff = stats.get("staff").get(0);
		assertThat(staff.get("bookedMinutes").asLong()).isEqualTo(135);
		assertThat(staff.get("workingMinutes").asLong()).isEqualTo(540);
		assertThat(staff.get("utilizationPercent").asDouble()).isEqualTo(25.0);
	}
}
