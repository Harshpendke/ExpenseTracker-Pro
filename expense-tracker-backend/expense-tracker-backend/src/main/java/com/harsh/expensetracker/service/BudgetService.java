package com.harsh.expensetracker.service;

import com.harsh.expensetracker.dto.BudgetResponse;
import com.harsh.expensetracker.dto.BudgetSummaryResponse;
import com.harsh.expensetracker.entity.Budget;

import java.time.YearMonth;
import java.util.List;

public interface BudgetService {

    List<BudgetResponse> getAllBudgets();

    BudgetResponse getBudgetById(Long id);

    BudgetResponse createBudget(Budget budget);

    BudgetResponse updateBudget(Long id, Budget budget);

    void deleteBudget(Long id);

    BudgetSummaryResponse getBudgetSummary(Long id);

    BudgetSummaryResponse getBudgetSummary(Long id, YearMonth month);
}