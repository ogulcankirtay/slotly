package com.oglcnkrty.slotly.stats;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Dashboard figures for a local date range. Rates are fractions (0.25 = 25%), utilisation
 * is a percentage.
 */
public record DashboardStats(LocalDate from, LocalDate to, String timezone, long bookings, long confirmed,
		long completed, long noShows, long cancellations, double noShowRate, double cancellationRate,
		List<Money> estimatedRevenue, DayOfWeek busiestWeekday, Integer busiestHour,
		Map<DayOfWeek, Long> bookingsByWeekday, List<Long> bookingsByHour, List<StaffUtilization> staff) {

	public record Money(String currency, BigDecimal amount) {
	}

	public record StaffUtilization(Long staffId, String name, long bookedMinutes, long workingMinutes,
			double utilizationPercent) {
	}
}
