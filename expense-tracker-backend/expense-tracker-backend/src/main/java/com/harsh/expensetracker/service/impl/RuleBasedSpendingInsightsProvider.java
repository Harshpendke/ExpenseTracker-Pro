package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.CategorySpendingInsight;
import com.harsh.expensetracker.dto.HighestCategoryResponse;
import com.harsh.expensetracker.dto.SpendingComparisonResponse;
import com.harsh.expensetracker.dto.SpendingInsightsResponse;
import com.harsh.expensetracker.dto.SpendingRecommendation;
import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.Expense;
import com.harsh.expensetracker.service.SpendingAnalysisInput;
import com.harsh.expensetracker.service.SpendingInsightsProvider;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Cost-free, deterministic spending analysis engine using actual expense and
 * budget records. Produces explainable monthly metrics and saving suggestions
 * without external API dependencies.
 */
@Component
public class RuleBasedSpendingInsightsProvider implements SpendingInsightsProvider {

    public static final String ENGINE_ID = "EXPLAINABLE_RULE_BASED";

    private static final int BASELINE_WINDOW_MONTHS = 3;
    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal UNUSUAL_INCREASE_PERCENT = BigDecimal.valueOf(25);
    private static final BigDecimal UNUSUAL_INCREASE_MIN_DELTA = BigDecimal.valueOf(100);
    private static final BigDecimal BUDGET_WARNING_PERCENT = BigDecimal.valueOf(80);
    private static final BigDecimal BUDGET_EXCEEDED_PERCENT = BigDecimal.valueOf(100);
    private static final BigDecimal OVERALL_INCREASE_ALERT_PERCENT = BigDecimal.valueOf(15);
    private static final BigDecimal OVERALL_DECREASE_POSITIVE_PERCENT = BigDecimal.valueOf(-10);
    private static final BigDecimal TREND_STABLE_BAND_PERCENT = BigDecimal.valueOf(5);

    @Override
    public SpendingInsightsResponse analyze(SpendingAnalysisInput input) {
        SpendingAnalysisInput safeInput = input != null
                ? input
                : SpendingAnalysisInput.builder().build();
        YearMonth currentMonth = safeInput.getTargetMonth() != null
                ? safeInput.getTargetMonth()
                : YearMonth.now();
        YearMonth previousMonth = currentMonth.minusMonths(1);

        List<Expense> currentExpenses = safeList(safeInput.getCurrentMonthExpenses());
        List<Expense> previousExpenses = safeList(safeInput.getPreviousMonthExpenses());
        List<Expense> baselineExpenses = safeList(safeInput.getPriorBaselineExpenses());
        List<Budget> budgets = safeList(safeInput.getBudgets());

        BigDecimal currentTotal = sumExpenses(currentExpenses);
        BigDecimal previousTotal = sumExpenses(previousExpenses);
        boolean hasExpenses = !currentExpenses.isEmpty();
        boolean hasPreviousData = !previousExpenses.isEmpty() && previousTotal.compareTo(BigDecimal.ZERO) > 0;
        boolean hasHistoricalData = hasPreviousData || !baselineExpenses.isEmpty();

        SpendingComparisonResponse comparison = buildComparison(
                currentMonth,
                previousMonth,
                currentTotal,
                previousTotal,
                hasExpenses,
                hasPreviousData
        );

        Map<String, CategoryAccumulator> currentByCategory = aggregateByCategory(currentExpenses);
        Map<String, CategoryAccumulator> previousByCategory = aggregateByCategory(previousExpenses);
        Map<String, BigDecimal> baselineAverageByCategory = computeBaselineMonthlyAverages(
                baselineExpenses,
                currentMonth
        );
        Map<String, Budget> budgetByKey = indexBudgets(budgets);

        List<CategorySpendingInsight> categoryAnalysis = buildCategoryAnalysis(
                currentTotal,
                currentByCategory,
                previousByCategory,
                baselineAverageByCategory,
                budgetByKey
        );

        HighestCategoryResponse highestCategory =
                !hasExpenses
                        || categoryAnalysis.isEmpty()
                        || categoryAnalysis.get(0).getCurrentMonthAmount().compareTo(BigDecimal.ZERO) <= 0
                ? null
                : HighestCategoryResponse.builder()
                        .category(categoryAnalysis.get(0).getCategory())
                        .amount(categoryAnalysis.get(0).getCurrentMonthAmount())
                        .percentageOfTotal(categoryAnalysis.get(0).getPercentageOfTotal())
                        .expenseCount(categoryAnalysis.get(0).getExpenseCount())
                        .build();

        List<SpendingRecommendation> recommendations = new ArrayList<>();
        List<SpendingRecommendation> savingsOpportunities = new ArrayList<>();

        populateRecommendations(
                currentMonth,
                previousMonth,
                hasExpenses,
                hasPreviousData,
                hasHistoricalData,
                currentTotal,
                previousTotal,
                comparison,
                highestCategory,
                categoryAnalysis,
                baselineAverageByCategory,
                recommendations,
                savingsOpportunities
        );

        BigDecimal potentialMonthlySavings = calculateTotalPotentialSavings(
                savingsOpportunities,
                currentTotal
        );

        return SpendingInsightsResponse.builder()
                .analysisEngine(ENGINE_ID)
                .aiEnhanced(false)
                .fallbackUsed(false)
                .model(null)
                .fallbackReason(null)
                .month(currentMonth.toString())
                .hasExpenses(hasExpenses)
                .hasHistoricalData(hasHistoricalData)
                .currentMonthExpenseCount(currentExpenses.size())
                .totalMonthlySpending(currentTotal)
                .potentialMonthlySavings(potentialMonthlySavings)
                .highestCategory(highestCategory)
                .monthlyComparison(comparison)
                .categoryAnalysis(categoryAnalysis)
                .recommendations(recommendations)
                .savingsOpportunities(savingsOpportunities)
                .aiNarrative(null)
                .build();
    }

