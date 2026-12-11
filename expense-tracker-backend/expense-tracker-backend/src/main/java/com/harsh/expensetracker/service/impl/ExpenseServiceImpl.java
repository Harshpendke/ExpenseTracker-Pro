package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.ExpenseResponse;
import com.harsh.expensetracker.entity.Expense;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.repository.ExpenseRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.ExpenseService;
import com.harsh.expensetracker.service.NotificationService;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class ExpenseServiceImpl implements ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final Clock clock;

    @Autowired
    public ExpenseServiceImpl(
            ExpenseRepository expenseRepository,
            UserRepository userRepository,
            NotificationService notificationService) {
        this(
                expenseRepository,
                userRepository,
                notificationService,
                Clock.systemDefaultZone()
        );
    }

    ExpenseServiceImpl(
            ExpenseRepository expenseRepository,
            UserRepository userRepository,
            NotificationService notificationService,
            Clock clock) {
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

    private ExpenseResponse toResponse(Expense expense) {

        return ExpenseResponse.builder()
                .id(expense.getId())
                .title(expense.getTitle())
                .amount(expense.getAmount())
                .category(expense.getCategory())
                .description(expense.getDescription())
                .date(expense.getDate())
                .createdAt(expense.getCreatedAt())
                .updatedAt(expense.getUpdatedAt())
                .build();
    }

    @Override
    public List<ExpenseResponse> getAllExpenses() {

        User user = getLoggedInUser();

        return expenseRepository.findByUserOrderByDateDescIdDesc(user)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    public ExpenseResponse getExpenseById(Long id) {

        User user = getLoggedInUser();

        Expense expense = expenseRepository.findById(id)
                .filter(existing ->
                        existing.getUser().getId()
                                .equals(user.getId()))
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Expense not found"));

        return toResponse(expense);
    }

    @Override
    @Transactional
    public ExpenseResponse createExpense(Expense expense) {
        if (expense == null) {
            throw new IllegalArgumentException("Expense is required");
        }

        User user = getLoggedInUser();

        expense.setUser(user);
        expense.setCategory(
                BudgetCalculationSupport.normalizeCategory(expense.getCategory())
        );

        Expense savedExpense =
                expenseRepository.save(expense);

        evaluateBudgetsForExpense(
                user,
                savedExpense.getCategory(),
                savedExpense.getDate()
        );

        return toResponse(savedExpense);
    }

    @Override
    @Transactional
    public ExpenseResponse updateExpense(
            Long id,
            Expense expense) {
        if (expense == null) {
            throw new IllegalArgumentException("Expense is required");
        }

        Expense existing = getExpenseByIdEntity(id);
        User user = existing.getUser();
        String previousCategory = existing.getCategory();
        LocalDate previousDate = existing.getDate();
        String normalizedCategory =
                BudgetCalculationSupport.normalizeCategory(expense.getCategory());

        existing.setTitle(expense.getTitle());
        existing.setAmount(expense.getAmount());
        existing.setCategory(normalizedCategory);
        existing.setDescription(expense.getDescription());
        existing.setDate(expense.getDate());

        Expense updatedExpense =
                expenseRepository.save(existing);

        evaluateBudgetsForExpense(
                user,
                updatedExpense.getCategory(),
                updatedExpense.getDate()
        );
        String previousKey =
                BudgetCalculationSupport.normalizeCategoryKey(previousCategory);
        String updatedKey =
                BudgetCalculationSupport.normalizeCategoryKey(updatedExpense.getCategory());
        if (!previousKey.isEmpty() && !previousKey.equals(updatedKey)) {
            evaluateBudgetsForExpense(
                    user,
                    previousCategory,
                    previousDate
            );
        }

        return toResponse(updatedExpense);
    }

    private void evaluateBudgetsForExpense(
            User user,
            String category,
            LocalDate expenseDate) {
        if (expenseDate != null) {
            LocalDate utcToday = LocalDate.now(clock.withZone(ZoneOffset.UTC));
            long dayDiff = Math.abs(ChronoUnit.DAYS.between(utcToday, expenseDate));
            YearMonth serverCurrentMonth = YearMonth.now(clock);
            YearMonth expenseMonth = YearMonth.from(expenseDate);
            if (dayDiff <= 1 && !expenseMonth.equals(serverCurrentMonth)) {
                notificationService.evaluateUserBudgetsForCategory(user, category, expenseMonth);
                return;
            }
        }
        notificationService.evaluateUserBudgetsForCategory(user, category);
    }

    @Override
    @Transactional
    public void deleteExpense(Long id) {

        Expense existing = getExpenseByIdEntity(id);
        User user = existing.getUser();
        String category = existing.getCategory();

        expenseRepository.delete(existing);

        notificationService.evaluateUserBudgetsForCategory(user, category);
    }

    private Expense getExpenseByIdEntity(Long id) {

        User user = getLoggedInUser();

        return expenseRepository.findById(id)
                .filter(expense ->
                        expense.getUser().getId()
                                .equals(user.getId()))
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Expense not found"));
    }
}