package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.BudgetResponse;
import com.harsh.expensetracker.dto.BudgetSummaryResponse;
import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.Role;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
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

        when(budgetRepository.findById(10L)).thenReturn(Optional.of(budget));

        when(expenseRepository.sumAmountByUserAndCategory(alice, "Food"))
                .thenReturn(new BigDecimal("2500.00"));
        BudgetSummaryResponse ok = budgetService.getBudgetSummary(10L);
        assertEquals("WITHIN_BUDGET", ok.getStatus());
        assertEquals(new BigDecimal("50.00"), ok.getPercentageUsed());

        when(expenseRepository.sumAmountByUserAndCategory(alice, "Food"))
                .thenReturn(new BigDecimal("4000.00"));
        BudgetSummaryResponse warn = budgetService.getBudgetSummary(10L);
        assertEquals("WARNING", warn.getStatus());
        assertEquals(new BigDecimal("80.00"), warn.getPercentageUsed());

        when(expenseRepository.sumAmountByUserAndCategory(alice, "Food"))
                .thenReturn(new BigDecimal("5500.00"));
        BudgetSummaryResponse exceeded = budgetService.getBudgetSummary(10L);
        assertEquals("EXCEEDED", exceeded.getStatus());
        assertEquals(new BigDecimal("-500.00"), exceeded.getRemaining());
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
}
