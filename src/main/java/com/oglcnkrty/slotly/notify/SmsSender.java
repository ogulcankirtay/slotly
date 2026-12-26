package com.oglcnkrty.slotly.notify;

/**
 * Port for an SMS provider. Slotly ships only {@link LoggingSmsSender}; a real provider
 * (Twilio, Netgsm, a WhatsApp Business gateway...) is one more implementation, registered
 * as a bean when {@code slotly.notifications.sms.provider} names it. Throwing makes the
 * outbox retry with backoff.
 */
public interface SmsSender {

	void send(String phoneNumber, String text) throws Exception;
}
