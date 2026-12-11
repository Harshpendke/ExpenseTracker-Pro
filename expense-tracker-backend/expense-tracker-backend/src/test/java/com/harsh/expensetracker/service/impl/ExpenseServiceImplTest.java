package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.ExpenseResponse;
import com.harsh.expensetracker.entity.Expense;
import com.harsh.expensetracker.entity.Role;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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

    @Test
    void getAllAndGetByIdEnforceUserIsolation() {
        User other = User.builder().id(2L).email("other@example.com").role(Role.USER).build();
        Expense own = Expense.builder()
                .id(11L)
                .user(user)
                .title("Groceries")
                .amount(new BigDecimal("500.00"))
                .category("Food")
                .date(LocalDate.now())
                .build();
        Expense others = Expense.builder()
                .id(12L)
                .user(other)
                .title("Secret")
                .amount(new BigDecimal("999.00"))
                .category("Other")
                .date(LocalDate.now())
                .build();

        Expense secondSameDate = Expense.builder()
                .id(15L)
                .title("Coffee")
                .amount(new BigDecimal("80.00"))
                .category("Food")
                .date(own.getDate())
                .user(user)
                .build();

        when(expenseRepository.findByUserOrderByDateDescIdDesc(user)).thenReturn(List.of(secondSameDate, own));
        when(expenseRepository.findById(11L)).thenReturn(Optional.of(own));
        when(expenseRepository.findById(12L)).thenReturn(Optional.of(others));

        List<ExpenseResponse> all = expenseService.getAllExpenses();
        assertEquals(2, all.size());
        assertEquals(15L, all.get(0).getId());
        assertEquals("Coffee", all.get(0).getTitle());
        assertEquals(11L, all.get(1).getId());
        assertEquals("Groceries", all.get(1).getTitle());

        ExpenseResponse found = expenseService.getExpenseById(11L);
        assertEquals(11L, found.getId());

        assertThrows(ResourceNotFoundException.class, () -> expenseService.getExpenseById(12L));
        assertThrows(ResourceNotFoundException.class, () -> expenseService.deleteExpense(12L));
    }

    @Test
    void normalizesCategoryOnCreateAndUpdateAndAvoidsRedundantCaseOnlyReevaluation() {
        Expense input = Expense.builder()
                .title("Coffee")
                .amount(new BigDecimal("150.00"))
                .category("  Food  ")
                .date(LocalDate.now())
                .build();
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpenseResponse created = expenseService.createExpense(input);
        assertEquals("Food", created.getCategory());
        verify(notificationService).evaluateUserBudgetsForCategory(user, "Food");

        Expense existing = Expense.builder()
                .id(55L)
                .user(user)
                .title("Coffee")
                .amount(new BigDecimal("150.00"))
                .category("Food")
                .date(LocalDate.now())
                .build();
        when(expenseRepository.findById(55L)).thenReturn(Optional.of(existing));

        Expense caseOnlyUpdate = Expense.builder()
                .title("Coffee")
                .amount(new BigDecimal("200.00"))
                .category(" food ")
                .date(LocalDate.now())
                .build();
        ExpenseResponse updatedSameCategory = expenseService.updateExpense(55L, caseOnlyUpdate);
        assertEquals("food", updatedSameCategory.getCategory());
        verify(notificationService, times(1)).evaluateUserBudgetsForCategory(user, "food");

        Expense blankUpdate = Expense.builder()
                .title("Coffee")
                .amount(new BigDecimal("200.00"))
                .category("   ")
                .date(LocalDate.now())
                .build();
        ExpenseResponse updatedBlank = expenseService.updateExpense(55L, blankUpdate);
        assertNull(updatedBlank.getCategory());
        verify(notificationService).evaluateUserBudgetsForCategory(user, null);
        verify(notificationService, times(2)).evaluateUserBudgetsForCategory(user, "food");

        assertThrows(IllegalArgumentException.class, () -> expenseService.createExpense(null));
    }

    @Test
    void usesExplicitNotificationMonthOnlyWithinUtcRolloverWindowWhenMonthDiffers() {
        Clock utcRolloverClock = Clock.fixed(Instant.parse("2026-11-30T20:00:00Z"), ZoneOffset.UTC);
        ExpenseServiceImpl fixedClockService = new ExpenseServiceImpl(
                expenseRepository,
                userRepository,
                notificationService,
                utcRolloverClock
        );
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        // Rollover expense (2026-12-01 created at 2026-11-30T20:00:00Z / 01:30 IST): uses explicit 2026-12 overload
        Expense dec1Create = Expense.builder()
                .title("Midnight Snack")
                .amount(new BigDecimal("500.00"))
                .category("Food")
                .date(LocalDate.of(2026, 12, 1))
                .build();
        fixedClockService.createExpense(dec1Create);
        verify(notificationService).evaluateUserBudgetsForCategory(user, "Food", YearMonth.of(2026, 12));
        verify(notificationService, never()).evaluateUserBudgetsForCategory(user, "Food");

        // Rollover update moving expense onto 2026-12-01 also uses explicit 2026-12 overload
        Expense existingNov = Expense.builder()
                .id(80L)
                .user(user)
                .title("Ride")
                .amount(new BigDecimal("300.00"))
                .category("Travel")
                .date(LocalDate.of(2026, 11, 30))
                .build();
        when(expenseRepository.findById(80L)).thenReturn(Optional.of(existingNov));
        fixedClockService.updateExpense(80L, Expense.builder()
                .title("Late Ride")
                .amount(new BigDecimal("350.00"))
                .category("Travel")
                .date(LocalDate.of(2026, 12, 1))
                .build());
        verify(notificationService).evaluateUserBudgetsForCategory(user, "Travel", YearMonth.of(2026, 12));

        // Same-month expense on 2026-11-30 keeps 2-argument call
        fixedClockService.createExpense(Expense.builder()
                .title("Dinner")
                .amount(new BigDecimal("400.00"))
                .category("Snacks")
                .date(LocalDate.of(2026, 11, 30))
                .build());
        verify(notificationService).evaluateUserBudgetsForCategory(user, "Snacks");

        // Backdated expense outside +-1 day rollover window must NOT trigger historical month overload
        fixedClockService.createExpense(Expense.builder()
                .title("Old Ticket")
                .amount(new BigDecimal("900.00"))
                .category("Health")
                .date(LocalDate.of(2026, 10, 15))
                .build());
        verify(notificationService).evaluateUserBudgetsForCategory(user, "Health");
        verify(notificationService, never()).evaluateUserBudgetsForCategory(eq(user), eq("Health"), any(YearMonth.class));
    }
}