    private SpendingComparisonResponse buildComparison(
            YearMonth currentMonth,
            YearMonth previousMonth,
            BigDecimal currentTotal,
            BigDecimal previousTotal,
            boolean hasExpenses,
            boolean hasPreviousData) {

        BigDecimal changeAmount = currentTotal.subtract(previousTotal).setScale(2, RoundingMode.HALF_UP);
        BigDecimal changePercent = null;
        if (hasPreviousData) {
            changePercent = calculatePercentage(changeAmount, previousTotal);
        }

        String trend;
        if (!hasExpenses) {
            trend = "NO_CURRENT_EXPENSES";
        } else if (!hasPreviousData || changePercent == null) {
            trend = "INSUFFICIENT_DATA";
        } else if (changePercent.compareTo(TREND_STABLE_BAND_PERCENT) > 0) {
            trend = "INCREASED";
        } else if (changePercent.compareTo(TREND_STABLE_BAND_PERCENT.negate()) < 0) {
            trend = "DECREASED";
        } else {
            trend = "STABLE";
        }

        return SpendingComparisonResponse.builder()
                .currentMonth(currentMonth.toString())
                .previousMonth(previousMonth.toString())
                .currentMonthTotal(currentTotal)
                .previousMonthTotal(previousTotal)
                .changeAmount(changeAmount)
                .changePercent(changePercent)
                .hasPreviousMonthData(hasPreviousData)
                .trend(trend)
                .build();
    }

