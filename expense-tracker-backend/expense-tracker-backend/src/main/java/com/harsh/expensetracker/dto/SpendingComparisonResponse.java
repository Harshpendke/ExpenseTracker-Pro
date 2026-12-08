package com.harsh.expensetracker.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;

@Getter
@Builder
@AllArgsConstructor
public class SpendingComparisonResponse {

    private String currentMonth;
    private String previousMonth;
    private BigDecimal currentMonthTotal;
    private BigDecimal previousMonthTotal;
    private BigDecimal changeAmount;
    private BigDecimal changePercent;
    private boolean hasPreviousMonthData;
    private String trend;
}
