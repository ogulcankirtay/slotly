package com.oglcnkrty.slotly.common;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Deletes rows that are only useful for a while: expired idempotency keys, expired refresh
 * tokens and delivered notifications (their text can contain manage links, so they are not
 * kept forever).
 */
@Component
class Housekeeping {

	private final JdbcTemplate jdbc;
	private final Clock clock;

	Housekeeping(JdbcTemplate jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	@Scheduled(fixedDelayString = "${slotly.housekeeping.interval:1h}", initialDelayString = "${slotly.housekeeping.initial-delay:5m}")
	void run() {
		Timestamp now = Timestamp.from(clock.instant());
		jdbc.update("DELETE FROM idempotency_keys WHERE expires_at <= ?", now);
		jdbc.update("DELETE FROM refresh_tokens WHERE expires_at <= ?", now);
		jdbc.update("DELETE FROM notification_outbox WHERE status = 'SENT' AND sent_at <= ?",
				Timestamp.from(clock.instant().minus(Duration.ofDays(7))));
	}
}
