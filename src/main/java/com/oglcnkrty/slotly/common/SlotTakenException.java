package com.oglcnkrty.slotly.common;

/**
 * The requested time is no longer free, either because the availability check said so or
 * because the database exclusion constraint rejected a concurrent booking.
 */
public class SlotTakenException extends ConflictException {

	public static final String MESSAGE = "This time slot was just taken";

	public SlotTakenException() {
		super(MESSAGE);
	}

	public SlotTakenException(String message) {
		super(message);
	}
}
