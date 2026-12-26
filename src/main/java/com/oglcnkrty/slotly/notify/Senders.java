package com.oglcnkrty.slotly.notify;

import java.nio.charset.StandardCharsets;

import com.oglcnkrty.slotly.config.SlotlyProperties;
import jakarta.mail.internet.MimeMessage;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

/**
 * The built-in channels. Adding a channel means adding one bean here.
 */
@Configuration
class Senders {

	@Bean
	NotificationSender emailSender(JavaMailSender mail, SlotlyProperties properties) {
		return new NotificationSender() {
			public Channel channel() {
				return Channel.EMAIL;
			}

			public void send(Delivery d) throws Exception {
				MimeMessage message = mail.createMimeMessage();
				MimeMessageHelper helper = new MimeMessageHelper(message, d.attachment() != null,
						StandardCharsets.UTF_8.name());
				helper.setFrom(properties.notifications().fromAddress());
				helper.setTo(d.recipient());
				helper.setSubject(d.subject());
				helper.setText(d.body());
				if (d.attachment() != null) {
					helper.addAttachment(d.attachmentName(),
							new ByteArrayResource(d.attachment().getBytes(StandardCharsets.UTF_8)),
							"text/calendar; charset=UTF-8; method=PUBLISH");
				}
				mail.send(message);
			}
		};
	}

	@Bean
	NotificationSender smsSender(SmsSender sms) {
		return new NotificationSender() {
			public Channel channel() {
				return Channel.SMS;
			}

			public void send(Delivery d) throws Exception {
				sms.send(d.recipient(), d.body());
			}
		};
	}
}
