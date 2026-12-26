package com.oglcnkrty.slotly.ical;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class IcalWriterTest {

	@Test
	void writesAValidCalendarWithUtcTimes() {
		String ics = IcalWriter.calendar("Salon Kuaför - Ayşe", List.of(new IcalWriter.Event("appointment-7@slotly",
				Instant.parse("2027-03-01T07:00:00Z"), Instant.parse("2027-03-01T07:45:00Z"), "Haircut - Mehmet",
				"Customer: Mehmet\nNote: short, please", "Bağdat Cd. 1; Istanbul", 2)),
				Instant.parse("2027-02-01T12:00:00.123Z"));

		assertThat(ics).startsWith("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n").endsWith("END:VCALENDAR\r\n");
		assertThat(ics).contains("\r\nBEGIN:VEVENT\r\n", "\r\nUID:appointment-7@slotly\r\n",
				"\r\nDTSTAMP:20270201T120000Z\r\n", "\r\nDTSTART:20270301T070000Z\r\n", "\r\nDTEND:20270301T074500Z\r\n",
				"\r\nSEQUENCE:2\r\n", "\r\nDESCRIPTION:Customer: Mehmet\\nNote: short\\, please\r\n",
				"\r\nLOCATION:Bağdat Cd. 1\\; Istanbul\r\n", "\r\nEND:VEVENT\r\n");
		// no bare LF anywhere
		assertThat(ics.replace("\r\n", "")).doesNotContain("\n");
	}

	@Test
	void escapesTextValues() {
		assertThat(IcalWriter.escape("a,b;c\\d\ne")).isEqualTo("a\\,b\\;c\\\\d\\ne");
	}

	@Test
	void foldsLongLinesAt75OctetsWithoutBreakingCharacters() {
		String line = "SUMMARY:" + "ğ".repeat(60); // 'ğ' is two octets in UTF-8
		String folded = IcalWriter.fold(line);

		List<String> parts = Arrays.asList(folded.split("\r\n"));
		assertThat(parts).hasSizeGreaterThan(1);
		parts.forEach(p -> assertThat(p.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(75));
		parts.subList(1, parts.size()).forEach(p -> assertThat(p).startsWith(" "));
		// unfolding restores the original
		assertThat(folded.replace("\r\n ", "")).isEqualTo(line);
	}

	@Test
	void shortLinesAreLeftAlone() {
		assertThat(IcalWriter.fold("SUMMARY:Haircut")).isEqualTo("SUMMARY:Haircut");
	}
}
