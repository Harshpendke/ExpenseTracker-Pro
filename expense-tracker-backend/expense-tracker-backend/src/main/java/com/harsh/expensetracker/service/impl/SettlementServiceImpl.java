package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.SettlementResponse;
import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.GroupExpense;
import com.harsh.expensetracker.entity.GroupExpenseSplit;
import com.harsh.expensetracker.entity.SplitPaymentStatus;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.repository.ExpenseGroupRepository;
import com.harsh.expensetracker.repository.GroupExpenseSplitRepository;
import com.harsh.expensetracker.repository.GroupMemberRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.SettlementService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SettlementServiceImpl implements SettlementService {

    private final ExpenseGroupRepository groupRepository;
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
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<SettlementResponse> getSettlements(Long groupId) {

        User loggedInUser = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        verifyGroupAccess(group, loggedInUser);

        List<GroupExpenseSplit> splits =
                splitRepository.findByGroupWithExpenseAndUsers(group);

        Map<Long, BigDecimal> balances = new HashMap<>();
        Map<Long, User> users = new HashMap<>();

        for (GroupExpenseSplit split : splits) {

            if (split == null || split.getPaymentStatus() == SplitPaymentStatus.PAID) {
                continue;
            }

            GroupExpense expense = split.getGroupExpense();
            if (expense == null
                    || expense.getGroup() == null
                    || !group.getId().equals(expense.getGroup().getId())) {
                continue;
            }

            User paidBy = expense.getPaidBy();
            User user = split.getUser();
            if (paidBy == null || user == null || user.getId().equals(paidBy.getId())) {
                continue;
            }

            if (split.getShareAmount() == null) {
                continue;
            }

            BigDecimal share = split.getShareAmount().setScale(2, RoundingMode.HALF_UP);
            if (share.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            users.putIfAbsent(paidBy.getId(), paidBy);
            users.putIfAbsent(user.getId(), user);

            balances.merge(paidBy.getId(), share, BigDecimal::add);
            balances.merge(user.getId(), share.negate(), BigDecimal::add);
        }

        List<BalanceEntry> creditors = new ArrayList<>();
        List<BalanceEntry> debtors = new ArrayList<>();

        for (Map.Entry<Long, BigDecimal> entry : balances.entrySet()) {
            BigDecimal net = entry.getValue().setScale(2, RoundingMode.HALF_UP);
            if (net.compareTo(BigDecimal.ZERO) > 0) {
                creditors.add(new BalanceEntry(entry.getKey(), net));
            } else if (net.compareTo(BigDecimal.ZERO) < 0) {
                debtors.add(new BalanceEntry(entry.getKey(), net.abs()));
            }
        }

        Comparator<BalanceEntry> deterministicOrder =
                Comparator.comparing(BalanceEntry::getAmount).reversed()
                        .thenComparing(BalanceEntry::getUserId);

        creditors.sort(deterministicOrder);
        debtors.sort(deterministicOrder);

        List<SettlementResponse> settlements = new ArrayList<>();

        // Exact-amount matches first (deterministic by largest amount, then userId)
        for (BalanceEntry debtor : debtors) {
            if (debtor.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            for (BalanceEntry creditor : creditors) {
                if (creditor.getAmount().compareTo(debtor.getAmount()) == 0) {
                    BigDecimal exactAmount = debtor.getAmount().setScale(2, RoundingMode.HALF_UP);
                    settlements.add(SettlementResponse.builder()
                            .fromUser(users.get(debtor.getUserId()).getFullName())
                            .toUser(users.get(creditor.getUserId()).getFullName())
                            .amount(exactAmount)
                            .build());
                    debtor.setAmount(BigDecimal.ZERO);
                    creditor.setAmount(BigDecimal.ZERO);
                    break;
                }
            }
        }

        // Deterministic greedy matching on remaining non-zero balances
        List<BalanceEntry> remainingDebtors = debtors.stream()
                .filter(d -> d.getAmount().compareTo(BigDecimal.ZERO) > 0)
                .sorted(deterministicOrder)
                .toList();
        List<BalanceEntry> remainingCreditors = creditors.stream()
                .filter(c -> c.getAmount().compareTo(BigDecimal.ZERO) > 0)
                .sorted(deterministicOrder)
                .toList();

        int dIdx = 0;
        int cIdx = 0;
        while (dIdx < remainingDebtors.size() && cIdx < remainingCreditors.size()) {
            BalanceEntry debtor = remainingDebtors.get(dIdx);
            BalanceEntry creditor = remainingCreditors.get(cIdx);

            BigDecimal amount = debtor.getAmount()
                    .min(creditor.getAmount())
                    .setScale(2, RoundingMode.HALF_UP);

            if (amount.compareTo(BigDecimal.ZERO) > 0) {
                settlements.add(SettlementResponse.builder()
                        .fromUser(users.get(debtor.getUserId()).getFullName())
                        .toUser(users.get(creditor.getUserId()).getFullName())
                        .amount(amount)
                        .build());
            }

            debtor.setAmount(debtor.getAmount().subtract(amount));
            creditor.setAmount(creditor.getAmount().subtract(amount));

            if (debtor.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                dIdx++;
            }
            if (creditor.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                cIdx++;
            }
        }

        return settlements;
    }

    private static final class BalanceEntry {
        private final Long userId;
        private BigDecimal amount;

        private BalanceEntry(Long userId, BigDecimal amount) {
            this.userId = userId;
            this.amount = amount;
        }

        private Long getUserId() {
            return userId;
        }

        private BigDecimal getAmount() {
            return amount;
        }

        private void setAmount(BigDecimal amount) {
            this.amount = amount;
        }
    }
}