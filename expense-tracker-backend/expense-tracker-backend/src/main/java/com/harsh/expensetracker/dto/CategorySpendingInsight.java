package com.harsh.expensetracker.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;

@Getter
@Builder
@AllArgsConstructor
public class CategorySpendingInsight {

    private String category;
    private BigDecimal currentMonthAmount;
    private BigDecimal previousMonthAmount;
    private BigDecimal changeAmount;
    private BigDecimal changePercent;
    private BigDecimal percentageOfTotal;
    private int expenseCount;
    private BigDecimal budgetLimit;
    private BigDecimal budgetUsedPercent;
    private boolean unusualIncrease;
}
