package com.harsh.expensetracker.service;

import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.Expense;
import lombok.Builder;
import lombok.Getter;

import java.time.YearMonth;
import java.util.List;

/**
 * Immutable input snapshot passed to a {@link SpendingInsightsProvider}.
 * Keeps data fetching and user isolation separated from analysis logic so
 * alternative providers (including future AI providers) can plug in cleanly.
 */
@Getter
@Builder
public class SpendingAnalysisInput {

    private Long userId;
    private YearMonth targetMonth;
    private List<Expense> currentMonthExpenses;
    private List<Expense> previousMonthExpenses;
    private List<Expense> priorBaselineExpenses;
    private List<Budget> budgets;
    private boolean forceRefresh;
}
