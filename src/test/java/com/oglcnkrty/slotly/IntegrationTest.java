package com.oglcnkrty.slotly;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * One Spring context and one PostgreSQL container shared by all HTTP-level tests. The
 * outbox dispatcher runs for real against an in-memory mail sender; the reminder job is
 * driven by the tests themselves.
 */
@SpringBootTest(properties = {
		"slotly.rate-limit.capacity=100000",
		"slotly.reminders.enabled=false",
		"slotly.notifications.poll-interval=200ms" })
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, TestMailConfiguration.class })
public abstract class IntegrationTest {

	protected static final JsonMapper JSON = JsonMapper.builder().build();
	protected static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");

	@Autowired
	protected MockMvcTester mvc;

	@Autowired
	protected JdbcTemplate jdbc;

	@Autowired
	protected RecordingMailSender mail;

	/** Registers a fresh user and returns its access token. */
	protected String register() {
		String email = "owner-" + UUID.randomUUID() + "@test.local";
		JsonNode tokens = json(post(null, "/api/auth/register",
				Map.of("email", email, "password", "correct-horse-battery", "displayName", "Owner"), HttpStatus.CREATED));
		return tokens.get("accessToken").asString();
	}

	/** A business with one service and one staff member working 09:00-18:00 every day. */
	protected record Salon(String token, long businessId, String slug, long serviceId, long staffId) {
	}

	protected Salon salon(Map<String, Object> businessOverrides) {
		String token = register();
		Map<String, Object> business = new HashMap<>(Map.of("name", "Test Salon", "slug", "salon-" + shortId(),
				"timezone", "Europe/Istanbul", "phone", "+90 212 555 00 00", "address", "Bagdat Cd. 1, Istanbul"));
		business.putAll(businessOverrides);
		long businessId = json(post(token, "/api/businesses", business, HttpStatus.CREATED)).get("id").asLong();
		long staffId = json(post(token, "/api/businesses/" + businessId + "/staff",
				Map.of("name", "Ayse", "email", "ayse@test.local"), HttpStatus.CREATED)).get("id").asLong();
		workEveryDay(token, businessId, staffId, "09:00", "18:00");
		long serviceId = json(post(token, "/api/businesses/" + businessId + "/services",
				Map.of("name", "Haircut", "durationMinutes", 45, "bufferAfterMinutes", 15, "price", "450.00",
						"staffIds", List.of(staffId)),
				HttpStatus.CREATED)).get("id").asLong();
		String slug = (String) business.get("slug");
		return new Salon(token, businessId, slug, serviceId, staffId);
	}

	protected Salon salon() {
		return salon(Map.of());
	}

	protected void workEveryDay(String token, long businessId, long staffId, String start, String end) {
		List<Map<String, Object>> hours = new ArrayList<>();
		for (String day : List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY")) {
			hours.add(Map.of("dayOfWeek", day, "start", start, "end", end));
		}
		put(token, "/api/businesses/" + businessId + "/staff/" + staffId + "/working-hours", Map.of("hours", hours),
				HttpStatus.OK);
	}

	/** A date a few days ahead in Istanbul: always bookable, whatever time the tests run. */
	protected static LocalDate inDays(int days) {
		return LocalDate.now(ISTANBUL).plusDays(days);
	}

	protected static Instant at(LocalDate date, String time) {
		return date.atTime(LocalTime.parse(time)).atZone(ISTANBUL).toInstant();
	}

	protected static Map<String, Object> booking(long serviceId, Long staffId, Instant startsAt, String customerName) {
		Map<String, Object> body = new HashMap<>();
		body.put("serviceId", serviceId);
		if (staffId != null) {
			body.put("staffId", staffId);
		}
		body.put("startsAt", startsAt.toString());
		body.put("customer", Map.of("name", customerName, "phone", "+90 532 000 00 00",
				"email", customerName.toLowerCase().replace(' ', '.') + "@customer.test"));
		body.put("note", "First visit");
		return body;
	}

	protected static String shortId() {
		return UUID.randomUUID().toString().substring(0, 8);
	}

	// ---------------------------------------------------------------- HTTP helpers

	protected MvcTestResult send(MockMvcTester.MockMvcRequestBuilder request, String token) {
		if (token != null) {
			request = request.header("Authorization", "Bearer " + token);
		}
		return request.exchange();
	}

	protected MvcTestResult post(String token, String path, Object body, HttpStatus expected) {
		return expect(send(mvc.post().uri(path).contentType(MediaType.APPLICATION_JSON)
			.content(JSON.writeValueAsString(body)), token), path, expected);
	}

	protected MvcTestResult put(String token, String path, Object body, HttpStatus expected) {
		return expect(send(mvc.put().uri(path).contentType(MediaType.APPLICATION_JSON)
			.content(JSON.writeValueAsString(body)), token), path, expected);
	}

	protected MvcTestResult patch(String token, String path, Object body, HttpStatus expected) {
		return expect(send(mvc.patch().uri(path).contentType(MediaType.APPLICATION_JSON)
			.content(JSON.writeValueAsString(body)), token), path, expected);
	}

	protected MvcTestResult get(String token, String path, HttpStatus expected) {
		return expect(send(mvc.get().uri(path), token), path, expected);
	}

	protected JsonNode get(String token, String path) {
		return json(get(token, path, HttpStatus.OK));
	}

	private static MvcTestResult expect(MvcTestResult result, String path, HttpStatus expected) {
		assertThat(result).as(() -> path + " -> " + body(result)).hasStatus(expected);
		return result;
	}

	protected static String body(MvcTestResult result) {
		return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
	}

	protected static JsonNode json(MvcTestResult result) {
		return JSON.readTree(result.getResponse().getContentAsByteArray());
	}
}
