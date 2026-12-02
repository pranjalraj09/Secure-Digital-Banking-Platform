package com.fincore.nexus.service;

import com.fincore.nexus.config.NotificationProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class SimulatedSmsNotificationProvider implements SmsNotificationProvider {

    private static final Logger log = LoggerFactory.getLogger(SimulatedSmsNotificationProvider.class);

    private final NotificationProperties properties;

    public SimulatedSmsNotificationProvider(NotificationProperties properties) {
        this.properties = properties;
    }

    @Override
    public void sendSms(String phoneNumber, String message) {
        if (phoneNumber == null || phoneNumber.isBlank()) {
            throw new IllegalArgumentException("Recipient phone number is missing");
        }
        log.info("Simulated SMS [{}] sent to {}: {}", properties.getSmsProviderName(), phoneNumber, message);
    }
}

