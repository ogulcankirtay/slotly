package com.oglcnkrty.slotly.notify;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Everything a message about one appointment needs, read with a single join. Notifications
 * work from this snapshot rather than from JPA entities, so the notify module depends on
 * table columns only and never triggers lazy loading.
 */
record AppointmentDetails(long id, Instant startsAt, Instant endsAt, String status, String customerName,
		String customerPhone, String customerEmail, String note, long version, String businessName, ZoneId zone,
		String businessPhone, String address, String serviceName, String staffName, String ownerEmail) {

	private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy 'at' HH:mm",
			Locale.ENGLISH);

	private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH);

	static AppointmentDetails load(JdbcTemplate jdbc, long appointmentId) {
		return jdbc.queryForObject("""
				SELECT a.id, a.starts_at, a.ends_at, a.status, a.customer_name, a.customer_phone, a.customer_email,
				       a.note, a.version, b.name AS business_name, b.timezone, b.phone AS business_phone, b.address,
				       s.name AS service_name, st.name AS staff_name, u.email AS owner_email
				FROM appointments a
				JOIN businesses b ON b.id = a.business_id
				JOIN services s ON s.id = a.service_id
				JOIN staff st ON st.id = a.staff_id
				JOIN users u ON u.id = b.owner_id
				WHERE a.id = ?""", (rs, i) -> new AppointmentDetails(rs.getLong("id"),
				rs.getTimestamp("starts_at").toInstant(), rs.getTimestamp("ends_at").toInstant(), rs.getString("status"),
				rs.getString("customer_name"), rs.getString("customer_phone"), rs.getString("customer_email"),
				rs.getString("note"), rs.getLong("version"), rs.getString("business_name"),
				ZoneId.of(rs.getString("timezone")), rs.getString("business_phone"), rs.getString("address"),
				rs.getString("service_name"), rs.getString("staff_name"), rs.getString("owner_email")), appointmentId);
	}

	/** "Monday, 1 March 2027 at 10:00 (Europe/Istanbul)": always in the business's zone. */
	String when() {
		return when(startsAt);
	}

	String when(Instant instant) {
		return WHEN.format(instant.atZone(zone)) + " (" + zone.getId() + ")";
	}

	String shortWhen() {
		return SHORT.format(startsAt.atZone(zone));
	}
}
