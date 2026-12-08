package com.harsh.expensetracker.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;

@Getter
@Builder
@AllArgsConstructor
public class SpendingRecommendation {

    private String type;
    private String severity;
    private String category;
    private String title;
    private String message;
    private BigDecimal potentialMonthlySavings;
}
