package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.SpendingInsightsResponse;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.repository.BudgetRepository;
import com.harsh.expensetracker.repository.ExpenseRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.SpendingAnalysisInput;
import com.harsh.expensetracker.service.SpendingInsightsProvider;
import com.harsh.expensetracker.service.SpendingInsightsService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;

@Service
@RequiredArgsConstructor
public class SpendingInsightsServiceImpl implements SpendingInsightsService {

    private final ExpenseRepository expenseRepository;
    private final BudgetRepository budgetRepository;
    private final UserRepository userRepository;
    private final SpendingInsightsProvider spendingInsightsProvider;

    private User getLoggedInUser() {
        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        String email = authentication.getName();

        return userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new ResourceNotFoundException("User not found"));
    }

    @Override
    @Transactional(readOnly = true)
    public SpendingInsightsResponse getSpendingInsights(YearMonth month) {
        return getSpendingInsights(month, false);
    }

    @Override
    @Transactional(readOnly = true)
    public SpendingInsightsResponse getSpendingInsights(YearMonth month, boolean refresh) {
        User user = getLoggedInUser();
        SpendingAnalysisInput input = SpendingAnalysisInputLoader.load(
                expenseRepository,
                budgetRepository,
                user,
                month,
                refresh
        );

        return spendingInsightsProvider.analyze(input);
    }
}
