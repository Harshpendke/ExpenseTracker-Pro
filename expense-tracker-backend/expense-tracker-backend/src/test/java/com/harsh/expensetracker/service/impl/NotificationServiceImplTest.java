package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.NotificationResponse;
import com.harsh.expensetracker.dto.UnreadCountResponse;
import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.Notification;
import com.harsh.expensetracker.entity.NotificationType;
import com.harsh.expensetracker.entity.Role;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.AccessDeniedException;
import com.harsh.expensetracker.repository.BudgetRepository;
import com.harsh.expensetracker.repository.ExpenseRepository;
import com.harsh.expensetracker.repository.NotificationRepository;
import com.harsh.expensetracker.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
class NotificationServiceImplTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private BudgetRepository budgetRepository;

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private NotificationServiceImpl notificationService;

    private User alice;
    private User bob;
    private Budget foodBudget;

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

        foodBudget = Budget.builder()
                .id(10L)
                .user(alice)
                .category("Food")
                .amount(new BigDecimal("5000.00"))
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate(User user) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user.getEmail(), null, List.of())
        );
    }

    @Test
    void generatesWarningNotificationAt80Percent() {
        YearMonth currentMonth = YearMonth.now();
        LocalDate monthStart = currentMonth.atDay(1);
        LocalDate monthEnd = currentMonth.atEndOfMonth();

        when(budgetRepository.findByUserAndNormalizedCategory(alice, "Food"))
                .thenReturn(List.of(foodBudget));
        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd))
                .thenReturn(new BigDecimal("4000.00"));
        when(notificationRepository.existsByUserAndBudgetIdAndTypeAndBudgetPeriod(
                alice, 10L, NotificationType.WARNING, currentMonth.toString()))
                .thenReturn(false);

        notificationService.evaluateUserBudgetsForCategory(alice, "Food");

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());

        Notification saved = captor.getValue();
        assertEquals(NotificationType.WARNING, saved.getType());
        assertEquals(10L, saved.getBudgetId());
        assertEquals("Food", saved.getCategory());
        assertFalse(saved.isRead());
        assertTrue(saved.getTitle().contains("Warning"));
    }

    @Test
    void generatesExceededNotificationAt100Percent() {
        YearMonth currentMonth = YearMonth.now();
        LocalDate monthStart = currentMonth.atDay(1);
        LocalDate monthEnd = currentMonth.atEndOfMonth();

        when(budgetRepository.findByUserAndNormalizedCategory(alice, "Food"))
                .thenReturn(List.of(foodBudget));
        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd))
                .thenReturn(new BigDecimal("5000.00"));
        when(notificationRepository.existsByUserAndBudgetIdAndTypeAndBudgetPeriod(
                alice, 10L, NotificationType.EXCEEDED, currentMonth.toString()))
                .thenReturn(false);

        notificationService.evaluateUserBudgetsForCategory(alice, "Food");

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());

        Notification saved = captor.getValue();
        assertEquals(NotificationType.EXCEEDED, saved.getType());
        assertEquals(10L, saved.getBudgetId());
        assertTrue(saved.getTitle().contains("Exceeded"));
    }

    @Test
    void preventsDuplicateNotificationForSameBudgetThresholdAndPeriod() {
        YearMonth currentMonth = YearMonth.now();
        LocalDate monthStart = currentMonth.atDay(1);
        LocalDate monthEnd = currentMonth.atEndOfMonth();

        when(budgetRepository.findByUserAndNormalizedCategory(alice, "Food"))
                .thenReturn(List.of(foodBudget));
        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd))
                .thenReturn(new BigDecimal("4200.00"));
        when(notificationRepository.existsByUserAndBudgetIdAndTypeAndBudgetPeriod(
                alice, 10L, NotificationType.WARNING, currentMonth.toString()))
                .thenReturn(true);

        notificationService.evaluateUserBudgetsForCategory(alice, "Food");

        verify(notificationRepository, never()).save(any());
    }

    @Test
    void matchesBudgetsCaseAndWhitespaceInsensitivelyAndFormatsRoundedPercentConsistently() {
        YearMonth currentMonth = YearMonth.now();
        LocalDate monthStart = currentMonth.atDay(1);
        LocalDate monthEnd = currentMonth.atEndOfMonth();

        when(budgetRepository.findByUserAndNormalizedCategory(alice, "food"))
                .thenReturn(List.of(foodBudget));
        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd))
                .thenReturn(new BigDecimal("4999.70"));
        when(notificationRepository.existsByUserAndBudgetIdAndTypeAndBudgetPeriod(
                alice, 10L, NotificationType.WARNING, currentMonth.toString()))
                .thenReturn(false);

        notificationService.evaluateUserBudgetsForCategory(alice, "  food  ");

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());

        Notification saved = captor.getValue();
        assertEquals(NotificationType.WARNING, saved.getType());
        assertTrue(saved.getMessage().contains("99.99%"), saved.getMessage());
    }

    @Test
    void ignoresNullZeroSpentOrInvalidBudgetSafely() {
        YearMonth currentMonth = YearMonth.now();
        LocalDate monthStart = currentMonth.atDay(1);
        LocalDate monthEnd = currentMonth.atEndOfMonth();

        notificationService.evaluateBudget(null);
        notificationService.evaluateBudget(Budget.builder()
                .id(10L).user(alice).category("Food").amount(BigDecimal.ZERO).build());
        notificationService.evaluateBudget(Budget.builder()
                .id(10L).user(alice).category("   ").amount(new BigDecimal("1000.00")).build());
        notificationService.evaluateUserBudgetsForCategory(alice, "   ");

        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd)).thenReturn(null);
        notificationService.evaluateBudget(foodBudget);

        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", monthStart, monthEnd)).thenReturn(BigDecimal.ZERO);
        notificationService.evaluateBudget(foodBudget);

        verify(notificationRepository, never()).save(any());
    }

    @Test
    void marksOwnNotificationAsReadAndUpdatesUnreadCount() {
        authenticate(alice);
        Notification notification = Notification.builder()
                .id(101L)
                .user(alice)
                .budgetId(10L)
                .category("Food")
                .title("Budget Warning: Food")
                .message("80% reached")
                .type(NotificationType.WARNING)
                .budgetPeriod(YearMonth.now().toString())
                .read(false)
                .build();

        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(alice));
        when(notificationRepository.findById(101L)).thenReturn(Optional.of(notification));
        when(notificationRepository.save(any(Notification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(notificationRepository.countByUserAndReadFalse(alice)).thenReturn(0L);

        NotificationResponse response = notificationService.markAsRead(101L);
        UnreadCountResponse unread = notificationService.getUnreadCountForCurrentUser();

        assertTrue(response.isRead());
        assertNotNull(response.getReadAt());
        assertEquals(0L, unread.getUnreadCount());
    }

    @Test
    void rejectsAccessToAnotherUsersNotification() {
        authenticate(bob);
        Notification alicesNotification = Notification.builder()
                .id(101L)
                .user(alice)
                .budgetId(10L)
                .category("Food")
                .title("Budget Warning: Food")
                .message("80% reached")
                .type(NotificationType.WARNING)
                .budgetPeriod(YearMonth.now().toString())
                .read(false)
                .build();

        when(userRepository.findByEmail("bob@example.com")).thenReturn(Optional.of(bob));
        when(notificationRepository.findById(101L)).thenReturn(Optional.of(alicesNotification));

        assertThrows(AccessDeniedException.class, () -> notificationService.markAsRead(101L));
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void marksAllUnreadNotificationsAsReadForCurrentUser() {
        authenticate(alice);
        Notification n1 = Notification.builder()
                .id(101L).user(alice).budgetId(10L).category("Food")
                .title("Warning").message("80%").type(NotificationType.WARNING)
                .budgetPeriod(YearMonth.now().toString()).read(false).build();
        Notification n2 = Notification.builder()
                .id(102L).user(alice).budgetId(11L).category("Travel")
                .title("Exceeded").message("100%").type(NotificationType.EXCEEDED)
                .budgetPeriod(YearMonth.now().toString()).read(false).build();

        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(alice));
        when(notificationRepository.findByUserAndReadFalse(alice)).thenReturn(List.of(n1, n2));
        when(notificationRepository.findByUserOrderByCreatedAtDescIdDesc(alice)).thenReturn(List.of(n1, n2));

        List<NotificationResponse> result = notificationService.markAllAsRead();

        assertEquals(2, result.size());
        assertTrue(result.stream().allMatch(NotificationResponse::isRead));
        assertNotNull(n1.getReadAt());
        assertNotNull(n2.getReadAt());
        verify(notificationRepository).saveAll(List.of(n1, n2));
    }

    @Test
    void evaluatesExplicitTargetMonthAndStoresConsistentBudgetPeriod() {
        Clock utcRolloverClock = Clock.fixed(Instant.parse("2026-11-30T20:00:00Z"), ZoneOffset.UTC);
        NotificationServiceImpl fixedClockService = new NotificationServiceImpl(
                notificationRepository,
                budgetRepository,
                expenseRepository,
                userRepository,
                utcRolloverClock
        );

        LocalDate decStart = LocalDate.of(2026, 12, 1);
        LocalDate decEnd = LocalDate.of(2026, 12, 31);

        when(budgetRepository.findByUserAndNormalizedCategory(alice, "Food"))
                .thenReturn(List.of(foodBudget));
        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", decStart, decEnd))
                .thenReturn(new BigDecimal("4500.00"));
        when(notificationRepository.existsByUserAndBudgetIdAndTypeAndBudgetPeriod(
                alice, 10L, NotificationType.WARNING, "2026-12"))
                .thenReturn(false);

        fixedClockService.evaluateUserBudgetsForCategory(alice, "Food", YearMonth.of(2026, 12));

        ArgumentCaptor<Notification> decCaptor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(decCaptor.capture());
        assertEquals("2026-12", decCaptor.getValue().getBudgetPeriod());
        assertEquals(NotificationType.WARNING, decCaptor.getValue().getType());

        // No-month call still uses clock's current month (2026-11)
        when(expenseRepository.sumAmountByUserAndNormalizedCategoryAndDateBetween(
                alice, "Food", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)))
                .thenReturn(new BigDecimal("5000.00"));
        when(notificationRepository.existsByUserAndBudgetIdAndTypeAndBudgetPeriod(
                alice, 10L, NotificationType.EXCEEDED, "2026-11"))
                .thenReturn(false);

        fixedClockService.evaluateBudget(foodBudget);

        ArgumentCaptor<Notification> novCaptor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(2)).save(novCaptor.capture());
        assertEquals("2026-11", novCaptor.getValue().getBudgetPeriod());
        assertEquals(NotificationType.EXCEEDED, novCaptor.getValue().getType());
    }
}
