package com.oglcnkrty.slotly.notify;

/**
 * Delivers one outbox message over one channel. Throwing means "retry later".
 */
interface NotificationSender {

	Channel channel();

	void send(Delivery delivery) throws Exception;

	record Delivery(long outboxId, String recipient, String subject, String body, String attachmentName,
			String attachment) {
	}
}
