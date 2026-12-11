package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.BudgetResponse;
import com.harsh.expensetracker.dto.BudgetSummaryResponse;
import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.exception.UserAlreadyExistsException;
import com.harsh.expensetracker.repository.BudgetRepository;
import com.harsh.expensetracker.repository.ExpenseRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.BudgetService;
import com.harsh.expensetracker.service.NotificationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;

@Service
public class BudgetServiceImpl implements BudgetService {

    private final BudgetRepository budgetRepository;
    private final ExpenseRepository expenseRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final Clock clock;

    @Autowired
    public BudgetServiceImpl(
            BudgetRepository budgetRepository,
            ExpenseRepository expenseRepository,
            UserRepository userRepository,
            NotificationService notificationService) {
        this(
                budgetRepository,
                expenseRepository,
                userRepository,
                notificationService,
                Clock.systemDefaultZone()
        );
    }

    BudgetServiceImpl(
            BudgetRepository budgetRepository,
            ExpenseRepository expenseRepository,
            UserRepository userRepository,
            NotificationService notificationService,
            Clock clock) {
        this.budgetRepository = budgetRepository;
        this.expenseRepository = expenseRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
    }

    private User getLoggedInUser() {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || authentication.getName() == null) {
            throw new ResourceNotFoundException("User not found");
        }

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

        String normalizedCategory = validateAndNormalizeBudget(budget);

        List<Budget> existingBudgets = budgetRepository
                .findByUserAndNormalizedCategory(user, normalizedCategory);
        if (!existingBudgets.isEmpty()) {
            throw new UserAlreadyExistsException(
                    "Budget already exists for category: " + normalizedCategory);
        }

        budget.setUser(user);
        budget.setCategory(normalizedCategory);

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

        String normalizedCategory = validateAndNormalizeBudget(budget);

        List<Budget> matchingBudgets = budgetRepository
                .findByUserAndNormalizedCategory(existing.getUser(), normalizedCategory);
        boolean duplicateExists = matchingBudgets.stream()
                .anyMatch(match -> !Objects.equals(match.getId(), existing.getId()));
        if (duplicateExists) {
            throw new UserAlreadyExistsException(
                    "Budget already exists for category: " + normalizedCategory);
        }

        existing.setAmount(budget.getAmount());
        existing.setCategory(normalizedCategory);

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
        return getBudgetSummary(id, YearMonth.now(clock));
    }

    @Override
    public BudgetSummaryResponse getBudgetSummary(Long id, YearMonth month) {

        Budget budget = getBudgetEntityById(id);

        User user = getLoggedInUser();

        String normalizedCategory =
                BudgetCalculationSupport.normalizeCategory(budget.getCategory());

        YearMonth currentMonth = month != null ? month : YearMonth.now(clock);
        LocalDate monthStart = currentMonth.atDay(1);
        LocalDate monthEnd = currentMonth.atEndOfMonth();

        BigDecimal spent = normalizedCategory == null
                ? BigDecimal.ZERO
                : expenseRepository
                        .sumAmountByUserAndNormalizedCategoryAndDateBetween(
                                user,
                                normalizedCategory,
                                monthStart,
                                monthEnd
                        );

        BigDecimal safeSpent = (spent == null ? BigDecimal.ZERO : spent)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal budgetAmount = budget.getAmount() == null
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : budget.getAmount().setScale(2, RoundingMode.HALF_UP);

        BigDecimal remaining =
                budgetAmount.subtract(safeSpent).setScale(2, RoundingMode.HALF_UP);

        BigDecimal percentageUsed =
                BudgetCalculationSupport.calculatePercentageUsed(
                        safeSpent,
                        budgetAmount
                );

        String status =
                BudgetCalculationSupport.resolveStatus(percentageUsed);

        return BudgetSummaryResponse.builder()
                .category(normalizedCategory != null ? normalizedCategory : budget.getCategory())
                .budget(budgetAmount)
                .spent(safeSpent)
                .remaining(remaining)
                .percentageUsed(percentageUsed)
                .status(status)
                .build();
    }

    private String validateAndNormalizeBudget(Budget budget) {
        if (budget == null) {
            throw new IllegalArgumentException("Budget is required");
        }
        String normalizedCategory =
                BudgetCalculationSupport.normalizeCategory(budget.getCategory());
        if (normalizedCategory == null) {
            throw new IllegalArgumentException("Category is required");
        }
        if (budget.getAmount() == null
                || budget.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Budget amount must be greater than zero");
        }
        return normalizedCategory;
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