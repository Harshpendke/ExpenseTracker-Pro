package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.BudgetResponse;
import com.harsh.expensetracker.dto.BudgetSummaryResponse;
import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.repository.BudgetRepository;
import com.harsh.expensetracker.repository.ExpenseRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.BudgetService;
import com.harsh.expensetracker.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
@RequiredArgsConstructor
public class BudgetServiceImpl implements BudgetService {

    private final BudgetRepository budgetRepository;
    private final ExpenseRepository expenseRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    private User getLoggedInUser() {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        String email = authentication.getName();

        return userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new ResourceNotFoundException("User not found"));
    }

    private BudgetResponse toResponse(Budget budget) {

        return BudgetResponse.builder()
                .id(budget.getId())
                .category(budget.getCategory())
                .amount(budget.getAmount())
                .build();
    }

    @Override
    public List<BudgetResponse> getAllBudgets() {

        User user = getLoggedInUser();

        return budgetRepository.findByUser(user)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    public BudgetResponse getBudgetById(Long id) {

        Budget budget = getBudgetEntityById(id);

        return toResponse(budget);
    }

    @Override
    @Transactional
    public BudgetResponse createBudget(Budget budget) {

        User user = getLoggedInUser();

        budget.setUser(user);

        Budget savedBudget =
                budgetRepository.save(budget);

        notificationService.evaluateBudget(savedBudget);

        return toResponse(savedBudget);
    }

    @Override
    @Transactional
    public BudgetResponse updateBudget(
            Long id,
            Budget budget) {

        Budget existing = getBudgetEntityById(id);

        existing.setAmount(budget.getAmount());
        existing.setCategory(budget.getCategory());

        Budget updatedBudget =
                budgetRepository.save(existing);

        notificationService.evaluateBudget(updatedBudget);

        return toResponse(updatedBudget);
    }

    @Override
    public void deleteBudget(Long id) {

        Budget existing = getBudgetEntityById(id);

        budgetRepository.delete(existing);
    }

    @Override
    public BudgetSummaryResponse getBudgetSummary(Long id) {

        Budget budget = getBudgetEntityById(id);

        User user = getLoggedInUser();

        BigDecimal spent = expenseRepository
                .sumAmountByUserAndCategory(
                        user,
                        budget.getCategory()
                );

        BigDecimal remaining =
                budget.getAmount().subtract(spent);

        BigDecimal percentageUsed = spent
                .divide(
                        budget.getAmount(),
                        4,
                        RoundingMode.HALF_UP
                )
                .multiply(BigDecimal.valueOf(100));

        String status;

        if (percentageUsed.compareTo(
                BigDecimal.valueOf(100)) >= 0) {

            status = "EXCEEDED";

        } else if (percentageUsed.compareTo(
                BigDecimal.valueOf(80)) >= 0) {

            status = "WARNING";

        } else {

            status = "WITHIN_BUDGET";
        }

        return BudgetSummaryResponse.builder()
                .category(budget.getCategory())
                .budget(budget.getAmount())
                .spent(spent)
                .remaining(remaining)
                .percentageUsed(
                        percentageUsed.setScale(
                                2,
                                RoundingMode.HALF_UP
                        )
                )
                .status(status)
                .build();
    }

    private Budget getBudgetEntityById(Long id) {

        User user = getLoggedInUser();

        return budgetRepository.findById(id)
                .filter(budget ->
                        budget.getUser().getId()
                                .equals(user.getId()))
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Budget not found"));
    }
}