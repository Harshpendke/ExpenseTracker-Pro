package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.SettlementResponse;
import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.GroupExpense;
import com.harsh.expensetracker.entity.GroupExpenseSplit;
import com.harsh.expensetracker.entity.SplitPaymentStatus;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.repository.ExpenseGroupRepository;
import com.harsh.expensetracker.repository.GroupExpenseRepository;
import com.harsh.expensetracker.repository.GroupExpenseSplitRepository;
import com.harsh.expensetracker.repository.GroupMemberRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.SettlementService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SettlementServiceImpl implements SettlementService {

    private final ExpenseGroupRepository groupRepository;
    private final GroupExpenseRepository expenseRepository;
    private final GroupExpenseSplitRepository splitRepository;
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
    public List<SettlementResponse> getSettlements(Long groupId) {

        User loggedInUser = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        verifyGroupAccess(group, loggedInUser);

        List<GroupExpense> expenses =
                expenseRepository.findByGroup(group);

        Map<Long, BigDecimal> balances = new HashMap<>();
        Map<Long, User> users = new HashMap<>();

        for (GroupExpense expense : expenses) {

            User paidBy = expense.getPaidBy();

            users.put(paidBy.getId(), paidBy);

            List<GroupExpenseSplit> splits =
                    splitRepository.findByGroupExpense(expense);

            for (GroupExpenseSplit split : splits) {

                if (split.getPaymentStatus() == SplitPaymentStatus.PAID) {
                    continue;
                }

                User user = split.getUser();

                if (user.getId().equals(paidBy.getId())) {
                    continue;
                }

                users.put(user.getId(), user);

                BigDecimal share = split.getShareAmount();

                balances.put(
                        paidBy.getId(),
                        balances.getOrDefault(
                                paidBy.getId(),
                                BigDecimal.ZERO
                        ).add(share)
                );

                balances.put(
                        user.getId(),
                        balances.getOrDefault(
                                user.getId(),
                                BigDecimal.ZERO
                        ).subtract(share)
                );
            }
        }

        List<Long> creditors = new ArrayList<>();
        List<Long> debtors = new ArrayList<>();

        for (Map.Entry<Long, BigDecimal> entry :
                balances.entrySet()) {

            if (entry.getValue().compareTo(BigDecimal.ZERO) > 0) {
                creditors.add(entry.getKey());
            } else if (
                    entry.getValue().compareTo(BigDecimal.ZERO) < 0) {
                debtors.add(entry.getKey());
            }
        }

        List<SettlementResponse> settlements =
                new ArrayList<>();

        for (Long debtorId : debtors) {

            BigDecimal debt =
                    balances.get(debtorId).abs();

            for (Long creditorId : creditors) {

                BigDecimal credit =
                        balances.get(creditorId);

                if (debt.compareTo(BigDecimal.ZERO) <= 0) {
                    break;
                }

                if (credit.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }

                BigDecimal amount =
                        debt.min(credit);

                settlements.add(
                        SettlementResponse.builder()
                                .fromUser(
                                        users.get(debtorId)
                                                .getFullName()
                                )
                                .toUser(
                                        users.get(creditorId)
                                                .getFullName()
                                )
                                .amount(amount)
                                .build()
                );

                debt = debt.subtract(amount);

                balances.put(
                        creditorId,
                        credit.subtract(amount)
                );
            }
        }

        return settlements;
    }
}