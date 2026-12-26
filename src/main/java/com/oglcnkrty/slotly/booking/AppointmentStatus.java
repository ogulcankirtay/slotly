package com.oglcnkrty.slotly.booking;

public enum AppointmentStatus {
	/** Booked and holding the time slot. Only this status takes part in the overlap constraint. */
	CONFIRMED,
	COMPLETED,
	NO_SHOW,
	CANCELLED
}
