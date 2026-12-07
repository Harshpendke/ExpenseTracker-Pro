package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.SplitPaymentResponse;
import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.GroupExpense;
import com.harsh.expensetracker.entity.GroupExpenseSplit;
import com.harsh.expensetracker.entity.PaymentMethod;
import com.harsh.expensetracker.entity.PaymentStatus;
import com.harsh.expensetracker.entity.SplitPayment;
import com.harsh.expensetracker.entity.SplitPaymentStatus;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.AccessDeniedException;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.exception.UserAlreadyExistsException;
import com.harsh.expensetracker.repository.ExpenseGroupRepository;
import com.harsh.expensetracker.repository.GroupExpenseRepository;
import com.harsh.expensetracker.repository.GroupExpenseSplitRepository;
import com.harsh.expensetracker.repository.GroupMemberRepository;
import com.harsh.expensetracker.repository.SplitPaymentRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.SplitPaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SplitPaymentServiceImpl implements SplitPaymentService {

    private final SplitPaymentRepository paymentRepository;
    private final GroupExpenseSplitRepository splitRepository;
    private final GroupExpenseRepository expenseRepository;
    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final UserRepository userRepository;

    private User getLoggedInUser() {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        String email = authentication.getName();

        return userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new ResourceNotFoundException("User not found"));
    }

    private ExpenseGroup getGroup(Long groupId) {

        return groupRepository.findById(groupId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Expense group not found"));
    }

    private void verifyGroupAccess(ExpenseGroup group, User user) {

        boolean isCreator =
                group.getCreatedBy().getId().equals(user.getId());

        boolean isMember =
                memberRepository.existsByGroupAndUser(group, user);

        if (!isCreator && !isMember) {
            throw new ResourceNotFoundException(
                    "Expense group not found");
        }
    }

    private GroupExpense getExpense(Long groupId, Long expenseId) {

        return expenseRepository.findById(expenseId)
                .filter(expense ->
                        expense.getGroup().getId().equals(groupId))
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Group expense not found"));
    }

    private GroupExpenseSplit getSplit(
            GroupExpense expense,
            Long splitId) {

        return splitRepository.findById(splitId)
                .filter(split ->
                        split.getGroupExpense()
                                .getId()
                                .equals(expense.getId()))
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Expense split not found"));
    }

    private SplitPaymentResponse toResponse(SplitPayment payment) {

        String expenseTitle = payment.getExpense() == null
                ? null
                : payment.getExpense().getTitle();

        Long splitId = payment.getSplit() == null
                ? null
                : payment.getSplit().getId();

        return SplitPaymentResponse.builder()
                .id(payment.getId())
                .groupId(payment.getGroupRef())
                .expenseId(payment.getExpenseRef())
                .expenseTitle(expenseTitle)
                .splitId(splitId)
                .payerId(payment.getPayer().getId())
                .payerName(payment.getPayer().getFullName())
                .receiverId(payment.getReceiver().getId())
                .receiverName(payment.getReceiver().getFullName())
                .amount(payment.getAmount())
                .method(payment.getMethod())
                .status(payment.getStatus())
                .createdAt(payment.getCreatedAt())
                .paidAt(payment.getPaidAt())
                .build();
    }

    @Override
    public List<SplitPaymentResponse> getPayments(Long groupId) {

        User user = getLoggedInUser();
        ExpenseGroup group = getGroup(groupId);
        verifyGroupAccess(group, user);

        return paymentRepository
                .findByGroupRefOrderByCreatedAtDesc(groupId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public SplitPaymentResponse markCashPaid(
            Long groupId,
            Long expenseId,
            Long splitId) {

        User leader = getLoggedInUser();
        ExpenseGroup group = getGroup(groupId);

        if (!group.getCreatedBy().getId().equals(leader.getId())) {
            throw new AccessDeniedException(
                    "Only the group creator can record cash payments");
        }

        GroupExpense expense = getExpense(groupId, expenseId);
        GroupExpenseSplit split = getSplit(expense, splitId);

        if (split.getPaymentStatus() == SplitPaymentStatus.PAID) {
            throw new IllegalArgumentException(
                    "This share is already paid");
        }

        LocalDateTime now = LocalDateTime.now();

        List<SplitPayment> pending =
                paymentRepository.findBySplitAndStatus(
                        split,
                        PaymentStatus.PENDING);

        SplitPayment payment;

        if (!pending.isEmpty()) {
            payment = pending.get(0);
            payment.setStatus(PaymentStatus.CONFIRMED);
            payment.setMethod(PaymentMethod.CASH);
            payment.setAmount(split.getShareAmount()
                    .setScale(2, RoundingMode.HALF_UP));
            payment.setReceiver(expense.getPaidBy());
            payment.setPaidAt(now);
            payment.setPendingSplitId(null);
            payment = paymentRepository.save(payment);
        } else {
            payment = paymentRepository.save(SplitPayment.builder()
                    .group(group)
                    .groupRef(group.getId())
                    .expense(expense)
                    .expenseRef(expense.getId())
                    .split(split)
                    .payer(split.getUser())
                    .receiver(expense.getPaidBy())
                    .amount(split.getShareAmount()
                            .setScale(2, RoundingMode.HALF_UP))
                    .method(PaymentMethod.CASH)
                    .status(PaymentStatus.CONFIRMED)
                    .paidAt(now)
                    .build());
        }

        split.setPaymentStatus(SplitPaymentStatus.PAID);
        split.setPaidAt(now);
        splitRepository.save(split);

        return toResponse(payment);
    }

    @Override
    @Transactional
    public SplitPaymentResponse requestPayment(
            Long groupId,
            Long expenseId,
            Long splitId) {

        User payer = getLoggedInUser();
        ExpenseGroup group = getGroup(groupId);
        verifyGroupAccess(group, payer);

        GroupExpense expense = getExpense(groupId, expenseId);
        GroupExpenseSplit split = getSplit(expense, splitId);

        if (!split.getUser().getId().equals(payer.getId())) {
            throw new AccessDeniedException(
                    "You can request payment only for your own share");
        }

        if (split.getPaymentStatus() == SplitPaymentStatus.PAID) {
            throw new IllegalArgumentException(
                    "This share is already paid");
        }

        if (split.getUser().getId()
                .equals(expense.getPaidBy().getId())) {
            throw new IllegalArgumentException(
                    "You cannot request payment for a share on an expense you paid");
        }

        if (!paymentRepository.findBySplitAndStatus(
                split,
                PaymentStatus.PENDING).isEmpty()) {
            throw new UserAlreadyExistsException(
                    "A pending payment request already exists for this share");
        }

        SplitPayment payment = SplitPayment.builder()
                .group(group)
                .groupRef(group.getId())
                .expense(expense)
                .expenseRef(expense.getId())
                .split(split)
                .pendingSplitId(split.getId())
                .payer(payer)
                .receiver(expense.getPaidBy())
                .amount(split.getShareAmount()
                        .setScale(2, RoundingMode.HALF_UP))
                .method(PaymentMethod.IN_APP)
                .status(PaymentStatus.PENDING)
                .build();

        try {
            payment = paymentRepository.saveAndFlush(payment);
        } catch (DataIntegrityViolationException ex) {
            throw new UserAlreadyExistsException(
                    "A pending payment request already exists for this share");
        }

        return toResponse(payment);
    }

    @Override
    @Transactional
    public SplitPaymentResponse confirmPayment(
            Long groupId,
            Long paymentId) {

        return decide(groupId, paymentId, true);
    }

    @Override
    @Transactional
    public SplitPaymentResponse rejectPayment(
            Long groupId,
            Long paymentId) {

        return decide(groupId, paymentId, false);
    }

    private SplitPaymentResponse decide(
            Long groupId,
            Long paymentId,
            boolean confirm) {

        User user = getLoggedInUser();
        ExpenseGroup group = getGroup(groupId);
        verifyGroupAccess(group, user);

        SplitPayment payment = paymentRepository.findById(paymentId)
                .filter(existing ->
                        groupId.equals(existing.getGroupRef()))
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Payment request not found"));

        if (!payment.getReceiver().getId().equals(user.getId())) {
            throw new AccessDeniedException(
                    "Only the receiver can update this payment request");
        }

        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new IllegalArgumentException(
                    "Only a pending payment request can be updated");
        }

        payment.setPendingSplitId(null);

        if (confirm) {
            LocalDateTime now = LocalDateTime.now();
            payment.setStatus(PaymentStatus.CONFIRMED);
            payment.setPaidAt(now);

            GroupExpenseSplit split = payment.getSplit();

            if (split != null
                    && split.getPaymentStatus() != SplitPaymentStatus.PAID) {
                split.setPaymentStatus(SplitPaymentStatus.PAID);
                split.setPaidAt(now);
                splitRepository.save(split);
            }
        } else {
            payment.setStatus(PaymentStatus.REJECTED);
        }

        return toResponse(paymentRepository.save(payment));
    }
}
