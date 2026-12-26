package com.oglcnkrty.slotly.booking;

import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Business counters. They are incremented after commit, so a booking that loses the race
 * and rolls back is never counted as created.
 */
@Component
class BookingMetrics {

	private final MeterRegistry meters;

	BookingMetrics(MeterRegistry meters) {
		this.meters = meters;
	}

	void created(AppointmentSource source) {
		afterCommit(() -> meters.counter("slotly.bookings.created", "source", source.name()).increment());
	}

	void cancelled(String by) {
		afterCommit(() -> meters.counter("slotly.bookings.cancelled", "by", by).increment());
	}

	void rescheduled() {
		afterCommit(() -> meters.counter("slotly.bookings.rescheduled").increment());
	}

	/** Counted immediately: the transaction that hit the conflict is about to roll back. */
	void conflict() {
		meters.counter("slotly.bookings.conflicts").increment();
	}

	private static void afterCommit(Runnable action) {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					action.run();
				}
			});
		}
		else {
			action.run();
		}
	}
}
