package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.Expense;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.repository.BudgetRepository;
import com.harsh.expensetracker.repository.ExpenseRepository;
import com.harsh.expensetracker.service.SpendingAnalysisInput;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * Shared loader that fetches a user's three-month expense window and budgets
 * and partitions expenses into current-month, previous-month, and prior-baseline
 * lists so insights and finance chat evaluate identical verified inputs.
 */
final class SpendingAnalysisInputLoader {

    private static final int PRIOR_WINDOW_MONTHS = 3;

    private SpendingAnalysisInputLoader() {
    }

    static SpendingAnalysisInput load(
            ExpenseRepository expenseRepository,
            BudgetRepository budgetRepository,
            User user,
            YearMonth month,
            boolean forceRefresh) {

        YearMonth targetMonth = month != null ? month : YearMonth.now();
        YearMonth previousMonth = targetMonth.minusMonths(1);

        LocalDate windowStart = targetMonth.minusMonths(PRIOR_WINDOW_MONTHS).atDay(1);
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
            if (expense == null || expense.getDate() == null) {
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

        return SpendingAnalysisInput.builder()
                .userId(user.getId())
                .targetMonth(targetMonth)
                .currentMonthExpenses(currentMonthExpenses)
                .previousMonthExpenses(previousMonthExpenses)
                .priorBaselineExpenses(priorBaselineExpenses)
                .budgets(budgets)
                .forceRefresh(forceRefresh)
                .build();
    }
}