    private List<CategorySpendingInsight> buildCategoryAnalysis(
            BigDecimal currentTotal,
            Map<String, CategoryAccumulator> currentByCategory,
            Map<String, CategoryAccumulator> previousByCategory,
            Map<String, BigDecimal> baselineAverageByCategory,
            Map<String, Budget> budgetByKey) {

        Set<String> allKeys = new LinkedHashSet<>(currentByCategory.keySet());
        allKeys.addAll(previousByCategory.keySet());

        List<CategorySpendingInsight> results = new ArrayList<>();

        for (String key : allKeys) {
            CategoryAccumulator currentAcc = currentByCategory.get(key);
            CategoryAccumulator previousAcc = previousByCategory.get(key);
            Budget budget = budgetByKey.get(key);

            String fallbackDisplay = currentAcc != null
                    ? currentAcc.displayName
                    : previousAcc.displayName;
            String displayCategory = budget != null && budget.getCategory() != null && !budget.getCategory().isBlank()
                    ? budget.getCategory().trim()
                    : fallbackDisplay;

            BigDecimal currentAmount = currentAcc != null
                    ? currentAcc.total.setScale(2, RoundingMode.HALF_UP)
                    : ZERO_MONEY;
            BigDecimal previousAmount = previousAcc != null
                    ? previousAcc.total.setScale(2, RoundingMode.HALF_UP)
                    : ZERO_MONEY;

            BigDecimal changeAmount = currentAmount.subtract(previousAmount).setScale(2, RoundingMode.HALF_UP);
            BigDecimal changePercent = previousAmount.compareTo(BigDecimal.ZERO) > 0
                    ? calculatePercentage(changeAmount, previousAmount)
                    : null;

            BigDecimal percentageOfTotal = currentTotal.compareTo(BigDecimal.ZERO) > 0
                    ? calculatePercentage(currentAmount, currentTotal)
                    : ZERO_MONEY;

            BigDecimal budgetLimit = null;
            BigDecimal budgetUsedPercent = null;
            if (budget != null && budget.getAmount() != null && budget.getAmount().compareTo(BigDecimal.ZERO) > 0) {
                budgetLimit = budget.getAmount().setScale(2, RoundingMode.HALF_UP);
                budgetUsedPercent = calculatePercentage(currentAmount, budgetLimit);
            }

            boolean unusualIncrease = currentAmount.compareTo(BigDecimal.ZERO) > 0
                    && isUnusualIncrease(
                            currentAmount,
                            previousAmount,
                            changeAmount,
                            changePercent,
                            baselineAverageByCategory.get(key)
                    );

            results.add(CategorySpendingInsight.builder()
                    .category(displayCategory)
                    .currentMonthAmount(currentAmount)
                    .previousMonthAmount(previousAmount)
                    .changeAmount(changeAmount)
                    .changePercent(changePercent)
                    .percentageOfTotal(percentageOfTotal)
                    .expenseCount(currentAcc != null ? currentAcc.count : 0)
                    .budgetLimit(budgetLimit)
                    .budgetUsedPercent(budgetUsedPercent)
                    .unusualIncrease(unusualIncrease)
                    .build());
        }

        results.sort(
                Comparator.comparing(CategorySpendingInsight::getCurrentMonthAmount).reversed()
                        .thenComparing(Comparator.comparing(CategorySpendingInsight::getPreviousMonthAmount).reversed())
        );
        return results;
    }

    private boolean isUnusualIncrease(
            BigDecimal currentAmount,
            BigDecimal previousAmount,
            BigDecimal changeAmount,
            BigDecimal changePercent,
            BigDecimal baselineAverage) {

        if (previousAmount.compareTo(BigDecimal.ZERO) > 0 && changePercent != null) {
            return changePercent.compareTo(UNUSUAL_INCREASE_PERCENT) >= 0
                    && changeAmount.compareTo(UNUSUAL_INCREASE_MIN_DELTA) >= 0;
        }

        if (baselineAverage != null && baselineAverage.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal delta = currentAmount.subtract(baselineAverage);
            BigDecimal pctVsAvg = calculatePercentage(delta, baselineAverage);
            return pctVsAvg.compareTo(BigDecimal.valueOf(50)) >= 0
                    && delta.compareTo(BigDecimal.valueOf(200)) >= 0;
        }

        return false;
    }

