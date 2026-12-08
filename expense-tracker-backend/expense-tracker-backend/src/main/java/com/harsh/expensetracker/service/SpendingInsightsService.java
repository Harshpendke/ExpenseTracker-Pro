package com.harsh.expensetracker.service;

import com.harsh.expensetracker.dto.SpendingInsightsResponse;

import java.time.YearMonth;

public interface SpendingInsightsService {

    SpendingInsightsResponse getSpendingInsights(YearMonth month);
}
