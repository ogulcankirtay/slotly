package com.oglcnkrty.slotly.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.oglcnkrty.slotly.IntegrationTest;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Twenty customers press "Book" for the same slot at the same moment. The availability
 * check passes for all of them (none has committed yet); the exclusion constraint is what
 * lets exactly one through.
 */
class DoubleBookingConcurrencyIT extends IntegrationTest {

	static final int CUSTOMERS = 20;

	@Test
	void exactlyOneOfTwentyConcurrentBookingsForTheSameSlotWins() throws Exception {
		Salon salon = salon();
		Instant slot = at(inDays(6), "14:00");
		String path = "/api/public/" + salon.slug() + "/appointments";

		CountDownLatch start = new CountDownLatch(1);
		List<Future<MvcTestResult>> futures = new ArrayList<>();
		try (ExecutorService pool = Executors.newFixedThreadPool(CUSTOMERS)) {
			for (int i = 0; i < CUSTOMERS; i++) {
				String body = JSON.writeValueAsString(booking(salon.serviceId(), salon.staffId(), slot, "Customer " + i));
				futures.add(pool.submit((Callable<MvcTestResult>) () -> {
					start.await();
					return mvc.post().uri(path).contentType(MediaType.APPLICATION_JSON).content(body).exchange();
				}));
			}
			start.countDown();
			List<Integer> statuses = new ArrayList<>();
			List<String> conflicts = new ArrayList<>();
			for (Future<MvcTestResult> future : futures) {
				MvcTestResult result = future.get();
				statuses.add(result.getResponse().getStatus());
				if (result.getResponse().getStatus() == 409) {
					conflicts.add(json(result).get("detail").asString());
				}
			}

			assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
			assertThat(statuses).filteredOn(s -> s == 409).hasSize(CUSTOMERS - 1);
			assertThat(conflicts).allMatch("This time slot was just taken"::equals);
		}

		Integer stored = jdbc.queryForObject("""
				SELECT count(*) FROM appointments WHERE staff_id = ? AND starts_at = ? AND status = 'CONFIRMED'""",
				Integer.class, salon.staffId(), Timestamp.from(slot));
		assertThat(stored).isEqualTo(1);
		// losers rolled back completely: no confirmation e-mails for bookings that do not exist
		Integer confirmations = jdbc.queryForObject("""
				SELECT count(*) FROM notification_outbox o JOIN appointments a ON a.id = o.appointment_id
				WHERE a.staff_id = ? AND o.event_type = 'BOOKING_CONFIRMED' AND o.channel = 'EMAIL'""",
				Integer.class, salon.staffId());
		assertThat(confirmations).isEqualTo(1);
	}

	@Test
	void theDatabaseRejectsOverlapsEvenWhenTheApplicationIsBypassed() {
		Salon salon = salon();
		Instant slot = at(inDays(6), "16:00");
		post(null, "/api/public/" + salon.slug() + "/appointments", booking(salon.serviceId(), salon.staffId(), slot, "A"),
				HttpStatus.CREATED);

		// a raw insert that overlaps the buffer of the existing appointment
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO appointments (business_id, service_id, staff_id, starts_at, ends_at, blocked_until, status,
				    source, customer_name, price, currency, manage_token_hash)
				VALUES (?, ?, ?, ?, ?, ?, 'CONFIRMED', 'ADMIN', 'Raw', 0, 'TRY', md5(random()::text))""",
				salon.businessId(), salon.serviceId(), salon.staffId(),
				Timestamp.from(slot.plusSeconds(50 * 60)), Timestamp.from(slot.plusSeconds(80 * 60)),
				Timestamp.from(slot.plusSeconds(80 * 60))))
			.hasMessageContaining("appointments_no_overlap");

		// a cancelled row may overlap anything: only CONFIRMED rows hold the slot
		jdbc.update("""
				INSERT INTO appointments (business_id, service_id, staff_id, starts_at, ends_at, blocked_until, status,
				    source, customer_name, price, currency, manage_token_hash)
				VALUES (?, ?, ?, ?, ?, ?, 'CANCELLED', 'ADMIN', 'Raw', 0, 'TRY', md5(random()::text))""",
				salon.businessId(), salon.serviceId(), salon.staffId(), Timestamp.from(slot),
				Timestamp.from(slot.plusSeconds(45 * 60)), Timestamp.from(slot.plusSeconds(60 * 60)));
	}
}