    private void populateRecommendations(
            YearMonth currentMonth,
            YearMonth previousMonth,
            boolean hasExpenses,
            boolean hasPreviousData,
            boolean hasHistoricalData,
            BigDecimal currentTotal,
            BigDecimal previousTotal,
            SpendingComparisonResponse comparison,
            HighestCategoryResponse highestCategory,
            List<CategorySpendingInsight> categoryAnalysis,
            Map<String, BigDecimal> baselineAverageByCategory,
            List<SpendingRecommendation> recommendations,
            List<SpendingRecommendation> savingsOpportunities) {

        if (!hasExpenses) {
            String message = hasPreviousData
                    ? String.format(
                            "No expenses recorded yet for %s. Last month (%s) you spent %s.",
                            currentMonth,
                            previousMonth,
                            formatInr(previousTotal))
                    : "No personal expenses recorded yet. Add your expenses to see category breakdowns, month-over-month comparisons, and tailored saving opportunities.";

            recommendations.add(SpendingRecommendation.builder()
                    .type("INFO")
                    .severity("INFO")
                    .category(null)
                    .title("No current-month expenses yet")
                    .message(message)
                    .potentialMonthlySavings(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                    .build());
            return;
        }

        Set<String> categoriesWithSavings = new HashSet<>();

        // 1. Highest-spending category insight
        if (highestCategory != null) {
            recommendations.add(SpendingRecommendation.builder()
                    .type("TOP_CATEGORY")
                    .severity("INFO")
                    .category(highestCategory.getCategory())
                    .title("Highest-spending category: " + highestCategory.getCategory())
                    .message(String.format(
                            "%s is your highest-spending category this month at %s (%s%% of total monthly spending).",
                            highestCategory.getCategory(),
                            formatInr(highestCategory.getAmount()),
                            formatPercent(highestCategory.getPercentageOfTotal())))
                    .potentialMonthlySavings(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                    .build());
        }

        // 2. Overall month-over-month comparison
        if (hasPreviousData && comparison.getChangePercent() != null) {
            BigDecimal pct = comparison.getChangePercent();
            if (pct.compareTo(OVERALL_INCREASE_ALERT_PERCENT) >= 0) {
                recommendations.add(SpendingRecommendation.builder()
                        .type("MONTHLY_TREND")
                        .severity("WARNING")
                        .category(null)
                        .title("Monthly spending increased")
                        .message(String.format(
                                "Total spending is up %s%% compared with last month (%s vs %s).",
                                formatPercent(pct),
                                formatInr(currentTotal),
                                formatInr(previousTotal)))
                        .potentialMonthlySavings(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                        .build());
            } else if (pct.compareTo(OVERALL_DECREASE_POSITIVE_PERCENT) <= 0) {
                BigDecimal saved = previousTotal.subtract(currentTotal).setScale(2, RoundingMode.HALF_UP);
                recommendations.add(SpendingRecommendation.builder()
                        .type("MONTHLY_TREND")
                        .severity("POSITIVE")
                        .category(null)
                        .title("Monthly spending decreased")
                        .message(String.format(
                                "Total spending is down %s%% compared with last month, keeping %s lower than %s.",
                                formatPercent(pct.abs()),
                                formatInr(saved),
                                previousMonth))
                        .potentialMonthlySavings(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                        .build());
            }
        } else if (!hasHistoricalData) {
            recommendations.add(SpendingRecommendation.builder()
                    .type("INFO")
                    .severity("INFO")
                    .category(null)
                    .title("Insufficient historical data for comparison")
                    .message("Previous month has no recorded expenses yet. Month-over-month comparisons and spike alerts will unlock automatically once two months of expenses exist.")
                    .potentialMonthlySavings(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                    .build());
        }

        // 3. Budget alerts & exceeded opportunities
        for (CategorySpendingInsight insight : categoryAnalysis) {
            if (insight.getBudgetLimit() == null || insight.getBudgetUsedPercent() == null) {
                continue;
            }

            BigDecimal usedPct = insight.getBudgetUsedPercent();
            BigDecimal overage = insight.getCurrentMonthAmount()
                    .subtract(insight.getBudgetLimit())
                    .setScale(2, RoundingMode.HALF_UP);

            if (overage.compareTo(BigDecimal.ZERO) > 0) {
                recommendations.add(SpendingRecommendation.builder()
                        .type("BUDGET_EXCEEDED")
                        .severity("ALERT")
                        .category(insight.getCategory())
                        .title(insight.getCategory() + " budget exceeded")
                        .message(String.format(
                                "You have spent %s%% of your monthly %s budget (%s of %s), exceeding it by %s.",
                                formatPercent(usedPct),
                                insight.getCategory(),
                                formatInr(insight.getCurrentMonthAmount()),
                                formatInr(insight.getBudgetLimit()),
                                formatInr(overage)))
                        .potentialMonthlySavings(overage)
                        .build());

                savingsOpportunities.add(SpendingRecommendation.builder()
                        .type("SAVING_OPPORTUNITY")
                        .severity("ALERT")
                        .category(insight.getCategory())
                        .title("Realign " + insight.getCategory() + " with budget")
                        .message(String.format(
                                "Reducing %s expenses by %s could bring your spending back within budget and improve your monthly savings.",
                                insight.getCategory(),
                                formatInr(overage)))
                        .potentialMonthlySavings(overage)
                        .build());
                categoriesWithSavings.add(normalizeCategoryKey(insight.getCategory()));
            } else if (usedPct.compareTo(BUDGET_EXCEEDED_PERCENT) >= 0) {
                recommendations.add(SpendingRecommendation.builder()
                        .type("BUDGET_LIMIT_REACHED")
                        .severity("WARNING")
                        .category(insight.getCategory())
                        .title(insight.getCategory() + " budget limit reached")
                        .message(String.format(
                                "You have used %s%% of your monthly %s budget (%s of %s). Your budget limit is reached with no overage.",
                                formatPercent(usedPct),
                                insight.getCategory(),
                                formatInr(insight.getCurrentMonthAmount()),
                                formatInr(insight.getBudgetLimit())))
                        .potentialMonthlySavings(ZERO_MONEY)
                        .build());
            } else if (usedPct.compareTo(BUDGET_WARNING_PERCENT) >= 0) {
                recommendations.add(SpendingRecommendation.builder()
                        .type("BUDGET_WARNING")
                        .severity("WARNING")
                        .category(insight.getCategory())
                        .title(insight.getCategory() + " budget nearing limit")
                        .message(String.format(
                                "You have spent %s%% of your monthly %s budget (%s of %s).",
                                formatPercent(usedPct),
                                insight.getCategory(),
                                formatInr(insight.getCurrentMonthAmount()),
                                formatInr(insight.getBudgetLimit())))
                        .potentialMonthlySavings(ZERO_MONEY)
                        .build());
            }
        }

        // 4. Unusual category increases
        for (CategorySpendingInsight insight : categoryAnalysis) {
            if (!insight.isUnusualIncrease()) {
                continue;
            }

            String key = normalizeCategoryKey(insight.getCategory());
            if (insight.getPreviousMonthAmount().compareTo(BigDecimal.ZERO) > 0
                    && insight.getChangePercent() != null) {
                String alertTitle = insight.getCategory() + " spending spike";
                String alertMsg = String.format(
                        "%s spending increased by %s%% compared with last month (%s vs %s).",
                        insight.getCategory(),
                        formatPercent(insight.getChangePercent()),
                        formatInr(insight.getCurrentMonthAmount()),
                        formatInr(insight.getPreviousMonthAmount()));
                String opportunityTitle = "Trim " + insight.getCategory() + " increase";

                addUnusualIncreaseGuidance(
                        insight,
                        key,
                        insight.getChangeAmount(),
                        alertTitle,
                        alertMsg,
                        opportunityTitle,
                        categoriesWithSavings,
                        recommendations,
                        savingsOpportunities
                );
            } else {
                BigDecimal avg = baselineAverageByCategory.get(key);
                if (avg != null && avg.compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal delta = insight.getCurrentMonthAmount().subtract(avg);
                    BigDecimal pctAboveAvg = calculatePercentage(delta, avg);
                    String alertTitle = insight.getCategory() + " above recent average";
                    String alertMsg = String.format(
                            "%s spending (%s) is %s%% above your recent monthly average (%s).",
                            insight.getCategory(),
                            formatInr(insight.getCurrentMonthAmount()),
                            formatPercent(pctAboveAvg),
                            formatInr(avg));
                    String opportunityTitle = "Normalize " + insight.getCategory() + " spending";

                    addUnusualIncreaseGuidance(
                            insight,
                            key,
                            delta,
                            alertTitle,
                            alertMsg,
                            opportunityTitle,
                            categoriesWithSavings,
                            recommendations,
                            savingsOpportunities
                    );
                }
            }
        }

        // 5. Top-category budget guidance only when unbudgeted and not already flagged
        CategorySpendingInsight topInsight = categoryAnalysis.isEmpty() ? null : categoryAnalysis.get(0);
        if (highestCategory != null
                && topInsight != null
                && highestCategory.getAmount().compareTo(BigDecimal.valueOf(200)) >= 0) {
            String topKey = normalizeCategoryKey(highestCategory.getCategory());
            if (!categoriesWithSavings.contains(topKey)
                    && topInsight.getBudgetLimit() == null
                    && !topInsight.isUnusualIncrease()) {
                recommendations.add(SpendingRecommendation.builder()
                        .type("BUDGET_SUGGESTION")
                        .severity("INFO")
                        .category(highestCategory.getCategory())
                        .title("Set a monthly budget for " + highestCategory.getCategory())
                        .message(String.format(
                                "%s is your highest-spending unbudgeted category at %s this month. Setting a monthly budget can help you track headroom.",
                                highestCategory.getCategory(),
                                formatInr(highestCategory.getAmount())))
                        .potentialMonthlySavings(ZERO_MONEY)
                        .build());
            }
        }
    }

    private void addUnusualIncreaseGuidance(
            CategorySpendingInsight insight,
            String key,
            BigDecimal increaseBase,
            String alertTitle,
            String alertMessage,
            String opportunityTitle,
            Set<String> categoriesWithSavings,
            List<SpendingRecommendation> recommendations,
            List<SpendingRecommendation> savingsOpportunities) {

        boolean hasBudget = insight.getBudgetLimit() != null && insight.getBudgetUsedPercent() != null;
        boolean withinHealthyBudget = hasBudget
                && insight.getBudgetUsedPercent().compareTo(BUDGET_WARNING_PERCENT) < 0;
        boolean atOrAboveBudgetLimit = hasBudget
                && (insight.getBudgetUsedPercent().compareTo(BUDGET_EXCEEDED_PERCENT) >= 0
                        || insight.getCurrentMonthAmount().compareTo(insight.getBudgetLimit()) >= 0);
        boolean alreadyHasSavings = categoriesWithSavings.contains(key);

        if (withinHealthyBudget) {
            recommendations.add(SpendingRecommendation.builder()
                    .type("UNUSUAL_INCREASE")
                    .severity("INFO")
                    .category(insight.getCategory())
                    .title(alertTitle + " (within budget)")
                    .message(alertMessage + String.format(
                            " Spending remains within your %s budget (%s%% used).",
                            formatInr(insight.getBudgetLimit()),
                            formatPercent(insight.getBudgetUsedPercent())))
                    .potentialMonthlySavings(ZERO_MONEY)
                    .build());
            return;
        }

        recommendations.add(SpendingRecommendation.builder()
                .type("UNUSUAL_INCREASE")
                .severity("WARNING")
                .category(insight.getCategory())
                .title(alertTitle)
                .message(alertMessage)
                .potentialMonthlySavings(ZERO_MONEY)
                .build());

        if (alreadyHasSavings || atOrAboveBudgetLimit) {
            return;
        }

        BigDecimal suggestedCut = computeSuggestedCut(increaseBase, new BigDecimal("0.50"));
        if (suggestedCut.compareTo(insight.getCurrentMonthAmount()) > 0) {
            suggestedCut = insight.getCurrentMonthAmount().setScale(2, RoundingMode.HALF_UP);
        }

        if (hasBudget) {
            BigDecimal remainingHeadroom = insight.getBudgetLimit()
                    .subtract(insight.getCurrentMonthAmount())
                    .setScale(2, RoundingMode.HALF_UP);
            if (remainingHeadroom.compareTo(BigDecimal.ZERO) <= 0) {
                return;
            }
            if (suggestedCut.compareTo(remainingHeadroom) > 0) {
                suggestedCut = remainingHeadroom;
            }
        }

        if (suggestedCut.compareTo(BigDecimal.ZERO) > 0) {
            savingsOpportunities.add(SpendingRecommendation.builder()
                    .type("SAVING_OPPORTUNITY")
                    .severity("WARNING")
                    .category(insight.getCategory())
                    .title(opportunityTitle)
                    .message(String.format(
                            "Reducing unnecessary %s expenses by %s could improve your monthly savings.",
                            insight.getCategory(),
                            formatInr(suggestedCut)))
                    .potentialMonthlySavings(suggestedCut)
                    .build());
            categoriesWithSavings.add(key);
        }
    }

    private BigDecimal calculateTotalPotentialSavings(
            List<SpendingRecommendation> savingsOpportunities,
            BigDecimal currentTotal) {

        Map<String, BigDecimal> maxPerCategory = new HashMap<>();
        for (SpendingRecommendation item : savingsOpportunities) {
            if (item.getPotentialMonthlySavings() == null
                    || item.getPotentialMonthlySavings().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            String key = normalizeCategoryKey(item.getCategory());
            maxPerCategory.merge(key, item.getPotentialMonthlySavings(), BigDecimal::max);
        }

        BigDecimal total = maxPerCategory.values()
                .stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        return total.min(currentTotal).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal computeSuggestedCut(BigDecimal baseAmount, BigDecimal ratio) {
        if (baseAmount == null || baseAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal raw = baseAmount.multiply(ratio);
        BigDecimal step;
        if (raw.compareTo(BigDecimal.valueOf(500)) >= 0) {
            step = BigDecimal.valueOf(50);
        } else if (raw.compareTo(BigDecimal.valueOf(50)) >= 0) {
            step = BigDecimal.valueOf(10);
        } else {
            return raw.setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal rounded = raw.divide(step, 0, RoundingMode.HALF_UP).multiply(step);
        if (rounded.compareTo(BigDecimal.ZERO) <= 0) {
            rounded = raw.setScale(2, RoundingMode.HALF_UP);
        }
        return rounded.min(baseAmount).setScale(2, RoundingMode.HALF_UP);
    }

    private Map<String, CategoryAccumulator> aggregateByCategory(List<Expense> expenses) {
        Map<String, CategoryAccumulator> grouped = new LinkedHashMap<>();
        for (Expense expense : expenses) {
            if (expense == null || expense.getAmount() == null) {
                continue;
            }
            String display = normalizeDisplayCategory(expense.getCategory());
            String key = normalizeCategoryKey(display);
            CategoryAccumulator acc = grouped.computeIfAbsent(
                    key,
                    k -> new CategoryAccumulator(display)
            );
            acc.total = acc.total.add(expense.getAmount());
            acc.count += 1;
        }
        return grouped;
    }

    private Map<String, BigDecimal> computeBaselineMonthlyAverages(
            List<Expense> baselineExpenses,
            YearMonth currentMonth) {

        YearMonth windowStart = currentMonth.minusMonths(BASELINE_WINDOW_MONTHS);
        Map<String, BigDecimal> totalsByCategory = new HashMap<>();

        for (Expense expense : baselineExpenses) {
            if (expense == null || expense.getAmount() == null || expense.getDate() == null) {
                continue;
            }
            YearMonth ym = YearMonth.from(expense.getDate());
            if (ym.isBefore(windowStart) || !ym.isBefore(currentMonth)) {
                continue;
            }
            String key = normalizeCategoryKey(normalizeDisplayCategory(expense.getCategory()));
            totalsByCategory.merge(key, expense.getAmount(), BigDecimal::add);
        }

        BigDecimal divisor = BigDecimal.valueOf(BASELINE_WINDOW_MONTHS);
        Map<String, BigDecimal> averages = new HashMap<>();
        for (Map.Entry<String, BigDecimal> entry : totalsByCategory.entrySet()) {
            averages.put(
                    entry.getKey(),
                    entry.getValue().divide(divisor, 2, RoundingMode.HALF_UP)
            );
        }
        return averages;
    }

    private Map<String, Budget> indexBudgets(List<Budget> budgets) {
        Map<String, Budget> indexed = new HashMap<>();
        for (Budget budget : budgets) {
            if (budget == null || budget.getCategory() == null || budget.getCategory().isBlank()) {
                continue;
            }
            indexed.putIfAbsent(normalizeCategoryKey(budget.getCategory()), budget);
        }
        return indexed;
    }

    private BigDecimal sumExpenses(List<Expense> expenses) {
        return expenses.stream()
                .filter(e -> e != null && e.getAmount() != null)
                .map(Expense::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal calculatePercentage(BigDecimal part, BigDecimal whole) {
        if (whole == null || whole.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return part.divide(whole, 4, RoundingMode.HALF_UP)
                .multiply(HUNDRED)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private String normalizeDisplayCategory(String category) {
        if (category == null || category.isBlank()) {
            return "Uncategorized";
        }
        return category.trim();
    }

    private String normalizeCategoryKey(String category) {
        return normalizeDisplayCategory(category).toLowerCase(Locale.ROOT);
    }

    private String formatInr(BigDecimal amount) {
        NumberFormat formatter = NumberFormat.getCurrencyInstance(Locale.of("en", "IN"));
        formatter.setMaximumFractionDigits(2);
        formatter.setMinimumFractionDigits(0);
        return formatter.format(amount == null ? BigDecimal.ZERO : amount);
    }

    private String formatPercent(BigDecimal value) {
        if (value == null) {
            return "0";
        }
        BigDecimal stripped = value.stripTrailingZeros();
        if (stripped.scale() < 0) {
            stripped = stripped.setScale(0, RoundingMode.HALF_UP);
        }
        return stripped.toPlainString();
    }

    private <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static final class CategoryAccumulator {
        private final String displayName;
        private BigDecimal total = BigDecimal.ZERO;
        private int count = 0;

        private CategoryAccumulator(String displayName) {
            this.displayName = displayName;
        }
    }
}
