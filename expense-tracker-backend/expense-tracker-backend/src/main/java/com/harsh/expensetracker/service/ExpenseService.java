package com.harsh.expensetracker.service;

import com.harsh.expensetracker.dto.ExpenseResponse;
import com.harsh.expensetracker.entity.Expense;

import java.util.List;

public interface ExpenseService {

    List<ExpenseResponse> getAllExpenses();

    ExpenseResponse getExpenseById(Long id);

    ExpenseResponse createExpense(Expense expense);

    ExpenseResponse updateExpense(Long id, Expense expense);

    void deleteExpense(Long id);
}