package com.harsh.expensetracker.dto;

import com.harsh.expensetracker.entity.PaymentMethod;
import com.harsh.expensetracker.entity.PaymentStatus;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Builder
public class SplitPaymentResponse {

    private Long id;
    private Long groupId;
    private Long expenseId;
    private String expenseTitle;
    private Long splitId;
    private Long payerId;
    private String payerName;
    private Long receiverId;
    private String receiverName;
    private BigDecimal amount;
    private PaymentMethod method;
    private PaymentStatus status;
    private LocalDateTime createdAt;
    private LocalDateTime paidAt;
}
