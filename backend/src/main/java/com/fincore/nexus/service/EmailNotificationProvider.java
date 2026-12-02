package com.fincore.nexus.service;

public interface EmailNotificationProvider {
    void sendEmail(String to, String subject, String body);
}

