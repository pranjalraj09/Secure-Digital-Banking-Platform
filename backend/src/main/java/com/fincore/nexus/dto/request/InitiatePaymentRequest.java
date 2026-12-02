package com.fincore.nexus.dto.request;

import com.fincore.nexus.entity.PaymentMode;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public record InitiatePaymentRequest(
        @NotNull(message = "Sender account ID is required")
        UUID senderAccountId,

        UUID receiverAccountId,

        @Size(max = 30, message = "Receiver account number cannot exceed 30 characters")
        String receiverAccountNumber,

        @Size(max = 11, message = "Receiver IFSC cannot exceed 11 characters")
        String receiverIfsc,

        @Size(max = 100, message = "Receiver UPI ID cannot exceed 100 characters")
        String receiverUpiId,

        UUID beneficiaryId,

        @NotNull(message = "Payment mode is required (IMPS, NEFT, UPI)")
        PaymentMode paymentMode,

        @NotNull(message = "Payment amount is required")
        @DecimalMin(value = "0.01", message = "Payment amount must be at least 0.01")
        @Digits(integer = 15, fraction = 2, message = "Amount cannot have more than 2 decimal places")
        BigDecimal amount,

        @Size(min = 3, max = 3, message = "Currency must be a 3-letter ISO code")
        String currency,

        @Size(max = 255, message = "Description cannot exceed 255 characters")
        String description
) {
}
