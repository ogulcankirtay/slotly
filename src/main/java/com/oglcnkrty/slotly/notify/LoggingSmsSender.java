package com.oglcnkrty.slotly.notify;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Default "provider": writes the message to the log instead of sending it. Useful in
 * development and for self-hosters who only want e-mail.
 */
@Component
@ConditionalOnProperty(name = "slotly.notifications.sms.provider", havingValue = "log", matchIfMissing = true)
class LoggingSmsSender implements SmsSender {

	private static final Logger log = LoggerFactory.getLogger(LoggingSmsSender.class);

	@Override
	public void send(String phoneNumber, String text) {
		log.info("SMS to {}: {}", mask(phoneNumber), text);
	}

	/** Keeps phone numbers out of the logs except for the last digits. */
	static String mask(String phone) {
		String digits = phone.replaceAll("\\D", "");
		return digits.length() <= 4 ? "****" : "*".repeat(digits.length() - 4) + digits.substring(digits.length() - 4);
	}
}
