package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.NotificationResponse;
import com.harsh.expensetracker.dto.UnreadCountResponse;
import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.Notification;
import com.harsh.expensetracker.entity.NotificationType;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.AccessDeniedException;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.repository.BudgetRepository;
import com.harsh.expensetracker.repository.ExpenseRepository;
import com.harsh.expensetracker.repository.NotificationRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.NotificationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;

@Service
public class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notificationRepository;
    private final BudgetRepository budgetRepository;
    private final ExpenseRepository expenseRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    @Autowired
    public NotificationServiceImpl(
            NotificationRepository notificationRepository,
            BudgetRepository budgetRepository,
            ExpenseRepository expenseRepository,
            UserRepository userRepository) {
        this(
                notificationRepository,
                budgetRepository,
                expenseRepository,
                userRepository,
                Clock.systemDefaultZone()
        );
    }

    NotificationServiceImpl(
            NotificationRepository notificationRepository,
            BudgetRepository budgetRepository,
            ExpenseRepository expenseRepository,
            UserRepository userRepository,
            Clock clock) {
        this.notificationRepository = notificationRepository;
        this.budgetRepository = budgetRepository;
        this.expenseRepository = expenseRepository;
        this.userRepository = userRepository;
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

    private NotificationResponse toResponse(Notification notification) {
        return NotificationResponse.builder()
                .id(notification.getId())
                .budgetId(notification.getBudgetId())
                .category(notification.getCategory())
                .title(notification.getTitle())
                .message(notification.getMessage())
                .type(notification.getType())
                .budgetPeriod(notification.getBudgetPeriod())
                .read(notification.isRead())
                .createdAt(notification.getCreatedAt())
                .readAt(notification.getReadAt())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationResponse> getNotificationsForCurrentUser() {
        User user = getLoggedInUser();

        return notificationRepository.findByUserOrderByCreatedAtDescIdDesc(user)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public UnreadCountResponse getUnreadCountForCurrentUser() {
        User user = getLoggedInUser();

        long count = notificationRepository.countByUserAndReadFalse(user);
        return UnreadCountResponse.builder()
                .unreadCount(count)
                .build();
    }

    @Override
    @Transactional
    public NotificationResponse markAsRead(Long id) {
        User user = getLoggedInUser();

        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Notification not found"));

        if (!notification.getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException(
                    "You do not have permission to access this notification");
        }

        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(LocalDateTime.now());
            notification = notificationRepository.save(notification);
        }

        return toResponse(notification);
    }

    @Override
    @Transactional
    public List<NotificationResponse> markAllAsRead() {
        User user = getLoggedInUser();
        List<Notification> unread = notificationRepository.findByUserAndReadFalse(user);

        if (!unread.isEmpty()) {
            LocalDateTime now = LocalDateTime.now();
            unread.forEach(item -> {
                item.setRead(true);
                item.setReadAt(now);
            });
            notificationRepository.saveAll(unread);
        }

        return notificationRepository.findByUserOrderByCreatedAtDescIdDesc(user)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public void evaluateUserBudgetsForCategory(User user, String category) {
        evaluateUserBudgetsForCategory(user, category, YearMonth.now(clock));
    }

    @Override
    @Transactional
    public void evaluateUserBudgetsForCategory(User user, String category, YearMonth month) {
        String normalizedCategory =
                BudgetCalculationSupport.normalizeCategory(category);
        if (user == null || normalizedCategory == null) {
            return;
        }

        List<Budget> matchingBudgets =
                budgetRepository.findByUserAndNormalizedCategory(
                        user,
                        normalizedCategory
                );

        for (Budget budget : matchingBudgets) {
            evaluateBudget(budget, month);
        }
    }

    @Override
    @Transactional
    public void evaluateBudget(Budget budget) {
        evaluateBudget(budget, YearMonth.now(clock));
    }

    @Override
    @Transactional
    public void evaluateBudget(Budget budget, YearMonth month) {
        if (budget == null
                || budget.getId() == null
                || budget.getUser() == null
                || budget.getAmount() == null
                || budget.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }

        String normalizedCategory =
                BudgetCalculationSupport.normalizeCategory(budget.getCategory());
        if (normalizedCategory == null) {
            return;
        }

        YearMonth currentMonth = month != null ? month : YearMonth.now(clock);
        LocalDate monthStart = currentMonth.atDay(1);
        LocalDate monthEnd = currentMonth.atEndOfMonth();

        BigDecimal spent = expenseRepository
                .sumAmountByUserAndNormalizedCategoryAndDateBetween(
                        budget.getUser(),
                        normalizedCategory,
                        monthStart,
                        monthEnd
                );

        BigDecimal safeSpent = (spent == null ? BigDecimal.ZERO : spent)
                .setScale(2, RoundingMode.HALF_UP);

        if (safeSpent.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }

        BigDecimal percentageUsed =
                BudgetCalculationSupport.calculatePercentageUsed(
                        safeSpent,
                        budget.getAmount()
                );

        NotificationType targetType = null;
        if (percentageUsed.compareTo(BudgetCalculationSupport.EXCEEDED_THRESHOLD) >= 0) {
            targetType = NotificationType.EXCEEDED;
        } else if (percentageUsed.compareTo(BudgetCalculationSupport.WARNING_THRESHOLD) >= 0) {
            targetType = NotificationType.WARNING;
        }

        if (targetType == null) {
            return;
        }

        String period = currentMonth.toString();
        boolean alreadyExists = notificationRepository
                .existsByUserAndBudgetIdAndTypeAndBudgetPeriod(
                        budget.getUser(),
                        budget.getId(),
                        targetType,
                        period
                );

        if (alreadyExists) {
            return;
        }

        String formattedPct = BudgetCalculationSupport.formatPercent(percentageUsed);
        String spentText = formatInr(safeSpent);
        String limitText = formatInr(budget.getAmount());

        String title;
        String message;
        if (targetType == NotificationType.EXCEEDED) {
            title = "Budget Exceeded: " + normalizedCategory;
            message = String.format(
                    "Spending for %s reached %s%% (%s of %s).",
                    normalizedCategory,
                    formattedPct,
                    spentText,
                    limitText
            );
        } else {
            title = "Budget Warning: " + normalizedCategory;
            message = String.format(
                    "Spending for %s reached %s%% (%s of %s).",
                    normalizedCategory,
                    formattedPct,
                    spentText,
                    limitText
            );
        }

        Notification notification = Notification.builder()
                .user(budget.getUser())
                .budgetId(budget.getId())
                .category(normalizedCategory)
                .title(title)
                .message(message)
                .type(targetType)
                .budgetPeriod(period)
                .read(false)
                .build();

        notificationRepository.save(notification);
    }

    private String formatInr(BigDecimal amount) {
        NumberFormat formatter = NumberFormat.getCurrencyInstance(Locale.of("en", "IN"));
        formatter.setMaximumFractionDigits(2);
        formatter.setMinimumFractionDigits(0);
        return formatter.format(amount);
    }
}
