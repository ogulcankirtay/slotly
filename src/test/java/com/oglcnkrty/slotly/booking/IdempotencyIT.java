package com.oglcnkrty.slotly.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.oglcnkrty.slotly.IntegrationTest;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

class IdempotencyIT extends IntegrationTest {

	MvcTestResult book(String slug, Map<String, Object> body, String key) {
		return mvc.post().uri("/api/public/" + slug + "/appointments")
			.contentType(MediaType.APPLICATION_JSON)
			.header("Idempotency-Key", key)
			.content(JSON.writeValueAsString(body))
			.exchange();
	}

	@Test
	void retryingWithTheSameKeyReturnsTheOriginalBooking() {
		Salon salon = salon();
		Map<String, Object> body = booking(salon.serviceId(), null, at(inDays(7), "10:00"), "Retry Customer");
		String key = UUID.randomUUID().toString();

		MvcTestResult first = book(salon.slug(), body, key);
		MvcTestResult second = book(salon.slug(), body, key);

		assertThat(first).hasStatus(HttpStatus.CREATED);
		assertThat(second).hasStatus(HttpStatus.CREATED);
		assertThat(first.getResponse().getHeader("Idempotent-Replayed")).isEqualTo("false");
		assertThat(second.getResponse().getHeader("Idempotent-Replayed")).isEqualTo("true");
		JsonNode original = json(first);
		JsonNode replayed = json(second);
		assertThat(replayed.get("id").asLong()).isEqualTo(original.get("id").asLong());
		assertThat(replayed.get("manageToken").asString()).isEqualTo(original.get("manageToken").asString());
		assertThat(Instant.parse(replayed.get("startsAt").asString()))
			.isEqualTo(Instant.parse(original.get("startsAt").asString()));

		assertThat(jdbc.queryForObject("SELECT count(*) FROM appointments WHERE business_id = ?", Integer.class,
				salon.businessId())).isEqualTo(1);
		// the stored response is encrypted: the manage token is not readable from the table
		String stored = jdbc.queryForObject("SELECT string_agg(response_body, '') FROM idempotency_keys", String.class);
		assertThat(stored).doesNotContain(original.get("manageToken").asString());
	}

	@Test
	void reusingAKeyForADifferentRequestIsRejected() {
		Salon salon = salon();
		String key = UUID.randomUUID().toString();
		assertThat(book(salon.slug(), booking(salon.serviceId(), null, at(inDays(7), "11:00"), "One"), key))
			.hasStatus(HttpStatus.CREATED);

		MvcTestResult reused = book(salon.slug(), booking(salon.serviceId(), null, at(inDays(7), "12:00"), "One"), key);

		assertThat(reused).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM appointments WHERE business_id = ?", Integer.class,
				salon.businessId())).isEqualTo(1);
	}

	@Test
	void aFailedAttemptDoesNotBurnTheKey() {
		Salon salon = salon();
		Instant slot = at(inDays(7), "13:00");
		// someone else takes the slot first
		post(null, "/api/public/" + salon.slug() + "/appointments", booking(salon.serviceId(), null, slot, "Fast"),
				HttpStatus.CREATED);
		String key = UUID.randomUUID().toString();
		Map<String, Object> body = booking(salon.serviceId(), null, slot, "Slow");

		assertThat(book(salon.slug(), body, key)).hasStatus(HttpStatus.CONFLICT);
		// nothing was stored for the key, so the same key still fails for the real reason
		assertThat(book(salon.slug(), body, key)).hasStatus(HttpStatus.CONFLICT);
		// and can be used once the customer picks another time
		assertThat(book(salon.slug(), booking(salon.serviceId(), null, at(inDays(7), "15:00"), "Slow"), key))
			.hasStatus(HttpStatus.CREATED);
	}

	@Test
	void withoutAKeyEveryRequestIsNew() {
		Salon salon = salon();
		String path = "/api/public/" + salon.slug() + "/appointments";
		post(null, path, booking(salon.serviceId(), null, at(inDays(8), "10:00"), "A"), HttpStatus.CREATED);
		post(null, path, booking(salon.serviceId(), null, at(inDays(8), "10:00"), "A"), HttpStatus.CONFLICT);
	}

	@Test
	void keysAreScopedPerBusiness() {
		Salon one = salon();
		Salon two = salon();
		String key = UUID.randomUUID().toString();

		long first = json(book(one.slug(), booking(one.serviceId(), null, at(inDays(7), "10:00"), "X"), key)).get("id").asLong();
		long second = json(book(two.slug(), booking(two.serviceId(), null, at(inDays(7), "10:00"), "X"), key)).get("id").asLong();

		assertThat(second).isNotEqualTo(first);
	}
}
