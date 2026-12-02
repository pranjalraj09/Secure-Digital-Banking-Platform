package com.fincore.nexus.service;

public interface SmsNotificationProvider {
    void sendSms(String phoneNumber, String message);
}

