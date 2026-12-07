package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.entity.Expense;
import com.harsh.expensetracker.entity.Role;
import com.harsh.expensetracker.entity.User;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExpenseServiceImplTest {

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private ExpenseServiceImpl expenseService;

    private User user;

    @BeforeEach
    void setUp() {
        user = User.builder()
                .id(1L)
                .fullName("Test User")
                .email("user@example.com")
                .password("hashed")
                .role(Role.USER)
                .build();

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user.getEmail(), null, List.of())
        );
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createExpenseTriggersBudgetEvaluation() {
        Expense input = Expense.builder()
                .title("Lunch")
                .amount(new BigDecimal("4000.00"))
                .category("Food")
                .date(LocalDate.now())
                .build();

        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        expenseService.createExpense(input);

        verify(notificationService).evaluateUserBudgetsForCategory(user, "Food");
    }

    @Test
    void updateExpenseReevaluatesOldAndNewCategories() {
        Expense existing = Expense.builder()
                .id(5L)
                .user(user)
                .title("Lunch")
                .amount(new BigDecimal("1000.00"))
                .category("Food")
                .date(LocalDate.now())
                .build();

        Expense update = Expense.builder()
                .title("Cab")
                .amount(new BigDecimal("1500.00"))
                .category("Travel")
                .date(LocalDate.now())
                .build();

        when(expenseRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        expenseService.updateExpense(5L, update);

        verify(notificationService).evaluateUserBudgetsForCategory(user, "Travel");
        verify(notificationService).evaluateUserBudgetsForCategory(user, "Food");
    }

    @Test
    void deleteExpenseTriggersBudgetEvaluation() {
        Expense existing = Expense.builder()
                .id(7L)
                .user(user)
                .title("Dinner")
                .amount(new BigDecimal("1000.00"))
                .category("Food")
                .date(LocalDate.now())
                .build();

        when(expenseRepository.findById(7L)).thenReturn(Optional.of(existing));

        expenseService.deleteExpense(7L);

        verify(expenseRepository).delete(existing);
        verify(notificationService).evaluateUserBudgetsForCategory(user, "Food");
    }
}
