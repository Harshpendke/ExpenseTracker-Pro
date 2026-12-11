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
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class SplitPaymentServiceImpl implements SplitPaymentService {

    private final SplitPaymentRepository paymentRepository;
    private final GroupExpenseSplitRepository splitRepository;
    private final GroupExpenseRepository expenseRepository;
    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final EntityManager entityManager;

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

    private GroupExpenseSplit getSplitForUpdate(
            GroupExpense expense,
            Long splitId) {

        return splitRepository.findByIdForUpdate(splitId)
                .filter(split ->
                        split.getGroupExpense()
                                .getId()
                                .equals(expense.getId()))
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Expense split not found"));
    }

    private BigDecimal requirePositiveShareAmount(GroupExpenseSplit split) {
        if (split.getShareAmount() == null) {
            throw new IllegalArgumentException(
                    "Only positive unpaid shares can be paid");
        }
        BigDecimal exact = split.getShareAmount().setScale(2, RoundingMode.HALF_UP);
        if (exact.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Only positive unpaid shares can be paid");
        }
        return exact;
    }

    private void detachIfManaged(Object entity) {
        if (entityManager != null && entity != null) {
            entityManager.detach(entity);
        }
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
        GroupExpenseSplit split = getSplitForUpdate(expense, splitId);

        if (split.getPaymentStatus() == SplitPaymentStatus.PAID) {
            throw new IllegalArgumentException(
                    "This share is already paid");
        }

        if (split.getUser().getId().equals(expense.getPaidBy().getId())) {
            throw new IllegalArgumentException(
                    "Cannot record cash payment for the expense payer's own share");
        }

        BigDecimal exactAmount = requirePositiveShareAmount(split);
        LocalDateTime now = LocalDateTime.now();

        List<SplitPayment> pending =
                paymentRepository.findBySplitAndStatus(
                        split,
                        PaymentStatus.PENDING);

        List<SplitPayment> lockedPending = new ArrayList<>();
        if (!pending.isEmpty()) {
            if (entityManager != null) {
                entityManager.flush();
            }
            List<SplitPayment> sorted = pending.stream()
                    .sorted(Comparator.comparing(
                            SplitPayment::getId,
                            Comparator.nullsLast(Comparator.naturalOrder())))
                    .toList();
            for (SplitPayment candidate : sorted) {
                if (candidate.getId() == null) {
                    if (candidate.getStatus() == PaymentStatus.PENDING) {
                        lockedPending.add(candidate);
                    }
                    continue;
                }
                detachIfManaged(candidate);
                paymentRepository.findByIdForUpdate(candidate.getId())
                        .filter(locked -> locked.getStatus() == PaymentStatus.PENDING)
                        .ifPresent(lockedPending::add);
            }
        }

        SplitPayment payment;

        if (!lockedPending.isEmpty()) {
            payment = lockedPending.get(0);
            payment.setStatus(PaymentStatus.CONFIRMED);
            payment.setMethod(PaymentMethod.CASH);
            payment.setAmount(exactAmount);
            payment.setReceiver(expense.getPaidBy());
            payment.setPaidAt(now);
            payment.setPendingSplitId(null);

            List<SplitPayment> toSave = new ArrayList<>();
            toSave.add(payment);
            for (int i = 1; i < lockedPending.size(); i++) {
                SplitPayment extra = lockedPending.get(i);
                extra.setStatus(PaymentStatus.REJECTED);
                extra.setPendingSplitId(null);
                toSave.add(extra);
            }
            paymentRepository.saveAll(toSave);
        } else {
            payment = paymentRepository.save(SplitPayment.builder()
                    .group(group)
                    .groupRef(group.getId())
                    .expense(expense)
                    .expenseRef(expense.getId())
                    .split(split)
                    .payer(split.getUser())
                    .receiver(expense.getPaidBy())
                    .amount(exactAmount)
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
        GroupExpenseSplit split = getSplitForUpdate(expense, splitId);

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

        BigDecimal exactAmount = requirePositiveShareAmount(split);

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
                .amount(exactAmount)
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

        SplitPayment initialPayment = paymentRepository.findById(paymentId)
                .filter(existing ->
                        groupId.equals(existing.getGroupRef()))
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Payment request not found"));

        if (!initialPayment.getReceiver().getId().equals(user.getId())) {
            throw new AccessDeniedException(
                    "Only the receiver can update this payment request");
        }

        GroupExpenseSplit initialSplit = initialPayment.getSplit();
        Long splitId = initialSplit == null ? null : initialSplit.getId();

        // Flush any dirty writes from an enclosing transaction before detaching L1 instances
        // so FOR UPDATE reads both same-tx writes and fresh committed DB rows.
        if (entityManager != null) {
            entityManager.flush();
        }
        detachIfManaged(initialSplit);
        detachIfManaged(initialPayment);

        // Lock order: 1. GroupExpenseSplit, 2. SplitPayment
        GroupExpenseSplit lockedSplit = splitId == null
                ? null
                : splitRepository.findByIdForUpdate(splitId).orElse(null);

        SplitPayment payment = paymentRepository.findByIdForUpdate(paymentId)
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

        if (confirm) {
            GroupExpense expense = payment.getExpense();
            if (expense == null
                    || lockedSplit == null
                    || payment.getSplit() == null
                    || !Objects.equals(lockedSplit.getId(), payment.getSplit().getId())
                    || lockedSplit.getGroupExpense() == null
                    || !Objects.equals(lockedSplit.getGroupExpense().getId(), expense.getId())) {
                throw new IllegalArgumentException(
                        "Cannot confirm a payment without an active expense and split");
            }

            if (lockedSplit.getPaymentStatus() == SplitPaymentStatus.PAID) {
                throw new IllegalArgumentException(
                        "This share is already paid");
            }

            BigDecimal shareAmount = requirePositiveShareAmount(lockedSplit);
            if (payment.getAmount() == null) {
                throw new IllegalArgumentException(
                        "Payment amount no longer matches the current share amount");
            }
            BigDecimal paymentAmount = payment.getAmount().setScale(2, RoundingMode.HALF_UP);
            if (paymentAmount.compareTo(shareAmount) != 0) {
                throw new IllegalArgumentException(
                        "Payment amount no longer matches the current share amount");
            }

            LocalDateTime now = LocalDateTime.now();
            payment.setPendingSplitId(null);
            payment.setStatus(PaymentStatus.CONFIRMED);
            payment.setPaidAt(now);

            lockedSplit.setPaymentStatus(SplitPaymentStatus.PAID);
            lockedSplit.setPaidAt(now);
            splitRepository.save(lockedSplit);
        } else {
            payment.setPendingSplitId(null);
            payment.setStatus(PaymentStatus.REJECTED);
        }

        return toResponse(paymentRepository.save(payment));
    }
}
