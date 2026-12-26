package com.oglcnkrty.slotly;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Replaces the SMTP sender so tests can inspect delivered e-mails. */
@TestConfiguration(proxyBeanMethods = false)
public class TestMailConfiguration {

	@Bean
	RecordingMailSender recordingMailSender() {
		return new RecordingMailSender();
	}
}
