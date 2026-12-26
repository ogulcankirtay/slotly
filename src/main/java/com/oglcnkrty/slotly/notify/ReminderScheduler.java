package com.oglcnkrty.slotly.notify;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "slotly.reminders.enabled", havingValue = "true", matchIfMissing = true)
class ReminderScheduler {

	private static final Logger log = LoggerFactory.getLogger(ReminderScheduler.class);

	private final ReminderService reminders;
	private final Clock clock;

	ReminderScheduler(ReminderService reminders, Clock clock) {
		this.reminders = reminders;
		this.clock = clock;
	}

	@Scheduled(fixedDelayString = "${slotly.reminders.poll-interval:1m}")
	void run() {
		try {
			int sent = reminders.sendDueReminders(clock.instant());
			if (sent > 0) {
				log.info("Enqueued {} reminder(s)", sent);
			}
		}
		catch (RuntimeException e) {
			log.error("Reminder run failed, will retry on the next tick", e);
		}
	}
}
