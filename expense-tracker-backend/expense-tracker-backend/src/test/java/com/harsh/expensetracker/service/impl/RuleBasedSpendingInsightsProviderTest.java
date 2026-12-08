package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.CategorySpendingInsight;
import com.harsh.expensetracker.dto.SpendingInsightsResponse;
import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.Expense;
import com.harsh.expensetracker.entity.Role;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.service.SpendingAnalysisInput;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RuleBasedSpendingInsightsProviderTest {

    private RuleBasedSpendingInsightsProvider provider;
    private User user;
    private YearMonth targetMonth;

    @BeforeEach
    void setUp() {
        provider = new RuleBasedSpendingInsightsProvider();
        targetMonth = YearMonth.of(2026, 12);
        user = User.builder()
                .id(1L)
                .fullName("Alice")
                .email("alice@example.com")
                .password("hashed")
                .role(Role.USER)
                .build();
    }

    private Expense expense(String title, String amount, String category, LocalDate date) {
        return Expense.builder()
                .user(user)
                .title(title)
                .amount(new BigDecimal(amount))
                .category(category)
                .date(date)
                .build();
    }

    private Budget budget(String category, String amount) {
        return Budget.builder()
                .user(user)
                .category(category)
                .amount(new BigDecimal(amount))
                .build();
    }

    @Test
    void handlesEmptyExpenseHistoryGracefully() {
        SpendingAnalysisInput input = SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of())
                .previousMonthExpenses(List.of())
                .priorBaselineExpenses(List.of())
                .budgets(List.of())
                .build();

        SpendingInsightsResponse response = provider.analyze(input);

        assertEquals("EXPLAINABLE_RULE_BASED", response.getAnalysisEngine());
        assertFalse(response.isAiEnhanced());
        assertFalse(response.isFallbackUsed());
        assertNull(response.getFallbackReason());
        assertEquals("2026-12", response.getMonth());
        assertFalse(response.isHasExpenses());
        assertFalse(response.isHasHistoricalData());
        assertEquals(0, response.getCurrentMonthExpenseCount());
        assertEquals(new BigDecimal("0.00"), response.getTotalMonthlySpending());
        assertEquals(new BigDecimal("0.00"), response.getPotentialMonthlySavings());
        assertNull(response.getHighestCategory());
        assertTrue(response.getCategoryAnalysis().isEmpty());
        assertTrue(response.getSavingsOpportunities().isEmpty());
        assertEquals("NO_CURRENT_EXPENSES", response.getMonthlyComparison().getTrend());
        assertFalse(response.getMonthlyComparison().isHasPreviousMonthData());
        assertNull(response.getMonthlyComparison().getChangePercent());
        assertFalse(response.getRecommendations().isEmpty());
    }

    @Test
    void handlesInsufficientHistoricalDataGracefully() {
        SpendingAnalysisInput input = SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        expense("Groceries", "3000.00", "Food", LocalDate.of(2026, 12, 5)),
                        expense("Shoes", "1000.00", "Shopping", LocalDate.of(2026, 12, 8))
                ))
                .previousMonthExpenses(List.of())
                .priorBaselineExpenses(List.of())
                .budgets(List.of())
                .build();

        SpendingInsightsResponse response = provider.analyze(input);

        assertTrue(response.isHasExpenses());
        assertFalse(response.isHasHistoricalData());
        assertEquals(new BigDecimal("4000.00"), response.getTotalMonthlySpending());
        assertNotNull(response.getHighestCategory());
        assertEquals("Food", response.getHighestCategory().getCategory());
        assertEquals(new BigDecimal("75.00"), response.getHighestCategory().getPercentageOfTotal());
        assertEquals("INSUFFICIENT_DATA", response.getMonthlyComparison().getTrend());
        assertFalse(response.getMonthlyComparison().isHasPreviousMonthData());
        assertNull(response.getMonthlyComparison().getChangePercent());
        assertTrue(response.getRecommendations().stream()
                .anyMatch(r -> r.getMessage().contains("Previous month has no recorded expenses")));
    }

    @Test
    void computesCategoryPercentagesUnusualIncreaseBudgetWarningsAndSavings() {
        SpendingAnalysisInput input = SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        expense("Dining", "2500.00", "Food", LocalDate.of(2026, 12, 4)),
                        expense("Snacks", "1500.00", "food ", LocalDate.of(2026, 12, 6)),
                        expense("Mall", "5000.00", "Shopping", LocalDate.of(2026, 12, 7)),
                        expense("Misc", "1000.00", null, LocalDate.of(2026, 12, 8))
                ))
                .previousMonthExpenses(List.of(
                        expense("Prev Food", "2000.00", "Food", LocalDate.of(2026, 11, 10)),
                        expense("Prev Shopping", "5000.00", "Shopping", LocalDate.of(2026, 11, 15))
                ))
                .priorBaselineExpenses(List.of())
                .budgets(List.of(
                        budget("Food", "5000.00"),
                        budget("Shopping", "4500.00")
                ))
                .build();

        SpendingInsightsResponse response = provider.analyze(input);

        assertTrue(response.isHasExpenses());
        assertTrue(response.isHasHistoricalData());
        assertEquals(4, response.getCurrentMonthExpenseCount());
        assertEquals(new BigDecimal("10000.00"), response.getTotalMonthlySpending());
        assertEquals("Shopping", response.getHighestCategory().getCategory());
        assertEquals(new BigDecimal("5000.00"), response.getHighestCategory().getAmount());
        assertEquals(new BigDecimal("50.00"), response.getHighestCategory().getPercentageOfTotal());

        assertEquals("INCREASED", response.getMonthlyComparison().getTrend());
        assertEquals(new BigDecimal("7000.00"), response.getMonthlyComparison().getPreviousMonthTotal());
        assertEquals(new BigDecimal("3000.00"), response.getMonthlyComparison().getChangeAmount());
        assertEquals(new BigDecimal("42.86"), response.getMonthlyComparison().getChangePercent());

        CategorySpendingInsight food = response.getCategoryAnalysis().stream()
                .filter(c -> c.getCategory().equals("Food"))
                .findFirst()
                .orElseThrow();
        assertEquals(new BigDecimal("4000.00"), food.getCurrentMonthAmount());
        assertEquals(new BigDecimal("40.00"), food.getPercentageOfTotal());
        assertEquals(new BigDecimal("100.00"), food.getChangePercent());
        assertEquals(new BigDecimal("80.00"), food.getBudgetUsedPercent());
        assertTrue(food.isUnusualIncrease());

        CategorySpendingInsight uncategorized = response.getCategoryAnalysis().stream()
                .filter(c -> c.getCategory().equals("Uncategorized"))
                .findFirst()
                .orElseThrow();
        assertEquals(new BigDecimal("1000.00"), uncategorized.getCurrentMonthAmount());

        assertTrue(response.getRecommendations().stream()
                .anyMatch(r -> "BUDGET_WARNING".equals(r.getType()) && "Food".equals(r.getCategory())));
        assertTrue(response.getRecommendations().stream()
                .anyMatch(r -> "BUDGET_EXCEEDED".equals(r.getType()) && "Shopping".equals(r.getCategory())));
        assertTrue(response.getRecommendations().stream()
                .anyMatch(r -> "UNUSUAL_INCREASE".equals(r.getType()) && "Food".equals(r.getCategory())));

        // Potential savings: Shopping exceeded by 500 + Food increase cut 1000 = 1500
        assertEquals(new BigDecimal("1500.00"), response.getPotentialMonthlySavings());
    }
}
