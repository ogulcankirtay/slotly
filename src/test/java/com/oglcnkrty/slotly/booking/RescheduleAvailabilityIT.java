package com.oglcnkrty.slotly.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.oglcnkrty.slotly.IntegrationTest;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Moving an appointment by a few minutes must be possible: the appointment being moved
 * must not block the times around itself.
 */
class RescheduleAvailabilityIT extends IntegrationTest {

	@Test
	void ownAppointmentDoesNotHideNearbyTimesWhenRescheduling() {
		Salon salon = salon();
		LocalDate day = inDays(5);
		JsonNode booked = json(post(null, "/api/public/" + salon.slug() + "/appointments",
				booking(salon.serviceId(), salon.staffId(), at(day, "10:00"), "Mover"), HttpStatus.CREATED));
		String token = booked.get("manageToken").asString();

		// 10:30 overlaps the booked 10:00-11:00 block, so a new customer cannot take it...
		JsonNode publicSlots = get(null, "/api/public/" + salon.slug() + "/availability?serviceId=" + salon.serviceId()
				+ "&staffId=" + salon.staffId() + "&date=" + day);
		assertThat(localTimes(publicSlots)).doesNotContain("10:00", "10:30");

		// ...but the owner of that appointment can move it there
		JsonNode manageSlots = get(null, "/api/public/manage/" + token + "/availability?date=" + day);
		assertThat(localTimes(manageSlots)).contains("10:00", "10:30");

		JsonNode moved = json(post(null, "/api/public/manage/" + token + "/reschedule",
				java.util.Map.of("startsAt", at(day, "10:30").toString()), HttpStatus.OK));
		assertThat(moved.get("startsAt").asString()).isEqualTo(at(day, "10:30").toString());
	}

	private static List<String> localTimes(JsonNode daySlots) {
		List<String> times = new ArrayList<>();
		daySlots.get("slots").forEach(s -> times.add(s.get("localTime").asString()));
		return times;
	}
}
