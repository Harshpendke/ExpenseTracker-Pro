package com.harsh.expensetracker.service;

import com.harsh.expensetracker.dto.SpendingInsightsResponse;

/**
 * Extensible strategy interface for spending analysis and saving suggestions.
 * Implementations must produce insights grounded strictly in the provided
 * {@link SpendingAnalysisInput} user records.
 */
public interface SpendingInsightsProvider {

    SpendingInsightsResponse analyze(SpendingAnalysisInput input);
}
