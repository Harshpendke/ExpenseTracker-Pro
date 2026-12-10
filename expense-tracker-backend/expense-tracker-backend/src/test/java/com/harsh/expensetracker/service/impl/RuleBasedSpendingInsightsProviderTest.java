package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.CategorySpendingInsight;
import com.harsh.expensetracker.dto.SpendingInsightsResponse;
import com.harsh.expensetracker.dto.SpendingRecommendation;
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
        assertSavingsConsistent(response);
    }

    @Test
    void exact100PercentBudgetReportsLimitReachedWithoutCutWhileOver100TriggersExceeded() {
        SpendingAnalysisInput exactLimitInput = SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        expense("Groceries", "5500.00", "Food", LocalDate.of(2026, 12, 10))
                ))
                .previousMonthExpenses(List.of())
                .priorBaselineExpenses(List.of())
                .budgets(List.of(budget("Food", "5500.00")))
                .build();

        SpendingInsightsResponse exactResp = provider.analyze(exactLimitInput);

        assertFalse(exactResp.getRecommendations().stream()
                .anyMatch(r -> "BUDGET_EXCEEDED".equals(r.getType())));
        SpendingRecommendation reached = exactResp.getRecommendations().stream()
                .filter(r -> "BUDGET_LIMIT_REACHED".equals(r.getType()))
                .findFirst()
                .orElseThrow();
        assertEquals("WARNING", reached.getSeverity());
        assertEquals(new BigDecimal("0.00"), reached.getPotentialMonthlySavings());
        assertTrue(exactResp.getSavingsOpportunities().isEmpty());
        assertEquals(new BigDecimal("0.00"), exactResp.getPotentialMonthlySavings());

        SpendingAnalysisInput exceededInput = SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        expense("Groceries", "6050.00", "Food", LocalDate.of(2026, 12, 10))
                ))
                .previousMonthExpenses(List.of())
                .priorBaselineExpenses(List.of())
                .budgets(List.of(budget("Food", "5500.00")))
                .build();

        SpendingInsightsResponse exceededResp = provider.analyze(exceededInput);

        SpendingRecommendation exceeded = exceededResp.getRecommendations().stream()
                .filter(r -> "BUDGET_EXCEEDED".equals(r.getType()))
                .findFirst()
                .orElseThrow();
        assertEquals("ALERT", exceeded.getSeverity());
        assertEquals(new BigDecimal("550.00"), exceeded.getPotentialMonthlySavings());
        assertEquals(1, exceededResp.getSavingsOpportunities().size());
        assertEquals(new BigDecimal("550.00"), exceededResp.getPotentialMonthlySavings());
        assertSavingsConsistent(exceededResp);
    }

    @Test
    void preservesSpikeDetectionAsInfoAlertWithoutCutWhenWithinHealthyBudget() {
        SpendingAnalysisInput input = SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        expense("Dining", "3000.00", "Food", LocalDate.of(2026, 12, 8))
                ))
                .previousMonthExpenses(List.of(
                        expense("Prev Dining", "1500.00", "Food", LocalDate.of(2026, 11, 8))
                ))
                .priorBaselineExpenses(List.of())
                .budgets(List.of(budget("Food", "6000.00")))
                .build();

        SpendingInsightsResponse response = provider.analyze(input);

        CategorySpendingInsight food = response.getCategoryAnalysis().get(0);
        assertTrue(food.isUnusualIncrease());
        assertEquals(new BigDecimal("50.00"), food.getBudgetUsedPercent());

        SpendingRecommendation spikeAlert = response.getRecommendations().stream()
                .filter(r -> "UNUSUAL_INCREASE".equals(r.getType()))
                .findFirst()
                .orElseThrow();
        assertEquals("INFO", spikeAlert.getSeverity());
        assertEquals(new BigDecimal("0.00"), spikeAlert.getPotentialMonthlySavings());
        assertTrue(spikeAlert.getMessage().contains("within your"));
        assertTrue(response.getSavingsOpportunities().isEmpty());
        assertEquals(new BigDecimal("0.00"), response.getPotentialMonthlySavings());
    }

    @Test
    void doesNotInvent10PercentCutForTopCategoryWithHealthyHeadroomOrNoOverspending() {
        SpendingAnalysisInput budgetedHealthy = SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        expense("Groceries", "5500.00", "Food", LocalDate.of(2026, 12, 9))
                ))
                .previousMonthExpenses(List.of(
                        expense("Prev Groceries", "5500.00", "Food", LocalDate.of(2026, 11, 9))
                ))
                .priorBaselineExpenses(List.of())
                .budgets(List.of(budget("Food", "10000.00")))
                .build();

        SpendingInsightsResponse budgetedResp = provider.analyze(budgetedHealthy);
        assertTrue(budgetedResp.getSavingsOpportunities().isEmpty());
        assertEquals(new BigDecimal("0.00"), budgetedResp.getPotentialMonthlySavings());

        SpendingAnalysisInput unbudgetedFlat = SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        expense("Groceries", "5500.00", "Food", LocalDate.of(2026, 12, 9))
                ))
                .previousMonthExpenses(List.of(
                        expense("Prev Groceries", "5500.00", "Food", LocalDate.of(2026, 11, 9))
                ))
                .priorBaselineExpenses(List.of())
                .budgets(List.of())
                .build();

        SpendingInsightsResponse unbudgetedResp = provider.analyze(unbudgetedFlat);
        assertTrue(unbudgetedResp.getSavingsOpportunities().isEmpty());
        assertEquals(new BigDecimal("0.00"), unbudgetedResp.getPotentialMonthlySavings());
        assertTrue(unbudgetedResp.getRecommendations().stream()
                .anyMatch(r -> "BUDGET_SUGGESTION".equals(r.getType()) && "Food".equals(r.getCategory())));
    }

    @Test
    void includesPreviousMonthOnlyCategoriesWith100PercentDecreaseAndReconcilesTotals() {
        SpendingAnalysisInput input = SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        expense("Lunch", "1000.00", "Food", LocalDate.of(2026, 12, 5))
                ))
                .previousMonthExpenses(List.of(
                        expense("Flight", "2000.00", "Travel", LocalDate.of(2026, 11, 12)),
                        expense("Prev Lunch", "500.00", "Food", LocalDate.of(2026, 11, 4))
                ))
                .priorBaselineExpenses(List.of())
                .budgets(List.of())
                .build();

        SpendingInsightsResponse response = provider.analyze(input);

        CategorySpendingInsight travel = response.getCategoryAnalysis().stream()
                .filter(c -> "Travel".equals(c.getCategory()))
                .findFirst()
                .orElseThrow();
        assertEquals(new BigDecimal("0.00"), travel.getCurrentMonthAmount());
        assertEquals(new BigDecimal("2000.00"), travel.getPreviousMonthAmount());
        assertEquals(new BigDecimal("-2000.00"), travel.getChangeAmount());
        assertEquals(new BigDecimal("-100.00"), travel.getChangePercent());
        assertEquals(0, travel.getExpenseCount());
        assertFalse(travel.isUnusualIncrease());

        BigDecimal sumCurrent = response.getCategoryAnalysis().stream()
                .map(CategorySpendingInsight::getCurrentMonthAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal sumPrevious = response.getCategoryAnalysis().stream()
                .map(CategorySpendingInsight::getPreviousMonthAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(response.getTotalMonthlySpending(), sumCurrent);
        assertEquals(response.getMonthlyComparison().getPreviousMonthTotal(), sumPrevious);

        // No current-month expenses: highestCategory remains null even when previous-month categories exist
        SpendingInsightsResponse noCurrent = provider.analyze(SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of())
                .previousMonthExpenses(input.getPreviousMonthExpenses())
                .priorBaselineExpenses(List.of())
                .budgets(List.of())
                .build());
        assertNull(noCurrent.getHighestCategory());
        assertEquals(2, noCurrent.getCategoryAnalysis().size());
    }

    @Test
    void computesThreeMonthBaselineAverageIncludingZeroSpendMonths() {
        SpendingAnalysisInput input = SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        expense("Train", "1800.00", "Travel", LocalDate.of(2026, 12, 6))
                ))
                .previousMonthExpenses(List.of())
                .priorBaselineExpenses(List.of(
                        // Outside 3-month window (must be ignored)
                        expense("Old Aug", "9000.00", "Travel", LocalDate.of(2026, 8, 20)),
                        // Inside 3-month window (Sep=3000, Oct=0, Nov=0 -> avg = 1000.00)
                        expense("Sep Trip", "3000.00", "Travel", LocalDate.of(2026, 9, 15)),
                        expense("Oct Food", "500.00", "Food", LocalDate.of(2026, 10, 10)),
                        expense("Nov Food", "500.00", "Food", LocalDate.of(2026, 11, 10))
                ))
                .budgets(List.of())
                .build();

        SpendingInsightsResponse response = provider.analyze(input);

        CategorySpendingInsight travel = response.getCategoryAnalysis().stream()
                .filter(c -> "Travel".equals(c.getCategory()))
                .findFirst()
                .orElseThrow();
        assertTrue(travel.isUnusualIncrease());

        SpendingRecommendation avgAlert = response.getRecommendations().stream()
                .filter(r -> "UNUSUAL_INCREASE".equals(r.getType()) && "Travel".equals(r.getCategory()))
                .findFirst()
                .orElseThrow();
        assertTrue(avgAlert.getMessage().contains("₹1,000"), avgAlert.getMessage());
        assertEquals(new BigDecimal("0.00"), avgAlert.getPotentialMonthlySavings());

        // Delta = 1800 - 1000 = 800; 50% cut = 400.00
        assertEquals(new BigDecimal("400.00"), response.getPotentialMonthlySavings());
        assertSavingsConsistent(response);
    }

    @Test
    void avoidsDuplicateOrConflictingSavingsWhenExceededAndSpikeOverlap() {
        SpendingAnalysisInput input = SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        expense("Mall", "5000.00", "Shopping", LocalDate.of(2026, 12, 7))
                ))
                .previousMonthExpenses(List.of(
                        expense("Prev Mall", "2000.00", "Shopping", LocalDate.of(2026, 11, 7))
                ))
                .priorBaselineExpenses(List.of())
                .budgets(List.of(budget("Shopping", "4500.00")))
                .build();

        SpendingInsightsResponse response = provider.analyze(input);

        assertEquals(1, response.getSavingsOpportunities().size());
        assertEquals(new BigDecimal("500.00"), response.getSavingsOpportunities().get(0).getPotentialMonthlySavings());
        assertEquals(new BigDecimal("500.00"), response.getPotentialMonthlySavings());

        SpendingRecommendation spikeAlert = response.getRecommendations().stream()
                .filter(r -> "UNUSUAL_INCREASE".equals(r.getType()) && "Shopping".equals(r.getCategory()))
                .findFirst()
                .orElseThrow();
        assertEquals(new BigDecimal("0.00"), spikeAlert.getPotentialMonthlySavings());
        assertSavingsConsistent(response);
    }

    @Test
    void capsSpikeSavingsAtRemainingHeadroomAcross80And98PercentAndSuppressesAt100AndAbove100WithSpike() {
        // 1. 80% utilization with spike: 4000 of 5000 (prev 2000 -> 50% spike cut = 1000, headroom = 1000 -> 1000)
        SpendingInsightsResponse at80 = provider.analyze(SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        expense("Food", "4000.00", "Food", LocalDate.of(2026, 12, 8))
                ))
                .previousMonthExpenses(List.of(
                        expense("Prev Food", "2000.00", "Food", LocalDate.of(2026, 11, 8))
                ))
                .priorBaselineExpenses(List.of())
                .budgets(List.of(budget("Food", "5000.00")))
                .build());
        assertEquals(1, at80.getSavingsOpportunities().size());
        assertEquals(new BigDecimal("1000.00"), at80.getSavingsOpportunities().get(0).getPotentialMonthlySavings());
        assertEquals(new BigDecimal("0.00"), at80.getRecommendations().stream()
                .filter(r -> "UNUSUAL_INCREASE".equals(r.getType()))
                .findFirst().orElseThrow().getPotentialMonthlySavings());
        assertSavingsConsistent(at80);

        // 2. 98% utilization with spike: 4900 of 5000 (prev 2000 -> 50% spike cut = 1450, capped at headroom 100.00)
        SpendingInsightsResponse at98 = provider.analyze(SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        expense("Food", "4900.00", "Food", LocalDate.of(2026, 12, 8))
                ))
                .previousMonthExpenses(List.of(
                        expense("Prev Food", "2000.00", "Food", LocalDate.of(2026, 11, 8))
                ))
                .priorBaselineExpenses(List.of())
                .budgets(List.of(budget("Food", "5000.00")))
                .build());
        assertEquals(1, at98.getSavingsOpportunities().size());
        assertEquals(new BigDecimal("100.00"), at98.getSavingsOpportunities().get(0).getPotentialMonthlySavings());
        assertEquals(new BigDecimal("100.00"), at98.getPotentialMonthlySavings());
        assertEquals(new BigDecimal("0.00"), at98.getRecommendations().stream()
                .filter(r -> "UNUSUAL_INCREASE".equals(r.getType()))
                .findFirst().orElseThrow().getPotentialMonthlySavings());
        assertSavingsConsistent(at98);

        // 3. Exactly 100% utilization with spike: 5000 of 5000 (prev 2000 -> BUDGET_LIMIT_REACHED, no spike cut)
        SpendingInsightsResponse at100 = provider.analyze(SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        expense("Food", "5000.00", "Food", LocalDate.of(2026, 12, 8))
                ))
                .previousMonthExpenses(List.of(
                        expense("Prev Food", "2000.00", "Food", LocalDate.of(2026, 11, 8))
                ))
                .priorBaselineExpenses(List.of())
                .budgets(List.of(budget("Food", "5000.00")))
                .build());
        assertTrue(at100.getRecommendations().stream()
                .anyMatch(r -> "BUDGET_LIMIT_REACHED".equals(r.getType())));
        assertFalse(at100.getRecommendations().stream()
                .anyMatch(r -> "BUDGET_EXCEEDED".equals(r.getType())));
        assertTrue(at100.getRecommendations().stream()
                .anyMatch(r -> "UNUSUAL_INCREASE".equals(r.getType())
                        && new BigDecimal("0.00").equals(r.getPotentialMonthlySavings())));
        assertTrue(at100.getSavingsOpportunities().isEmpty());
        assertEquals(new BigDecimal("0.00"), at100.getPotentialMonthlySavings());
        assertSavingsConsistent(at100);

        // 4. Above 100% utilization with spike: 5500 of 5000 (prev 2000 -> actual overage 500 only, no duplicate spike cut)
        SpendingInsightsResponse above100 = provider.analyze(SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        expense("Food", "5500.00", "Food", LocalDate.of(2026, 12, 8))
                ))
                .previousMonthExpenses(List.of(
                        expense("Prev Food", "2000.00", "Food", LocalDate.of(2026, 11, 8))
                ))
                .priorBaselineExpenses(List.of())
                .budgets(List.of(budget("Food", "5000.00")))
                .build());
        assertEquals(1, above100.getSavingsOpportunities().size());
        assertEquals(new BigDecimal("500.00"), above100.getSavingsOpportunities().get(0).getPotentialMonthlySavings());
        assertEquals(new BigDecimal("500.00"), above100.getPotentialMonthlySavings());
        assertTrue(above100.getRecommendations().stream()
                .anyMatch(r -> "BUDGET_EXCEEDED".equals(r.getType())
                        && new BigDecimal("500.00").equals(r.getPotentialMonthlySavings())));
        assertTrue(above100.getRecommendations().stream()
                .anyMatch(r -> "UNUSUAL_INCREASE".equals(r.getType())
                        && new BigDecimal("0.00").equals(r.getPotentialMonthlySavings())));
        assertSavingsConsistent(above100);
    }

    private static void assertSavingsConsistent(SpendingInsightsResponse response) {
        BigDecimal opportunitySum = response.getSavingsOpportunities().stream()
                .map(SpendingRecommendation::getPotentialMonthlySavings)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, java.math.RoundingMode.HALF_UP);
        assertEquals(opportunitySum, response.getPotentialMonthlySavings());
    }
}
