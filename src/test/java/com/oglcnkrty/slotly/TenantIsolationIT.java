package com.oglcnkrty.slotly;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Two owners on the same instance must never see or touch each other's data. Foreign ids
 * answer 404 (not 403), so they cannot even be confirmed to exist.
 */
class TenantIsolationIT extends IntegrationTest {

	@Test
	void ownersCannotReachEachOthersBusinesses() {
		Salon alice = salon();
		Salon bob = salon();
		long aliceAppointment = json(post(null, "/api/public/" + alice.slug() + "/appointments",
				booking(alice.serviceId(), null, at(inDays(3), "10:00"), "Alice Customer"), HttpStatus.CREATED))
			.get("id").asLong();
		String foreign = "/api/businesses/" + alice.businessId();
		String date = inDays(3).toString();

		// bob's list contains only his own business
		JsonNode bobsBusinesses = get(bob.token(), "/api/businesses");
		assertThat(bobsBusinesses.size()).isEqualTo(1);
		assertThat(bobsBusinesses.get(0).get("id").asLong()).isEqualTo(bob.businessId());

		// reads
		get(bob.token(), foreign, HttpStatus.NOT_FOUND);
		get(bob.token(), foreign + "/services", HttpStatus.NOT_FOUND);
		get(bob.token(), foreign + "/staff", HttpStatus.NOT_FOUND);
		get(bob.token(), foreign + "/staff/" + alice.staffId(), HttpStatus.NOT_FOUND);
		get(bob.token(), foreign + "/appointments?from=" + date + "&to=" + date, HttpStatus.NOT_FOUND);
		get(bob.token(), foreign + "/appointments/" + aliceAppointment, HttpStatus.NOT_FOUND);
		get(bob.token(), foreign + "/stats?from=" + date + "&to=" + date, HttpStatus.NOT_FOUND);

		// writes
		put(bob.token(), foreign, Map.of("name", "Hijacked", "slug", alice.slug(), "timezone", "UTC"),
				HttpStatus.NOT_FOUND);
		post(bob.token(), foreign + "/staff", Map.of("name", "Intruder"), HttpStatus.NOT_FOUND);
		patch(bob.token(), foreign + "/appointments/" + aliceAppointment + "/status", Map.of("status", "CANCELLED"),
				HttpStatus.NOT_FOUND);

		// foreign child ids under bob's own business are just as invisible
		String own = "/api/businesses/" + bob.businessId();
		get(bob.token(), own + "/appointments/" + aliceAppointment, HttpStatus.NOT_FOUND);
		get(bob.token(), own + "/services/" + alice.serviceId(), HttpStatus.NOT_FOUND);
		patch(bob.token(), own + "/appointments/" + aliceAppointment + "/status", Map.of("status", "CANCELLED"),
				HttpStatus.NOT_FOUND);
		put(bob.token(), own + "/staff/" + alice.staffId() + "/working-hours", Map.of("hours", List.of()),
				HttpStatus.NOT_FOUND);
		// and cannot be attached to bob's services
		post(bob.token(), own + "/services", Map.of("name", "Steal", "durationMinutes", 30, "price", "1.00",
				"staffIds", List.of(alice.staffId())), HttpStatus.BAD_REQUEST);
		// nor booked through bob's public page
		post(null, "/api/public/" + bob.slug() + "/appointments",
				booking(alice.serviceId(), null, at(inDays(3), "11:00"), "Cross"), HttpStatus.NOT_FOUND);

		// alice's appointment is untouched
		JsonNode mine = get(alice.token(), foreign + "/appointments/" + aliceAppointment);
		assertThat(mine.get("status").asString()).isEqualTo("CONFIRMED");
	}

	@Test
	void adminEndpointsRequireAToken() {
		get(null, "/api/businesses", HttpStatus.UNAUTHORIZED);
		get(null, "/api/me", HttpStatus.UNAUTHORIZED);
		get("not-a-jwt", "/api/businesses", HttpStatus.UNAUTHORIZED);
	}

	@Test
	void slugsAreUniqueAndValidated() {
		Salon salon = salon();
		String token = register();
		post(token, "/api/businesses", Map.of("name", "Copy", "slug", salon.slug(), "timezone", "Europe/Istanbul"),
				HttpStatus.CONFLICT);
		post(token, "/api/businesses", Map.of("name", "Bad", "slug", "Not A Slug", "timezone", "Europe/Istanbul"),
				HttpStatus.BAD_REQUEST);
		post(token, "/api/businesses", Map.of("name", "Reserved", "slug", "manage", "timezone", "Europe/Istanbul"),
				HttpStatus.BAD_REQUEST);
		post(token, "/api/businesses", Map.of("name", "Zone", "slug", "zone-" + shortId(), "timezone", "Mars/Olympus"),
				HttpStatus.BAD_REQUEST);
		post(token, "/api/businesses", Map.of("name", "Offset", "slug", "offset-" + shortId(), "timezone", "+03:00"),
				HttpStatus.BAD_REQUEST);

		// one user may own several businesses
		post(token, "/api/businesses", Map.of("name", "Second", "slug", "second-" + shortId(), "timezone", "Europe/Berlin"),
				HttpStatus.CREATED);
		JsonNode created = json(post(token, "/api/businesses",
				Map.of("name", "Third", "slug", "third-" + shortId(), "timezone", "Europe/Berlin"), HttpStatus.CREATED));
		assertThat(created.get("slotStepMinutes").asInt()).isEqualTo(15);
		assertThat(created.get("minNoticeMinutes").asInt()).isEqualTo(120);
		assertThat(created.get("maxDaysAhead").asInt()).isEqualTo(60);
		assertThat(created.get("cancellationCutoffHours").asInt()).isEqualTo(12);
		assertThat(get(token, "/api/businesses").size()).isEqualTo(2);
	}
}
