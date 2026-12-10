package com.harsh.expensetracker.service.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Shared budget normalization, utilization percentage, and threshold helpers
 * so budget summaries and budget notifications stay mathematically identical.
 */
final class BudgetCalculationSupport {

    static final BigDecimal WARNING_THRESHOLD = BigDecimal.valueOf(80);
    static final BigDecimal EXCEEDED_THRESHOLD = BigDecimal.valueOf(100);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private BudgetCalculationSupport() {
    }

    static String normalizeCategory(String category) {
        if (category == null || category.isBlank()) {
            return null;
        }
        return category.trim();
    }

    static String normalizeCategoryKey(String category) {
        String normalized = normalizeCategory(category);
        return normalized == null ? "" : normalized.toLowerCase(Locale.ROOT);
    }

    static BigDecimal calculatePercentageUsed(BigDecimal spent, BigDecimal budgetAmount) {
        if (budgetAmount == null
                || budgetAmount.compareTo(BigDecimal.ZERO) <= 0
                || spent == null
                || spent.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return spent
                .divide(budgetAmount, 4, RoundingMode.HALF_UP)
                .multiply(HUNDRED)
                .setScale(2, RoundingMode.HALF_UP);
    }

    static String resolveStatus(BigDecimal percentageUsed) {
        if (percentageUsed == null) {
            return "WITHIN_BUDGET";
        }
        if (percentageUsed.compareTo(EXCEEDED_THRESHOLD) >= 0) {
            return "EXCEEDED";
        }
        if (percentageUsed.compareTo(WARNING_THRESHOLD) >= 0) {
            return "WARNING";
        }
        return "WITHIN_BUDGET";
    }

    static String formatPercent(BigDecimal value) {
        if (value == null) {
            return "0";
        }
        BigDecimal stripped = value.stripTrailingZeros();
        if (stripped.scale() < 0) {
            stripped = stripped.setScale(0, RoundingMode.HALF_UP);
        }
        return stripped.toPlainString();
    }
}
