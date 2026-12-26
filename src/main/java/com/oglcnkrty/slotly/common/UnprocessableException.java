package com.oglcnkrty.slotly.common;

/**
 * The request is well-formed but cannot be processed as sent (HTTP 422).
 */
public class UnprocessableException extends RuntimeException {

	public UnprocessableException(String message) {
		super(message);
	}
}
