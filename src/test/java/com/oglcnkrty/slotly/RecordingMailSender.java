package com.oglcnkrty.slotly;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import jakarta.mail.internet.MimeMessage;

import org.springframework.mail.javamail.JavaMailSenderImpl;

/** Keeps sent messages in memory instead of talking to an SMTP server. */
public class RecordingMailSender extends JavaMailSenderImpl {

	private final List<MimeMessage> sent = new CopyOnWriteArrayList<>();

	@Override
	protected void doSend(MimeMessage[] mimeMessages, Object[] originalMessages) {
		sent.addAll(List.of(mimeMessages));
	}

	public List<MimeMessage> sent() {
		return sent;
	}
}
