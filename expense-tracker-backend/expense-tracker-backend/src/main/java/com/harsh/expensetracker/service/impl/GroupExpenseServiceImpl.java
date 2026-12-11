package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.GroupExpenseResponse;
import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.GroupExpense;
import com.harsh.expensetracker.entity.GroupExpenseSplit;
import com.harsh.expensetracker.entity.PaymentStatus;
import com.harsh.expensetracker.entity.SplitPayment;
import com.harsh.expensetracker.entity.SplitPaymentStatus;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.AccessDeniedException;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.repository.ExpenseGroupRepository;
import com.harsh.expensetracker.repository.GroupExpenseRepository;
import com.harsh.expensetracker.repository.GroupExpenseSplitRepository;
import com.harsh.expensetracker.repository.GroupMemberRepository;
import com.harsh.expensetracker.repository.SplitPaymentRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.GroupExpenseService;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class GroupExpenseServiceImpl implements GroupExpenseService {

    private final GroupExpenseRepository groupExpenseRepository;
    private final GroupExpenseSplitRepository groupExpenseSplitRepository;
    private final ExpenseGroupRepository expenseGroupRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final SplitPaymentRepository splitPaymentRepository;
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

        return expenseGroupRepository.findById(groupId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Expense group not found"));
    }

    private void verifyMember(
            ExpenseGroup group,
            User user) {

        boolean isCreator =
                group.getCreatedBy().getId()
                        .equals(user.getId());

        boolean isMember =
                groupMemberRepository
                        .existsByGroupAndUser(group, user);

        if (!isCreator && !isMember) {
            throw new ResourceNotFoundException(
                    "Expense group not found");
        }
    }

    private GroupExpenseResponse toResponse(
            GroupExpense expense) {

        return GroupExpenseResponse.builder()
                .id(expense.getId())
                .groupId(expense.getGroup().getId())
                .paidById(expense.getPaidBy().getId())
                .paidByName(expense.getPaidBy().getFullName())
                .title(expense.getTitle())
                .amount(expense.getAmount())
                .category(expense.getCategory())
                .description(expense.getDescription())
                .date(expense.getDate())
                .createdAt(expense.getCreatedAt())
                .build();
    }

    @Override
    public List<GroupExpenseResponse> getGroupExpenses(
            Long groupId) {

        User user = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        verifyMember(group, user);

        return groupExpenseRepository.findByGroup(group)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    public GroupExpenseResponse getGroupExpenseById(
            Long groupId,
            Long expenseId) {

        User user = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        verifyMember(group, user);

        GroupExpense expense =
                groupExpenseRepository.findById(expenseId)
                        .filter(existing ->
                                existing.getGroup()
                                        .getId()
                                        .equals(groupId))
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Group expense not found"));

        return toResponse(expense);
    }

    @Override
    public GroupExpenseResponse createGroupExpense(
            Long groupId,
            GroupExpense expense) {

        User user = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        verifyMember(group, user);

        expense.setGroup(group);
        expense.setPaidBy(user);

        GroupExpense savedExpense =
                groupExpenseRepository.save(expense);

        return toResponse(savedExpense);
    }

    @Override
    @Transactional
    public void deleteGroupExpense(
            Long groupId,
            Long expenseId) {

        User user = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        verifyMember(group, user);

        GroupExpense expense =
                groupExpenseRepository.findById(expenseId)
                        .filter(existing ->
                                existing.getGroup()
                                        .getId()
                                        .equals(groupId))
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Group expense not found"));

        boolean isCreator =
                group.getCreatedBy().getId().equals(user.getId());
        boolean isPayer =
                expense.getPaidBy().getId().equals(user.getId());

        if (!isCreator && !isPayer) {
            throw new AccessDeniedException(
                    "Only the group creator or expense payer can delete this shared expense");
        }

        List<GroupExpenseSplit> initialSplits =
                new ArrayList<>(groupExpenseSplitRepository.findByGroupExpense(expense));

        List<Long> sortedSplitIds = initialSplits.stream()
                .map(GroupExpenseSplit::getId)
                .filter(Objects::nonNull)
                .sorted()
                .toList();

        if (entityManager != null && !sortedSplitIds.isEmpty()) {
            entityManager.flush();
        }
        for (GroupExpenseSplit split : initialSplits) {
            if (entityManager != null && split.getId() != null) {
                entityManager.detach(split);
            }
        }

        // Lock order: 1. GroupExpenseSplit (ascending ID), 2. SplitPayment (ascending ID)
        List<GroupExpenseSplit> lockedSplits = new ArrayList<>();
        for (Long splitId : sortedSplitIds) {
            groupExpenseSplitRepository.findByIdForUpdate(splitId)
                    .ifPresent(lockedSplits::add);
        }

        List<SplitPayment> candidatePayments = new ArrayList<>();
        for (GroupExpenseSplit split : lockedSplits) {
            candidatePayments.addAll(splitPaymentRepository.findBySplit(split));
        }

        List<Long> sortedPaymentIds = candidatePayments.stream()
                .map(SplitPayment::getId)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();

        if (entityManager != null && !sortedPaymentIds.isEmpty()) {
            entityManager.flush();
        }
        for (SplitPayment payment : candidatePayments) {
            if (entityManager != null && payment.getId() != null) {
                entityManager.detach(payment);
            }
        }

        List<SplitPayment> lockedPayments = new ArrayList<>();
        for (Long paymentId : sortedPaymentIds) {
            splitPaymentRepository.findByIdForUpdate(paymentId)
                    .ifPresent(lockedPayments::add);
        }

        boolean hasConfirmedPayments =
                lockedPayments.stream()
                        .anyMatch(payment -> payment.getStatus() == PaymentStatus.CONFIRMED)
                        || splitPaymentRepository.existsByExpenseRefAndStatus(
                                expense.getId(),
                                PaymentStatus.CONFIRMED);
        boolean hasPaidSplits =
                lockedSplits.stream()
                        .anyMatch(split -> split.getPaymentStatus() == SplitPaymentStatus.PAID)
                        || groupExpenseSplitRepository.existsByGroupExpenseAndPaymentStatus(
                                expense,
                                SplitPaymentStatus.PAID);

        if (hasConfirmedPayments || hasPaidSplits) {
            throw new IllegalArgumentException(
                    "Cannot delete a shared expense with confirmed or paid shares");
        }

        boolean hasPendingPayments =
                lockedPayments.stream()
                        .anyMatch(payment -> payment.getStatus() == PaymentStatus.PENDING)
                        || splitPaymentRepository.existsByExpenseRefAndStatus(
                                expense.getId(),
                                PaymentStatus.PENDING);

        if (hasPendingPayments || candidatePayments.isEmpty()) {
            splitPaymentRepository.rejectPendingForExpense(
                    expense.getId(),
                    PaymentStatus.PENDING,
                    PaymentStatus.REJECTED);
        }
        splitPaymentRepository.detachSplitsForExpense(expense.getId());
        splitPaymentRepository.detachExpense(expense.getId());
        groupExpenseSplitRepository.deleteByGroupExpense(expense);
        groupExpenseRepository.delete(expense);
    }
}