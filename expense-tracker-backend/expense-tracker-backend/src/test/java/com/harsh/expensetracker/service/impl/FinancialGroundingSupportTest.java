package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.SpendingComparisonResponse;
import com.harsh.expensetracker.dto.SpendingInsightsResponse;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FinancialGroundingSupportTest {

    private SpendingInsightsResponse sampleInsights(String total, String changeAmount) {
        return SpendingInsightsResponse.builder()
                .totalMonthlySpending(new BigDecimal(total))
                .potentialMonthlySavings(BigDecimal.ZERO)
                .monthlyComparison(SpendingComparisonResponse.builder()
                        .currentMonthTotal(new BigDecimal(total))
                        .previousMonthTotal(new BigDecimal("1000.00"))
                        .changeAmount(new BigDecimal(changeAmount))
                        .build())
                .categoryAnalysis(List.of())
                .recommendations(List.of())
                .savingsOpportunities(List.of())
                .build();
    }

    @Test
    void extractsAllSupportedInrVariantsIncludingNoSpaceInr550AndRs550() {
        assertEquals(List.of(new BigDecimal("550")),
                FinancialGroundingSupport.extractCurrencyAmounts("INR550"));
        assertEquals(List.of(new BigDecimal("550")),
                FinancialGroundingSupport.extractCurrencyAmounts("INR 550"));
        assertEquals(List.of(new BigDecimal("550")),
                FinancialGroundingSupport.extractCurrencyAmounts("Rs550"));
        assertEquals(List.of(new BigDecimal("550")),
                FinancialGroundingSupport.extractCurrencyAmounts("Rs. 550"));
        assertEquals(List.of(new BigDecimal("550")),
                FinancialGroundingSupport.extractCurrencyAmounts("₹550"));
        assertEquals(List.of(new BigDecimal("550")),
                FinancialGroundingSupport.extractCurrencyAmounts("550 INR"));
    }

    @Test
    void handlesNegativeAmountsIndianCommaFormattingAndZero() {
        assertEquals(List.of(new BigDecimal("-550")),
                FinancialGroundingSupport.extractCurrencyAmounts("-₹550"));
        assertEquals(List.of(new BigDecimal("-550")),
                FinancialGroundingSupport.extractCurrencyAmounts("₹-550"));
        assertEquals(List.of(new BigDecimal("125000.50")),
                FinancialGroundingSupport.extractCurrencyAmounts("₹1,25,000.50"));

        SpendingInsightsResponse insights = sampleInsights("125000.50", "-500.00");

        assertTrue(FinancialGroundingSupport.containsUnsupportedCurrencyAmount("Change was -₹550", insights));
        assertTrue(FinancialGroundingSupport.containsUnsupportedCurrencyAmount("Change was ₹-550", insights));
        assertTrue(FinancialGroundingSupport.containsUnsupportedCurrencyAmount("Save INR550", insights));

        assertFalse(FinancialGroundingSupport.containsUnsupportedCurrencyAmount(
                "Total spent is ₹1,25,000.50, change was -₹500 and ₹-500, savings ₹0 and ₹0.00.",
                insights));
    }

    @Test
    void ignoresOrdinaryWordsNumbersPercentagesAndDates() {
        SpendingInsightsResponse insights = sampleInsights("4000.00", "3000.00");

        String nonCurrencyText = "You bought 2 cars 500 in December 2026: 75% and 85.71% across 3 expenses.";
        assertTrue(FinancialGroundingSupport.extractCurrencyAmounts(nonCurrencyText).isEmpty());
        assertFalse(FinancialGroundingSupport.containsUnsupportedCurrencyAmount(nonCurrencyText, insights));
    }
}
