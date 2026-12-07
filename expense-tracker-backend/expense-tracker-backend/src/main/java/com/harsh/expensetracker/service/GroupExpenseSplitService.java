package com.harsh.expensetracker.service;

import com.harsh.expensetracker.dto.DistributionShareRequest;
import com.harsh.expensetracker.entity.GroupExpenseSplit;

import java.math.BigDecimal;
import java.util.List;

public interface GroupExpenseSplitService {

    List<GroupExpenseSplit> getSplits(Long groupId, Long expenseId);

    GroupExpenseSplit addSplit(
            Long groupId,
            Long expenseId,
            Long userId,
            BigDecimal shareAmount
    );

    List<GroupExpenseSplit> saveDistribution(
            Long groupId,
            Long expenseId,
            List<DistributionShareRequest> shares
    );

    void deleteSplit(
            Long groupId,
            Long expenseId,
            Long splitId
    );
}
