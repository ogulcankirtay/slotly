package com.oglcnkrty.slotly.common;

import java.sql.SQLException;

/**
 * Looks through Spring/Hibernate exception wrappers for the PostgreSQL SQLState.
 */
public final class DbErrors {

	/** {@code exclusion_violation}: raised by the appointments_no_overlap constraint. */
	public static final String EXCLUSION_VIOLATION = "23P01";

	/** {@code foreign_key_violation}. */
	public static final String FOREIGN_KEY_VIOLATION = "23503";

	private DbErrors() {
	}

	public static String sqlState(Throwable e) {
		for (Throwable t = e; t != null; t = t.getCause()) {
			if (t instanceof SQLException sql && sql.getSQLState() != null) {
				return sql.getSQLState();
			}
		}
		return null;
	}

	public static boolean isExclusionViolation(Throwable e) {
		return EXCLUSION_VIOLATION.equals(sqlState(e));
	}
}
