package com.harsh.expensetracker.service;

import com.harsh.expensetracker.entity.GroupExpenseSplit;

import java.util.List;

public interface GroupExpenseSplitService {

    List<GroupExpenseSplit> getSplits(Long groupId, Long expenseId);

    GroupExpenseSplit addSplit(
            Long groupId,
            Long expenseId,
            Long userId,
            java.math.BigDecimal shareAmount
    );

    void deleteSplit(
            Long groupId,
            Long expenseId,
            Long splitId
    );
}