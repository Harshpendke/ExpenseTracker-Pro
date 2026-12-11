package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.DistributionShareRequest;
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
import com.harsh.expensetracker.service.GroupExpenseSplitService;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class GroupExpenseSplitServiceImpl
        implements GroupExpenseSplitService {

    private final GroupExpenseSplitRepository splitRepository;
    private final GroupExpenseRepository expenseRepository;
    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final SplitPaymentRepository paymentRepository;
    private final EntityManager entityManager;

    private User getLoggedInUser() {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        String email = authentication.getName();

        return userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "User not found"));
    }

    private ExpenseGroup getGroup(Long groupId) {

        return groupRepository.findById(groupId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Expense group not found"));
    }

    private GroupExpense getExpense(
            Long groupId,
            Long expenseId) {

        return expenseRepository.findById(expenseId)
                .filter(expense ->
                        expense.getGroup().getId()
                                .equals(groupId))
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Group expense not found"));
    }

    private void verifyGroupAccess(
            ExpenseGroup group,
            User user) {

        boolean isCreator =
                group.getCreatedBy()
                        .getId()
                        .equals(user.getId());

        boolean isMember =
                memberRepository
                        .existsByGroupAndUser(group, user);

        if (!isCreator && !isMember) {
            throw new ResourceNotFoundException(
                    "Expense group not found");
        }
    }

    private void verifyCreator(ExpenseGroup group, User user) {

        if (!group.getCreatedBy().getId().equals(user.getId())) {
            throw new AccessDeniedException(
                    "Only the group creator can modify this distribution");
        }
    }

    private void ensureParticipant(ExpenseGroup group, User participant) {

        boolean isCreator =
                group.getCreatedBy()
                        .getId()
                        .equals(participant.getId());

        boolean isMember =
                memberRepository
                        .existsByGroupAndUser(group, participant);

        if (!isCreator && !isMember) {
            throw new ResourceNotFoundException(
                    "User is not a member of this group");
        }
    }

    private BigDecimal money(BigDecimal amount) {

        if (amount == null) {
            throw new IllegalArgumentException(
                    "Share amount is required");
        }

        if (amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(
                    "Share amount cannot be negative");
        }

        if (amount.scale() > 2) {
            throw new IllegalArgumentException(
                    "Share amount must have at most two decimal places");
        }

        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    private boolean isPaid(GroupExpenseSplit split) {
        return split.getPaymentStatus() == SplitPaymentStatus.PAID;
    }

    private void releaseUnpaidSplit(GroupExpenseSplit split) {

        List<SplitPayment> payments =
                new ArrayList<>(paymentRepository.findBySplit(split));

        for (SplitPayment payment : payments) {

            if (payment.getStatus() == PaymentStatus.PENDING) {
                payment.setStatus(PaymentStatus.REJECTED);
                payment.setPendingSplitId(null);
            }

            payment.setSplit(null);
        }

        if (!payments.isEmpty()) {
            paymentRepository.saveAll(payments);
        }

        splitRepository.delete(split);
    }

    private void updatePendingAmount(
            GroupExpenseSplit split,
            BigDecimal amount) {

        List<SplitPayment> pending =
                paymentRepository.findBySplitAndStatus(
                        split,
                        PaymentStatus.PENDING);

        if (pending.isEmpty()) {
            return;
        }

        if (entityManager != null) {
            entityManager.flush();
        }

        List<SplitPayment> lockedPending = new ArrayList<>();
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
            if (entityManager != null) {
                entityManager.detach(candidate);
            }
            paymentRepository.findByIdForUpdate(candidate.getId())
                    .filter(locked -> locked.getStatus() == PaymentStatus.PENDING)
                    .ifPresent(lockedPending::add);
        }

        for (SplitPayment payment : lockedPending) {
            if (amount.compareTo(BigDecimal.ZERO) <= 0) {
                payment.setStatus(PaymentStatus.REJECTED);
                payment.setPendingSplitId(null);
            } else {
                payment.setAmount(amount);
            }
        }

        if (!lockedPending.isEmpty()) {
            paymentRepository.saveAll(lockedPending);
        }
    }

    @Override
    public List<GroupExpenseSplit> getSplits(
            Long groupId,
            Long expenseId) {

        User user = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        verifyGroupAccess(group, user);

        GroupExpense expense =
                getExpense(groupId, expenseId);

        return splitRepository.findByGroupExpense(expense);
    }

    @Override
    @Transactional
    public GroupExpenseSplit addSplit(
            Long groupId,
            Long expenseId,
            Long userId,
            BigDecimal shareAmount) {

        User loggedInUser = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        verifyCreator(group, loggedInUser);

        GroupExpense expense =
                getExpense(groupId, expenseId);

        User splitUser =
                userRepository.findById(userId)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "User not found"));

        ensureParticipant(group, splitUser);

        BigDecimal exactAmount = money(shareAmount);

        List<GroupExpenseSplit> existingSplits =
                splitRepository.findByGroupExpense(expense);

        boolean alreadyExists = existingSplits.stream()
                .anyMatch(split ->
                        split.getUser()
                                .getId()
                                .equals(splitUser.getId()));

        if (alreadyExists) {
            throw new IllegalArgumentException(
                    "User already has a split for this expense");
        }

        BigDecimal allocated = existingSplits.stream()
                .map(GroupExpenseSplit::getShareAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal expenseTotal = expense.getAmount()
                .setScale(2, RoundingMode.HALF_UP);

        if (allocated.add(exactAmount).compareTo(expenseTotal) > 0) {
            BigDecimal remaining = expenseTotal
                    .subtract(allocated)
                    .max(BigDecimal.ZERO)
                    .setScale(2, RoundingMode.HALF_UP);
            throw new IllegalArgumentException(
                    "Share exceeds remaining unallocated amount of "
                            + remaining.toPlainString());
        }

        GroupExpenseSplit newSplit =
                GroupExpenseSplit.builder()
                        .groupExpense(expense)
                        .user(splitUser)
                        .shareAmount(exactAmount)
                        .paymentStatus(SplitPaymentStatus.UNPAID)
                        .build();

        return splitRepository.save(newSplit);
    }

    @Override
    @Transactional
    public List<GroupExpenseSplit> saveDistribution(
            Long groupId,
            Long expenseId,
            List<DistributionShareRequest> shares) {

        User leader = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        verifyCreator(group, leader);

        GroupExpense expense = getExpense(groupId, expenseId);

        if (shares == null || shares.isEmpty()) {
            throw new IllegalArgumentException(
                    "At least one share is required");
        }

        List<GroupExpenseSplit> initialSplits =
                new ArrayList<>(
                        splitRepository.findByGroupExpense(expense));

        List<Long> sortedIds = initialSplits.stream()
                .map(GroupExpenseSplit::getId)
                .filter(Objects::nonNull)
                .sorted()
                .toList();

        if (entityManager != null && !sortedIds.isEmpty()) {
            entityManager.flush();
        }

        for (GroupExpenseSplit split : initialSplits) {
            if (entityManager != null && split.getId() != null) {
                entityManager.detach(split);
            }
        }

        List<GroupExpenseSplit> existing = new ArrayList<>();
        for (Long splitId : sortedIds) {
            existing.add(splitRepository.findByIdForUpdate(splitId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Expense split not found")));
        }
        for (GroupExpenseSplit split : initialSplits) {
            if (split.getId() == null) {
                existing.add(split);
            }
        }

        Map<Long, GroupExpenseSplit> byUserId = new LinkedHashMap<>();

        for (GroupExpenseSplit split : existing) {
            byUserId.put(split.getUser().getId(), split);
        }

        Map<Long, BigDecimal> requested = new LinkedHashMap<>();

        for (DistributionShareRequest share : shares) {

            if (share == null || share.getUserId() == null) {
                throw new IllegalArgumentException(
                        "User is required");
            }

            if (requested.containsKey(share.getUserId())) {
                throw new IllegalArgumentException(
                        "Duplicate participant");
            }

            BigDecimal amount = money(share.getShareAmount());
            GroupExpenseSplit existingSplit = byUserId.get(share.getUserId());

            if (existingSplit != null && isPaid(existingSplit)) {
                // Preserve already-settled shares even if their owner left the group;
                // modification of PAID amounts is rejected after total validation below.
                requested.put(share.getUserId(), amount);
                continue;
            }

            User participant =
                    userRepository.findById(share.getUserId())
                            .orElseThrow(() ->
                                    new ResourceNotFoundException(
                                            "User not found"));

            ensureParticipant(group, participant);

            requested.put(share.getUserId(), amount);
        }

        BigDecimal total = requested.values()
                .stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal expected = expense.getAmount()
                .setScale(2, RoundingMode.HALF_UP);

        if (total.compareTo(expected) != 0) {
            throw new IllegalArgumentException(
                    "Shares must total the expense amount of "
                            + expected.toPlainString());
        }

        for (GroupExpenseSplit split : existing) {

            Long userId = split.getUser().getId();
            BigDecimal amount = requested.get(userId);

            if (amount == null) {

                if (isPaid(split)) {
                    throw new IllegalArgumentException(
                            "Paid shares cannot be removed");
                }

                releaseUnpaidSplit(split);
                continue;
            }

            BigDecimal current = split.getShareAmount()
                    .setScale(2, RoundingMode.HALF_UP);

            if (isPaid(split)) {

                if (current.compareTo(amount) != 0) {
                    throw new IllegalArgumentException(
                            "Paid shares cannot be changed");
                }

                continue;
            }

            if (current.compareTo(amount) != 0) {
                split.setShareAmount(amount);
                splitRepository.save(split);
                updatePendingAmount(split, amount);
            }
        }

        for (Map.Entry<Long, BigDecimal> entry : requested.entrySet()) {

            if (byUserId.containsKey(entry.getKey())) {
                continue;
            }

            User participant =
                    userRepository.findById(entry.getKey())
                            .orElseThrow(() ->
                                    new ResourceNotFoundException(
                                            "User not found"));

            splitRepository.save(
                    GroupExpenseSplit.builder()
                            .groupExpense(expense)
                            .user(participant)
                            .shareAmount(entry.getValue())
                            .paymentStatus(SplitPaymentStatus.UNPAID)
                            .build());
        }

        splitRepository.flush();

        return splitRepository.findByGroupExpense(expense);
    }

    @Override
    @Transactional
    public void deleteSplit(
            Long groupId,
            Long expenseId,
            Long splitId) {

        User user = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        verifyCreator(group, user);

        GroupExpense expense =
                getExpense(groupId, expenseId);

        GroupExpenseSplit split =
                splitRepository.findById(splitId)
                        .filter(existing ->
                                existing.getGroupExpense()
                                        .getId()
                                        .equals(expense.getId()))
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Expense split not found"));

        if (isPaid(split)) {
            throw new IllegalArgumentException(
                    "Paid shares cannot be removed");
        }

        throw new IllegalArgumentException(
                "Save an updated distribution whose shares still total the expense amount");
    }
}
