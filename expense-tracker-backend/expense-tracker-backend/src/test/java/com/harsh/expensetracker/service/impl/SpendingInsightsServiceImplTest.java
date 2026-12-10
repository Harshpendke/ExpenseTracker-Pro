package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.SpendingInsightsResponse;
import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.Expense;
import com.harsh.expensetracker.entity.Role;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.repository.BudgetRepository;
import com.harsh.expensetracker.repository.ExpenseRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.SpendingAnalysisInput;
import com.harsh.expensetracker.service.SpendingInsightsProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SpendingInsightsServiceImplTest {

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private BudgetRepository budgetRepository;

    @Mock
    private UserRepository userRepository;

    private SpendingInsightsProvider provider;
    private SpendingInsightsServiceImpl service;
    private User alice;

    @BeforeEach
    void setUp() {
        provider = spy(new RuleBasedSpendingInsightsProvider());
        service = new SpendingInsightsServiceImpl(
                expenseRepository,
                budgetRepository,
                userRepository,
                provider
        );

        alice = User.builder()
                .id(1L)
                .fullName("Alice")
                .email("alice@example.com")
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
    void queriesOnlyLoggedInUserExpensesAndSplitsByMonth() {
        YearMonth month = YearMonth.of(2026, 12);

        Expense decExpense = Expense.builder()
                .user(alice)
                .title("Lunch")
                .amount(new BigDecimal("1250.00"))
                .category("Food")
                .date(LocalDate.of(2026, 12, 8))
                .build();

        Expense novExpense = Expense.builder()
                .user(alice)
                .title("Prev Lunch")
                .amount(new BigDecimal("1000.00"))
                .category("Food")
                .date(LocalDate.of(2026, 11, 12))
                .build();

        Expense octExpense = Expense.builder()
                .user(alice)
                .title("Oct Bus")
                .amount(new BigDecimal("300.00"))
                .category("Travel")
                .date(LocalDate.of(2026, 10, 5))
                .build();

        Budget budget = Budget.builder()
                .user(alice)
                .category("Food")
                .amount(new BigDecimal("2000.00"))
                .build();

        when(expenseRepository.findByUserAndDateBetweenOrderByDateDescIdDesc(
                eq(alice),
                eq(LocalDate.of(2026, 9, 1)),
                eq(LocalDate.of(2026, 12, 31))
        )).thenReturn(List.of(decExpense, novExpense, octExpense));
        when(budgetRepository.findByUser(alice)).thenReturn(List.of(budget));

        SpendingInsightsResponse response = service.getSpendingInsights(month);

        ArgumentCaptor<SpendingAnalysisInput> captor =
                ArgumentCaptor.forClass(SpendingAnalysisInput.class);
        verify(provider).analyze(captor.capture());

        SpendingAnalysisInput captured = captor.getValue();
        assertEquals(1, captured.getCurrentMonthExpenses().size());
        assertEquals(1, captured.getPreviousMonthExpenses().size());
        assertEquals(2, captured.getPriorBaselineExpenses().size());

        assertEquals(new BigDecimal("1250.00"), response.getTotalMonthlySpending());
        assertEquals(new BigDecimal("25.00"), response.getMonthlyComparison().getChangePercent());
        verify(expenseRepository, never()).findAll();
        verify(budgetRepository, never()).findAll();
    }

    @Test
    void sharedLoaderPreservesThreeMonthWindowBoundariesAndIgnoresNullDates() {
        YearMonth month = YearMonth.of(2026, 12);

        Expense decFirst = Expense.builder()
                .user(alice)
                .title("Dec Start")
                .amount(new BigDecimal("800.00"))
                .category("Food")
                .date(LocalDate.of(2026, 12, 1))
                .build();
        Expense novEnd = Expense.builder()
                .user(alice)
                .title("Nov End")
                .amount(new BigDecimal("400.00"))
                .category("Food")
                .date(LocalDate.of(2026, 11, 30))
                .build();
        Expense sepFirst = Expense.builder()
                .user(alice)
                .title("Sep Start")
                .amount(new BigDecimal("900.00"))
                .category("Travel")
                .date(LocalDate.of(2026, 9, 1))
                .build();
        Expense nullDateExpense = Expense.builder()
                .user(alice)
                .title("Corrupt")
                .amount(new BigDecimal("500.00"))
                .category("Travel")
                .date(null)
                .build();

        when(expenseRepository.findByUserAndDateBetweenOrderByDateDescIdDesc(
                eq(alice),
                eq(LocalDate.of(2026, 9, 1)),
                eq(LocalDate.of(2026, 12, 31))
        )).thenReturn(List.of(decFirst, novEnd, sepFirst, nullDateExpense));
        when(budgetRepository.findByUser(alice)).thenReturn(List.of());

        service.getSpendingInsights(month, true);

        ArgumentCaptor<SpendingAnalysisInput> captor =
                ArgumentCaptor.forClass(SpendingAnalysisInput.class);
        verify(provider).analyze(captor.capture());
        SpendingAnalysisInput loaded = captor.getValue();

        assertEquals(alice.getId(), loaded.getUserId());
        assertEquals(month, loaded.getTargetMonth());
        assertTrue(loaded.isForceRefresh());
        assertEquals(1, loaded.getCurrentMonthExpenses().size());
        assertEquals(1, loaded.getPreviousMonthExpenses().size());
        assertEquals(2, loaded.getPriorBaselineExpenses().size());
    }
}
