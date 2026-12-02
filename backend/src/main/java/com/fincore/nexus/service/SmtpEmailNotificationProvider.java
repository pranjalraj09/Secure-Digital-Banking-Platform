package com.fincore.nexus.service;

import com.fincore.nexus.config.NotificationProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class SmtpEmailNotificationProvider implements EmailNotificationProvider {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailNotificationProvider.class);

    private final Optional<JavaMailSender> mailSender;
    private final NotificationProperties properties;

    public SmtpEmailNotificationProvider(Optional<JavaMailSender> mailSender,
                                         NotificationProperties properties) {
        this.mailSender = mailSender;
        this.properties = properties;
    }

    @Override
    public void sendEmail(String to, String subject, String body) {
        if (to == null || to.isBlank()) {
            throw new IllegalArgumentException("Recipient email address is missing");
        }
        if (properties.isSmtpEnabled() && mailSender.isPresent()) {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(properties.getFromEmail());
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);
            mailSender.get().send(message);
            log.info("SMTP email sent to {}", to);
        } else {
            log.info("Simulated Email sent to {} | Subject: {} | Body: {}", to, subject, body);
        }
    }
}

