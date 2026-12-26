package com.oglcnkrty.slotly.notify;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.oglcnkrty.slotly.config.SlotlyProperties;
import com.oglcnkrty.slotly.notify.NotificationOutbox.ReminderKind;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds appointments that are owed a reminder and writes the reminder to the outbox.
 *
 * <p>Claiming and marking happen in one statement: rows are picked with
 * {@code FOR UPDATE SKIP LOCKED} and their {@code reminder_*_sent_at} is set right away, in
 * the same transaction that enqueues the message. Any number of instances can run this job
 * at the same time and each reminder is still written exactly once.
 *
 * <p>{@code now} is a parameter (the scheduler passes the clock) so tests can jump in time.
 */
@Service
public class ReminderService {

	private final JdbcTemplate jdbc;
	private final NotificationOutbox outbox;
	private final SlotlyProperties properties;

	ReminderService(JdbcTemplate jdbc, NotificationOutbox outbox, SlotlyProperties properties) {
		this.jdbc = jdbc;
		this.outbox = outbox;
		this.properties = properties;
	}

	/** Returns the number of reminders enqueued. */
	@Transactional
	public int sendDueReminders(Instant now) {
		int batch = properties.reminders().batchSize();
		Timestamp at = Timestamp.from(now);
		Timestamp in2h = Timestamp.from(now.plus(Duration.ofHours(2)));
		Timestamp in24h = Timestamp.from(now.plus(Duration.ofHours(24)));

		// 2h first: an appointment that is already that close no longer needs the 24h one,
		// so it is marked done for both (no "tomorrow" message two hours before).
		List<Long> twoHours = jdbc.queryForList("""
				WITH due AS (
				    SELECT id FROM appointments
				    WHERE status = 'CONFIRMED' AND reminder_2h_sent_at IS NULL
				      AND starts_at > ? AND starts_at <= ?
				    ORDER BY starts_at
				    LIMIT ?
				    FOR UPDATE SKIP LOCKED)
				UPDATE appointments a
				SET reminder_2h_sent_at = ?, reminder_24h_sent_at = coalesce(a.reminder_24h_sent_at, ?)
				FROM due WHERE a.id = due.id
				RETURNING a.id""", Long.class, at, in2h, batch, at, at);
		twoHours.forEach(id -> outbox.reminder(id, ReminderKind.H2));

		List<Long> oneDay = jdbc.queryForList("""
				WITH due AS (
				    SELECT id FROM appointments
				    WHERE status = 'CONFIRMED' AND reminder_24h_sent_at IS NULL
				      AND starts_at > ? AND starts_at <= ?
				    ORDER BY starts_at
				    LIMIT ?
				    FOR UPDATE SKIP LOCKED)
				UPDATE appointments a
				SET reminder_24h_sent_at = ?
				FROM due WHERE a.id = due.id
				RETURNING a.id""", Long.class, in2h, in24h, batch, at);
		oneDay.forEach(id -> outbox.reminder(id, ReminderKind.H24));
		return twoHours.size() + oneDay.size();
	}
}
