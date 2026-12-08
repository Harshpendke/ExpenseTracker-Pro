package com.harsh.expensetracker.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.List;

@Getter
@Builder(toBuilder = true)
@AllArgsConstructor
public class SpendingInsightsResponse {

    private String analysisEngine;
    private boolean aiEnhanced;
    private boolean fallbackUsed;
    private String model;
    private String fallbackReason;
    private String month;
    private boolean hasExpenses;
    private boolean hasHistoricalData;
    private int currentMonthExpenseCount;
    private BigDecimal totalMonthlySpending;
    private BigDecimal potentialMonthlySavings;
    private HighestCategoryResponse highestCategory;
    private SpendingComparisonResponse monthlyComparison;
    private List<CategorySpendingInsight> categoryAnalysis;
    private List<SpendingRecommendation> recommendations;
    private List<SpendingRecommendation> savingsOpportunities;
    private AiSpendingNarrative aiNarrative;
}
