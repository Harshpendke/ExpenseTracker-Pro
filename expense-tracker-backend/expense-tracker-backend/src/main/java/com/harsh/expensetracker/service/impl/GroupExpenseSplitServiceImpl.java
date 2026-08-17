package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.GroupExpense;
import com.harsh.expensetracker.entity.GroupExpenseSplit;
import com.harsh.expensetracker.entity.GroupMember;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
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
import java.util.List;

@Service
@RequiredArgsConstructor
public class GroupExpenseSplitServiceImpl implements GroupExpenseSplitService {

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

    private GroupExpense getExpense(Long groupId, Long expenseId) {

        return expenseRepository.findById(expenseId)
                .filter(expense ->
                        expense.getGroup().getId().equals(groupId))
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Group expense not found"));
    }

    private void verifyGroupAccess(
            ExpenseGroup group,
            User user) {

        boolean isCreator =
                group.getCreatedBy().getId().equals(user.getId());

        boolean isMember =
                memberRepository.existsByGroupAndUser(group, user);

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

        User splitUser = userRepository.findById(userId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "User not found"));

        if (!group.getCreatedBy().getId().equals(splitUser.getId())
                && !memberRepository.existsByGroupAndUser(
                group, splitUser)) {

            throw new ResourceNotFoundException(
                    "User is not a member of this group");
        }

        if (splitRepository.findByGroupExpense(expense)
                .stream()
                .anyMatch(split ->
                        split.getUser().getId()
                                .equals(splitUser.getId()))) {

            throw new RuntimeException(
                    "User already has a split for this expense");
        }

        GroupExpenseSplit split = GroupExpenseSplit.builder()
                .groupExpense(expense)
                .user(splitUser)
                .shareAmount(shareAmount)
                .build();

        return splitRepository.save(split);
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
                                        .equals(expense.getId()))
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Expense split not found"));

        splitRepository.delete(split);
    }
}