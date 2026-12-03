package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.GroupExpense;
import com.harsh.expensetracker.entity.GroupExpenseSplit;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.exception.UserAlreadyExistsException;
import com.harsh.expensetracker.repository.ExpenseGroupRepository;
import com.harsh.expensetracker.repository.GroupExpenseRepository;
import com.harsh.expensetracker.repository.GroupExpenseSplitRepository;
import com.harsh.expensetracker.repository.GroupMemberRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.GroupExpenseSplitService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class GroupExpenseSplitServiceImpl
        implements GroupExpenseSplitService {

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
    public GroupExpenseSplit addSplit(
            Long groupId,
            Long expenseId,
            Long userId,
            BigDecimal shareAmount) {

        User loggedInUser = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        verifyGroupAccess(group, loggedInUser);

        GroupExpense expense =
                getExpense(groupId, expenseId);

        User splitUser =
                userRepository.findById(userId)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "User not found"));

        /*
         * Make sure the selected user belongs
         * to this group.
         */
        if (!group.getCreatedBy()
                .getId()
                .equals(splitUser.getId())
                && !memberRepository
                .existsByGroupAndUser(
                        group,
                        splitUser)) {

            throw new ResourceNotFoundException(
                    "User is not a member of this group");
        }

        /*
         * Amount validation.
         */
        if (shareAmount == null) {
            throw new IllegalArgumentException(
                    "Share amount is required");
        }

        if (shareAmount.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(
                    "Share amount cannot be negative");
        }

        /*
         * Get existing splits.
         */
        List<GroupExpenseSplit> existingSplits =
                new ArrayList<>(
                        splitRepository.findByGroupExpense(
                                expense));

        /*
         * Do not allow the same person to be
         * added twice.
         */
        boolean alreadyExists =
                existingSplits.stream()
                        .anyMatch(split ->
                                split.getUser()
                                        .getId()
                                        .equals(
                                                splitUser.getId()));

        if (alreadyExists) {
            throw new UserAlreadyExistsException(
                    "User already has a split for this expense");
        }

        BigDecimal expenseAmount =
                expense.getAmount()
                        .setScale(2, RoundingMode.HALF_UP);

        shareAmount =
                shareAmount.setScale(
                        2,
                        RoundingMode.HALF_UP);

        /*
         * The amount entered for the new person
         * is fixed.
         *
         * Example:
         *
         * Expense = 1200
         * Father = 200
         *
         * Remaining = 1000
         */
        if (shareAmount.compareTo(expenseAmount) > 0) {
            throw new IllegalArgumentException(
                    "Share amount cannot be greater than the expense amount");
        }

        BigDecimal remainingAmount =
                expenseAmount.subtract(shareAmount);

        /*
         * Add the new split first.
         */
        GroupExpenseSplit newSplit =
                GroupExpenseSplit.builder()
                        .groupExpense(expense)
                        .user(splitUser)
                        .shareAmount(shareAmount)
                        .build();

        existingSplits.add(newSplit);

        /*
         * If this is the first person,
         * they get the entire expense amount
         * only when no specific amount was entered.
         *
         * Since the user enters the amount,
         * the entered amount is respected.
         *
         * For example:
         * Expense = 1200
         * First person enters 200
         *
         * There are no other people to distribute
         * the remaining 1000 to, so the first person's
         * share becomes 1200.
         */
        if (existingSplits.size() == 1) {

            newSplit.setShareAmount(expenseAmount);

            return splitRepository.save(newSplit);
        }

        /*
         * Existing people share the remaining amount
         * equally.
         *
         * Example:
         *
         * Harsh = 600
         * Test User = 600
         *
         * Add Father = 200
         *
         * Remaining = 1000
         *
         * Harsh = 500
         * Test User = 500
         * Father = 200
         */
        List<GroupExpenseSplit> otherSplits =
                existingSplits.stream()
                        .filter(split ->
                                !split.getUser()
                                        .getId()
                                        .equals(
                                                splitUser.getId()))
                        .toList();

        distributeAmountEqually(
                otherSplits,
                remainingAmount);

        /*
         * Save the new split.
         */
        GroupExpenseSplit savedSplit =
                splitRepository.save(newSplit);

        /*
         * Save the recalculated existing splits.
         */
        splitRepository.saveAll(otherSplits);

        return savedSplit;
    }

    @Override
    public void deleteSplit(
            Long groupId,
            Long expenseId,
            Long splitId) {

        User user = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        verifyGroupAccess(group, user);

        GroupExpense expense =
                getExpense(groupId, expenseId);

        GroupExpenseSplit split =
                splitRepository.findById(splitId)
                        .filter(existing ->
                                existing.getGroupExpense()
                                        .getId()
                                        .equals(
                                                expense.getId()))
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Expense split not found"));

        /*
         * Remove the selected person.
         */
        splitRepository.delete(split);

        /*
         * Get remaining people after deletion.
         */
        List<GroupExpenseSplit> remainingSplits =
                new ArrayList<>(
                        splitRepository.findByGroupExpense(
                                expense));

        /*
         * Redistribute the complete expense equally
         * among the remaining people.
         *
         * Example:
         *
         * Expense = 1200
         *
         * Harsh = 500
         * Test User = 500
         * Father = 200
         *
         * Remove Father
         *
         * Harsh = 600
         * Test User = 600
         */
        if (!remainingSplits.isEmpty()) {

            BigDecimal expenseAmount =
                    expense.getAmount()
                            .setScale(
                                    2,
                                    RoundingMode.HALF_UP);

            distributeAmountEqually(
                    remainingSplits,
                    expenseAmount);

            splitRepository.saveAll(
                    remainingSplits);
        }
    }

    /**
     * Divides an amount equally among all supplied splits.
     *
     * Any rounding difference is added to the first split
     * so that the final total always exactly matches
     * the required amount.
     */
    private void distributeAmountEqually(
            List<GroupExpenseSplit> splits,
            BigDecimal amount) {

        if (splits == null || splits.isEmpty()) {
            return;
        }

        amount =
                amount.setScale(
                        2,
                        RoundingMode.HALF_UP);

        int peopleCount = splits.size();

        BigDecimal[] result =
                amount.divideAndRemainder(
                        BigDecimal.valueOf(
                                peopleCount));

        BigDecimal baseAmount =
                amount.divide(
                        BigDecimal.valueOf(
                                peopleCount),
                        2,
                        RoundingMode.DOWN);

        BigDecimal totalAssigned =
                BigDecimal.ZERO;

        for (int i = 0; i < splits.size(); i++) {

            BigDecimal personAmount =
                    baseAmount;

            if (i == 0) {

                personAmount =
                        amount.subtract(
                                baseAmount.multiply(
                                        BigDecimal.valueOf(
                                                peopleCount - 1)));
            }

            personAmount =
                    personAmount.setScale(
                            2,
                            RoundingMode.HALF_UP);

            splits.get(i)
                    .setShareAmount(personAmount);

            totalAssigned =
                    totalAssigned.add(personAmount);
        }
    }
}