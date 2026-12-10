package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.AiSpendingNarrative;
import com.harsh.expensetracker.dto.CategorySpendingInsight;
import com.harsh.expensetracker.dto.SpendingComparisonResponse;
import com.harsh.expensetracker.dto.SpendingInsightsResponse;
import com.harsh.expensetracker.dto.SpendingRecommendation;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic grounding utilities that extract verified currency figures from
 * backend-calculated insights and reject LLM responses containing unsupported
 * currency amounts.
 */
final class FinancialGroundingSupport {

    private static final Pattern PREFIX_CURRENCY_PATTERN = Pattern.compile(
            "(?:(?<![\\d.])([+-]))?(?:₹|\\bINR(?=\\s|[+-]?\\d)|\\bRs\\.?(?=\\s|[+-]?\\d))\\s*([+-]?\\d[\\d,]*(?:\\.\\d+)?)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern SUFFIX_CURRENCY_PATTERN = Pattern.compile(
            "([+-]?\\d[\\d,]*(?:\\.\\d+)?)\\s*(?:₹|(?:\\b|(?<=\\d))INR\\b|\\brupees?\\b)",
            Pattern.CASE_INSENSITIVE
    );

    private FinancialGroundingSupport() {
    }

    static boolean containsUnsupportedCurrencyAmount(
            AiSpendingNarrative narrative,
            SpendingInsightsResponse insights) {
        if (narrative == null) {
            return false;
        }
        Set<BigDecimal> verified = collectVerifiedCurrencyAmounts(insights);
        if (hasUnsupportedCurrencyAmount(narrative.getSummary(), verified)
                || hasUnsupportedCurrencyAmount(narrative.getCategoryExplanation(), verified)
                || hasUnsupportedCurrencyAmount(narrative.getMonthlyComparisonExplanation(), verified)) {
            return true;
        }
        if (narrative.getActionPlan() != null) {
            for (String item : narrative.getActionPlan()) {
                if (hasUnsupportedCurrencyAmount(item, verified)) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean containsUnsupportedCurrencyAmount(
            String text,
            SpendingInsightsResponse insights) {
        if (text == null || text.isBlank()) {
            return false;
        }
        return hasUnsupportedCurrencyAmount(text, collectVerifiedCurrencyAmounts(insights));
    }

    private static boolean hasUnsupportedCurrencyAmount(String text, Set<BigDecimal> verified) {
        if (text == null || text.isBlank()) {
            return false;
        }
        for (BigDecimal amount : extractCurrencyAmounts(text)) {
            if (!verified.contains(normalizeAmount(amount))) {
                return true;
            }
        }
        return false;
    }

    static Set<BigDecimal> collectVerifiedCurrencyAmounts(SpendingInsightsResponse insights) {
        Set<BigDecimal> verified = new HashSet<>();
        verified.add(BigDecimal.ZERO);
        if (insights == null) {
            return verified;
        }

        addAmountAndAbs(verified, insights.getTotalMonthlySpending());
        addAmountAndAbs(verified, insights.getPotentialMonthlySavings());

        if (insights.getHighestCategory() != null) {
            addAmountAndAbs(verified, insights.getHighestCategory().getAmount());
        }

        SpendingComparisonResponse comparison = insights.getMonthlyComparison();
        if (comparison != null) {
            addAmountAndAbs(verified, comparison.getCurrentMonthTotal());
            addAmountAndAbs(verified, comparison.getPreviousMonthTotal());
            addAmountAndAbs(verified, comparison.getChangeAmount());
        }

        if (insights.getCategoryAnalysis() != null) {
            for (CategorySpendingInsight category : insights.getCategoryAnalysis()) {
                if (category == null) {
                    continue;
                }
                addAmountAndAbs(verified, category.getCurrentMonthAmount());
                addAmountAndAbs(verified, category.getPreviousMonthAmount());
                addAmountAndAbs(verified, category.getChangeAmount());
                addAmountAndAbs(verified, category.getBudgetLimit());
            }
        }

        collectFromRecommendations(verified, insights.getRecommendations());
        collectFromRecommendations(verified, insights.getSavingsOpportunities());
        return verified;
    }

    private static void collectFromRecommendations(
            Set<BigDecimal> verified,
            List<SpendingRecommendation> items) {
        if (items == null) {
            return;
        }
        for (SpendingRecommendation item : items) {
            if (item == null) {
                continue;
            }
            addAmountAndAbs(verified, item.getPotentialMonthlySavings());
            if (item.getMessage() != null) {
                for (BigDecimal amount : extractCurrencyAmounts(item.getMessage())) {
                    addAmountAndAbs(verified, amount);
                }
            }
        }
    }

    static List<BigDecimal> extractCurrencyAmounts(String text) {
        List<BigDecimal> amounts = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return amounts;
        }
        collectPrefixMatches(text, amounts);
        collectSuffixMatches(text, amounts);
        return amounts;
    }

    private static void collectPrefixMatches(String text, List<BigDecimal> amounts) {
        Matcher matcher = PREFIX_CURRENCY_PATTERN.matcher(text);
        while (matcher.find()) {
            String outerSign = matcher.group(1);
            String raw = matcher.group(2);
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String cleaned = raw.replace(",", "");
            if (outerSign != null && !cleaned.startsWith("+") && !cleaned.startsWith("-")) {
                cleaned = outerSign + cleaned;
            }
            addParsedAmount(cleaned, amounts);
        }
    }

    private static void collectSuffixMatches(String text, List<BigDecimal> amounts) {
        Matcher matcher = SUFFIX_CURRENCY_PATTERN.matcher(text);
        while (matcher.find()) {
            String raw = matcher.group(1);
            if (raw == null || raw.isBlank()) {
                continue;
            }
            addParsedAmount(raw.replace(",", ""), amounts);
        }
    }

    private static void addParsedAmount(String rawNumber, List<BigDecimal> amounts) {
        try {
            amounts.add(new BigDecimal(rawNumber));
        } catch (NumberFormatException ignored) {
            // Skip non-numeric matches
        }
    }

    private static void addAmountAndAbs(Set<BigDecimal> verified, BigDecimal value) {
        if (value == null) {
            return;
        }
        verified.add(normalizeAmount(value));
        verified.add(normalizeAmount(value.abs()));
    }

    private static BigDecimal normalizeAmount(BigDecimal value) {
        if (value == null || value.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO;
        }
        return value.stripTrailingZeros();
    }
}
