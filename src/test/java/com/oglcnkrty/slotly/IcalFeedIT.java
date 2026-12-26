package com.oglcnkrty.slotly;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

class IcalFeedIT extends IntegrationTest {

	static final DateTimeFormatter ICS = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

	@Test
	void staffFeedListsUpcomingAppointmentsInUtc() {
		Salon salon = salon();
		Instant start = at(inDays(2), "15:00");
		long id = json(post(null, "/api/public/" + salon.slug() + "/appointments",
				booking(salon.serviceId(), null, start, "Feed Customer"), HttpStatus.CREATED)).get("id").asLong();
		JsonNode staff = get(salon.token(), "/api/businesses/" + salon.businessId() + "/staff/" + salon.staffId());
		String url = staff.get("icalUrl").asString();
		assertThat(url).startsWith("http://localhost:8080/ical/").endsWith(".ics");
		String path = url.substring("http://localhost:8080".length());

		MvcTestResult feed = get(null, path, HttpStatus.OK);

		assertThat(feed.getResponse().getContentType()).startsWith("text/calendar");
		String ics = body(feed);
		assertThat(ics).startsWith("BEGIN:VCALENDAR\r\n").contains("VERSION:2.0\r\n", "PRODID:")
			.contains("BEGIN:VEVENT\r\n", "UID:appointment-" + id + "@slotly\r\n")
			.contains("DTSTART:" + ICS.format(start) + "\r\n")
			.contains("DTEND:" + ICS.format(start.plusSeconds(45 * 60)) + "\r\n")
			.contains("SUMMARY:Haircut - Feed Customer")
			.endsWith("END:VCALENDAR\r\n");
	}

	@Test
	void cancelledAppointmentsLeaveTheFeedAndRotatedTokensStopWorking() {
		Salon salon = salon();
		JsonNode booked = json(post(null, "/api/public/" + salon.slug() + "/appointments",
				booking(salon.serviceId(), null, at(inDays(2), "16:00"), "Gone"), HttpStatus.CREATED));
		String base = "/api/businesses/" + salon.businessId() + "/staff/" + salon.staffId();
		String oldPath = path(get(salon.token(), base).get("icalUrl").asString());

		post(null, "/api/public/manage/" + booked.get("manageToken").asString() + "/cancel", Map.of(),
				HttpStatus.OK);
		assertThat(body(get(null, oldPath, HttpStatus.OK))).doesNotContain("BEGIN:VEVENT");

		String newPath = path(json(post(salon.token(), base + "/ical-token", Map.of(), HttpStatus.OK))
			.get("icalUrl").asString());
		assertThat(newPath).isNotEqualTo(oldPath);
		get(null, oldPath, HttpStatus.NOT_FOUND);
		get(null, newPath, HttpStatus.OK);
		get(null, "/ical/unknown-token.ics", HttpStatus.NOT_FOUND);
	}

	static String path(String url) {
		return url.substring(url.indexOf("/ical/"));
	}
}
