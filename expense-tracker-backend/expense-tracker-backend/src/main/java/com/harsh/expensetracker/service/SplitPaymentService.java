package com.harsh.expensetracker.service;

import com.harsh.expensetracker.dto.SplitPaymentResponse;

import java.util.List;

public interface SplitPaymentService {

    List<SplitPaymentResponse> getPayments(Long groupId);

    SplitPaymentResponse markCashPaid(
            Long groupId,
            Long expenseId,
            Long splitId);

    SplitPaymentResponse requestPayment(
            Long groupId,
            Long expenseId,
            Long splitId);

    SplitPaymentResponse confirmPayment(Long groupId, Long paymentId);

    SplitPaymentResponse rejectPayment(Long groupId, Long paymentId);
}
