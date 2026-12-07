package com.harsh.expensetracker.controller;

import com.harsh.expensetracker.dto.SplitPaymentResponse;
import com.harsh.expensetracker.service.SplitPaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/groups")
@RequiredArgsConstructor
public class SplitPaymentController {

    private final SplitPaymentService splitPaymentService;

    @GetMapping("/{groupId}/payments")
    public ResponseEntity<List<SplitPaymentResponse>> getPayments(
            @PathVariable Long groupId) {

        return ResponseEntity.ok(
                splitPaymentService.getPayments(groupId));
    }

    @PostMapping("/{groupId}/expenses/{expenseId}/splits/{splitId}/cash-payments")
    public ResponseEntity<SplitPaymentResponse> markCashPaid(
            @PathVariable Long groupId,
            @PathVariable Long expenseId,
            @PathVariable Long splitId) {

        return ResponseEntity.status(HttpStatus.CREATED).body(
                splitPaymentService.markCashPaid(
                        groupId,
                        expenseId,
                        splitId));
    }

    @PostMapping("/{groupId}/expenses/{expenseId}/splits/{splitId}/payment-requests")
    public ResponseEntity<SplitPaymentResponse> requestPayment(
            @PathVariable Long groupId,
            @PathVariable Long expenseId,
            @PathVariable Long splitId) {

        return ResponseEntity.status(HttpStatus.CREATED).body(
                splitPaymentService.requestPayment(
                        groupId,
                        expenseId,
                        splitId));
    }

    @PostMapping("/{groupId}/payments/{paymentId}/confirm")
    public ResponseEntity<SplitPaymentResponse> confirmPayment(
            @PathVariable Long groupId,
            @PathVariable Long paymentId) {

        return ResponseEntity.ok(
                splitPaymentService.confirmPayment(groupId, paymentId));
    }

    @PostMapping("/{groupId}/payments/{paymentId}/reject")
    public ResponseEntity<SplitPaymentResponse> rejectPayment(
            @PathVariable Long groupId,
            @PathVariable Long paymentId) {

        return ResponseEntity.ok(
                splitPaymentService.rejectPayment(groupId, paymentId));
    }
}
