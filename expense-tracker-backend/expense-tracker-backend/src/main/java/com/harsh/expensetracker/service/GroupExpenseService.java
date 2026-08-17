package com.harsh.expensetracker.service;

import com.harsh.expensetracker.dto.GroupExpenseResponse;
import com.harsh.expensetracker.entity.GroupExpense;

import java.util.List;

public interface GroupExpenseService {

    List<GroupExpenseResponse> getGroupExpenses(Long groupId);

    GroupExpenseResponse getGroupExpenseById(
            Long groupId,
            Long expenseId
    );

    GroupExpenseResponse createGroupExpense(
            Long groupId,
            GroupExpense expense
    );

    void deleteGroupExpense(
            Long groupId,
            Long expenseId
    );
}