package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.BudgetResponse;
import com.harsh.expensetracker.dto.BudgetSummaryResponse;
import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.Role;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.exception.UserAlreadyExistsException;
import com.harsh.expensetracker.repository.BudgetRepository;
import com.harsh.expensetracker.repository.ExpenseRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.NotificationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BudgetServiceImplTest {

    @Mock
    private BudgetRepository budgetRepository;

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private BudgetServiceImpl budgetService;

    private User alice;
    private User bob;

    @BeforeEach
    void setUp() {
        alice = User.builder()
                .id(1L)
                .fullName("Alice")
                .email("alice@example.com")
                .password("hashed")
                .role(Role.USER)
                .build();

        bob = User.builder()
                .id(2L)
                .fullName("Bob")
                .email("bob@example.com")
                .password("hashed")
                .role(Role.USER)
                .build();

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("alice@example.com", null, List.of())
        );
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(alice));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createsBudgetAndEvaluatesNotification() {
        Budget input = Budget.builder()
                .category("Food")
                .amount(new BigDecimal("5000.00"))
                .build();

        when(budgetRepository.save(any(Budget.class))).thenAnswer(inv -> {
            Budget b = inv.getArgument(0);
            b.setId(10L);
            return b;
        });

        BudgetResponse response = budgetService.createBudget(input);

        assertEquals(10L, response.getId());
        assertEquals("Food", response.getCategory());
        verify(notificationService).evaluateBudget(any(Budget.class));
    }

    @Test
    void calculatesWithinBudgetWarningAndExceededStatuses() {
        Budget budget = Budget.builder()
                .id(10L)
                .user(alice)
                .category("Food")
                .amount(new BigDecimal("5000.00"))
                .build();

        YearMonth currentMonth = YearMonth.now();
        LocalDate monthStart = currentMonth.atDay(1);
        LocalDate monthEnd = currentMonth.atEndOfMonth();

        when(budgetRepository.findById(10L)).thenReturn(Optional.of(budget));

        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd))
                .thenReturn(new BigDecimal("2500.00"));
        BudgetSummaryResponse ok = budgetService.getBudgetSummary(10L);
        assertEquals("WITHIN_BUDGET", ok.getStatus());
        assertEquals(new BigDecimal("50.00"), ok.getPercentageUsed());

        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd))
                .thenReturn(new BigDecimal("4000.00"));
        BudgetSummaryResponse warn = budgetService.getBudgetSummary(10L);
        assertEquals("WARNING", warn.getStatus());
        assertEquals(new BigDecimal("80.00"), warn.getPercentageUsed());

        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd))
                .thenReturn(new BigDecimal("5500.00"));
        BudgetSummaryResponse exceeded = budgetService.getBudgetSummary(10L);
        assertEquals("EXCEEDED", exceeded.getStatus());
        assertEquals(new BigDecimal("-500.00"), exceeded.getRemaining());
    }

    @Test
    void rejectsDuplicateBudgetIgnoringCaseAndWhitespaceOnCreateAndUpdate() {
        Budget existingFood = Budget.builder()
                .id(10L)
                .user(alice)
                .category("Food")
                .amount(new BigDecimal("5000.00"))
                .build();
        Budget existingTravel = Budget.builder()
                .id(11L)
                .user(alice)
                .category("Travel")
                .amount(new BigDecimal("3000.00"))
                .build();

        when(budgetRepository.findByUserAndNormalizedCategory(alice, "food"))
                .thenReturn(List.of(existingFood));
        assertThrows(UserAlreadyExistsException.class, () ->
                budgetService.createBudget(Budget.builder()
                        .category("  food  ")
                        .amount(new BigDecimal("2000.00"))
                        .build()));

        when(budgetRepository.findById(11L)).thenReturn(Optional.of(existingTravel));
        when(budgetRepository.findByUserAndNormalizedCategory(alice, "FOOD"))
                .thenReturn(List.of(existingFood));
        assertThrows(UserAlreadyExistsException.class, () ->
                budgetService.updateBudget(11L, Budget.builder()
                        .category(" FOOD ")
                        .amount(new BigDecimal("2500.00"))
                        .build()));

        // Updating the same budget's amount/casing is allowed
        when(budgetRepository.findById(10L)).thenReturn(Optional.of(existingFood));
        when(budgetRepository.findByUserAndNormalizedCategory(alice, "food"))
                .thenReturn(List.of(existingFood));
        when(budgetRepository.save(any(Budget.class))).thenAnswer(inv -> inv.getArgument(0));

        BudgetResponse updated = budgetService.updateBudget(10L, Budget.builder()
                .category("  food ")
                .amount(new BigDecimal("6000.00"))
                .build());
        assertEquals("food", updated.getCategory());
        assertEquals(new BigDecimal("6000.00"), updated.getAmount());
    }

    @Test
    void keepsRoundedPercentageAndStatusConsistentAtThresholdBoundaries() {
        Budget budget = Budget.builder()
                .id(10L)
                .user(alice)
                .category("  Food  ")
                .amount(new BigDecimal("5000.00"))
                .build();
        YearMonth currentMonth = YearMonth.now();
        LocalDate monthStart = currentMonth.atDay(1);
        LocalDate monthEnd = currentMonth.atEndOfMonth();

        when(budgetRepository.findById(10L)).thenReturn(Optional.of(budget));

        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd))
                .thenReturn(new BigDecimal("3999.70"));
        BudgetSummaryResponse justUnderWarn = budgetService.getBudgetSummary(10L);
        assertEquals(new BigDecimal("79.99"), justUnderWarn.getPercentageUsed());
        assertEquals("WITHIN_BUDGET", justUnderWarn.getStatus());

        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd))
                .thenReturn(new BigDecimal("3999.75"));
        BudgetSummaryResponse roundedToWarn = budgetService.getBudgetSummary(10L);
        assertEquals(new BigDecimal("80.00"), roundedToWarn.getPercentageUsed());
        assertEquals("WARNING", roundedToWarn.getStatus());

        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd))
                .thenReturn(new BigDecimal("4999.70"));
        BudgetSummaryResponse justUnderExceeded = budgetService.getBudgetSummary(10L);
        assertEquals(new BigDecimal("99.99"), justUnderExceeded.getPercentageUsed());
        assertEquals("WARNING", justUnderExceeded.getStatus());

        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd))
                .thenReturn(new BigDecimal("4999.75"));
        BudgetSummaryResponse roundedToExceeded = budgetService.getBudgetSummary(10L);
        assertEquals(new BigDecimal("100.00"), roundedToExceeded.getPercentageUsed());
        assertEquals("EXCEEDED", roundedToExceeded.getStatus());
    }

    @Test
    void handlesNullAndZeroBudgetOrSpentSafely() {
        assertThrows(IllegalArgumentException.class, () -> budgetService.createBudget(null));
        assertThrows(IllegalArgumentException.class, () ->
                budgetService.createBudget(Budget.builder()
                        .category("   ")
                        .amount(new BigDecimal("1000.00"))
                        .build()));
        assertThrows(IllegalArgumentException.class, () ->
                budgetService.createBudget(Budget.builder()
                        .category("Food")
                        .amount(BigDecimal.ZERO)
                        .build()));

        YearMonth currentMonth = YearMonth.now();
        LocalDate monthStart = currentMonth.atDay(1);
        LocalDate monthEnd = currentMonth.atEndOfMonth();

        Budget validBudget = Budget.builder()
                .id(10L)
                .user(alice)
                .category("Food")
                .amount(new BigDecimal("5000.00"))
                .build();
        when(budgetRepository.findById(10L)).thenReturn(Optional.of(validBudget));
        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd)).thenReturn(null);

        BudgetSummaryResponse nullSpent = budgetService.getBudgetSummary(10L);
        assertEquals(new BigDecimal("0.00"), nullSpent.getSpent());
        assertEquals(new BigDecimal("5000.00"), nullSpent.getRemaining());
        assertEquals(new BigDecimal("0.00"), nullSpent.getPercentageUsed());
        assertEquals("WITHIN_BUDGET", nullSpent.getStatus());

        Budget zeroBudget = Budget.builder()
                .id(12L)
                .user(alice)
                .category("Food")
                .amount(BigDecimal.ZERO)
                .build();
        when(budgetRepository.findById(12L)).thenReturn(Optional.of(zeroBudget));
        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd)).thenReturn(new BigDecimal("250.00"));

        BudgetSummaryResponse zeroBudgetSummary = budgetService.getBudgetSummary(12L);
        assertEquals(new BigDecimal("0.00"), zeroBudgetSummary.getPercentageUsed());
        assertEquals("WITHIN_BUDGET", zeroBudgetSummary.getStatus());
    }

    @Test
    void isolatesBudgetsPerUser() {
        Budget bobsBudget = Budget.builder()
                .id(99L)
                .user(bob)
                .category("Travel")
                .amount(new BigDecimal("1000.00"))
                .build();

        when(budgetRepository.findById(99L)).thenReturn(Optional.of(bobsBudget));

        assertThrows(ResourceNotFoundException.class, () -> budgetService.getBudgetById(99L));
        assertThrows(ResourceNotFoundException.class, () -> budgetService.deleteBudget(99L));
    }

    @Test
    void calculatesSummaryForExplicitMonthAndPreservesDefaultClockMonth() {
        Clock utcRolloverClock = Clock.fixed(Instant.parse("2026-11-30T20:00:00Z"), ZoneOffset.UTC);
        BudgetServiceImpl fixedClockService = new BudgetServiceImpl(
                budgetRepository,
                expenseRepository,
                userRepository,
                notificationService,
                utcRolloverClock
        );

        Budget budget = Budget.builder()
                .id(10L)
                .user(alice)
                .category("Food")
                .amount(new BigDecimal("5000.00"))
                .build();
        when(budgetRepository.findById(10L)).thenReturn(Optional.of(budget));

        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(new BigDecimal("4200.00"));
        BudgetSummaryResponse decExplicit = fixedClockService.getBudgetSummary(10L, YearMonth.of(2026, 12));
        assertEquals(new BigDecimal("4200.00"), decExplicit.getSpent());
        assertEquals("WARNING", decExplicit.getStatus());

        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)))
                .thenReturn(new BigDecimal("1000.00"));
        BudgetSummaryResponse serverDefaultNov = fixedClockService.getBudgetSummary(10L);
        assertEquals(new BigDecimal("1000.00"), serverDefaultNov.getSpent());
        assertEquals("WITHIN_BUDGET", serverDefaultNov.getStatus());
    }
}
