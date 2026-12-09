package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.SpendingInsightsResponse;
import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.Expense;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.repository.BudgetRepository;
import com.harsh.expensetracker.repository.ExpenseRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.SpendingAnalysisInput;
import com.harsh.expensetracker.service.SpendingInsightsProvider;
import com.harsh.expensetracker.service.SpendingInsightsService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SpendingInsightsServiceImpl implements SpendingInsightsService {

    private final ExpenseRepository expenseRepository;
    private final BudgetRepository budgetRepository;
    private final UserRepository userRepository;
    private final SpendingInsightsProvider spendingInsightsProvider;

    private User getLoggedInUser() {
        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        String email = authentication.getName();

        return userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new ResourceNotFoundException("User not found"));
    }

    @Override
    @Transactional(readOnly = true)
    public SpendingInsightsResponse getSpendingInsights(YearMonth month) {
        return getSpendingInsights(month, false);
    }

    @Override
    @Transactional(readOnly = true)
    public SpendingInsightsResponse getSpendingInsights(YearMonth month, boolean refresh) {
        User user = getLoggedInUser();
        YearMonth targetMonth = month != null ? month : YearMonth.now();
        YearMonth previousMonth = targetMonth.minusMonths(1);

        LocalDate windowStart = targetMonth.minusMonths(3).atDay(1);
        LocalDate windowEnd = targetMonth.atEndOfMonth();

        List<Expense> windowExpenses = expenseRepository
                .findByUserAndDateBetweenOrderByDateDescIdDesc(
                        user,
                        windowStart,
                        windowEnd
                );

        List<Expense> currentMonthExpenses = new ArrayList<>();
        List<Expense> previousMonthExpenses = new ArrayList<>();
        List<Expense> priorBaselineExpenses = new ArrayList<>();

        for (Expense expense : windowExpenses) {
            if (expense.getDate() == null) {
                continue;
            }
            YearMonth expenseMonth = YearMonth.from(expense.getDate());
            if (expenseMonth.equals(targetMonth)) {
                currentMonthExpenses.add(expense);
            } else {
                priorBaselineExpenses.add(expense);
                if (expenseMonth.equals(previousMonth)) {
                    previousMonthExpenses.add(expense);
                }
            }
        }

        List<Budget> budgets = budgetRepository.findByUser(user);

        SpendingAnalysisInput input = SpendingAnalysisInput.builder()
                .userId(user.getId())
                .targetMonth(targetMonth)
                .currentMonthExpenses(currentMonthExpenses)
                .previousMonthExpenses(previousMonthExpenses)
                .priorBaselineExpenses(priorBaselineExpenses)
                .budgets(budgets)
                .forceRefresh(refresh)
                .build();

        return spendingInsightsProvider.analyze(input);
    }
}
