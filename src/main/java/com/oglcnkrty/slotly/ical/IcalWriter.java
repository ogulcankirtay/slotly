package com.oglcnkrty.slotly.ical;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * A minimal RFC 5545 writer: enough for calendar subscriptions and e-mail attachments,
 * without pulling in a calendar library.
 *
 * <p>All times are written in UTC ({@code 20270301T070000Z}), which every client accepts
 * and which needs no VTIMEZONE block; the client shows them in its own time zone. Lines end
 * with CRLF, text values are escaped and long lines are folded at 75 octets, as the RFC
 * requires.
 */
public final class IcalWriter {

	static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

	private static final String CRLF = "\r\n";

	private IcalWriter() {
	}

	public record Event(String uid, Instant start, Instant end, String summary, String description, String location,
			long sequence) {
	}

	public static String calendar(String name, List<Event> events, Instant now) {
		StringBuilder out = new StringBuilder();
		line(out, "BEGIN:VCALENDAR");
		line(out, "VERSION:2.0");
		line(out, "PRODID:-//Slotly//Slotly Booking//EN");
		line(out, "CALSCALE:GREGORIAN");
		line(out, "METHOD:PUBLISH");
		line(out, "X-WR-CALNAME:" + escape(name));
		String stamp = UTC.format(now.truncatedTo(ChronoUnit.SECONDS));
		for (Event e : events) {
			line(out, "BEGIN:VEVENT");
			line(out, "UID:" + e.uid());
			line(out, "DTSTAMP:" + stamp);
			line(out, "DTSTART:" + UTC.format(e.start()));
			line(out, "DTEND:" + UTC.format(e.end()));
			line(out, "SEQUENCE:" + e.sequence());
			line(out, "SUMMARY:" + escape(e.summary()));
			if (e.description() != null && !e.description().isBlank()) {
				line(out, "DESCRIPTION:" + escape(e.description()));
			}
			if (e.location() != null && !e.location().isBlank()) {
				line(out, "LOCATION:" + escape(e.location()));
			}
			line(out, "STATUS:CONFIRMED");
			line(out, "TRANSP:OPAQUE");
			line(out, "END:VEVENT");
		}
		line(out, "END:VCALENDAR");
		return out.toString();
	}

	/** TEXT escaping from RFC 5545 section 3.3.11. */
	static String escape(String value) {
		return value.replace("\\", "\\\\")
			.replace(";", "\\;")
			.replace(",", "\\,")
			.replace("\r\n", "\\n")
			.replace("\n", "\\n")
			.replace("\r", "\\n");
	}

	/** Folds content lines longer than 75 octets, never splitting a UTF-8 character. */
	static String fold(String line) {
		byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
		if (bytes.length <= 75) {
			return line;
		}
		StringBuilder out = new StringBuilder();
		int lineOctets = 0;
		int limit = 75;
		for (int i = 0; i < line.length();) {
			int cp = line.codePointAt(i);
			int octets = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8).length;
			if (lineOctets + octets > limit) {
				out.append(CRLF).append(' ');
				lineOctets = 0;
				limit = 74; // the leading space of a continuation line counts
			}
			out.appendCodePoint(cp);
			lineOctets += octets;
			i += Character.charCount(cp);
		}
		return out.toString();
	}

	private static void line(StringBuilder out, String content) {
		out.append(fold(content)).append(CRLF);
	}
}
