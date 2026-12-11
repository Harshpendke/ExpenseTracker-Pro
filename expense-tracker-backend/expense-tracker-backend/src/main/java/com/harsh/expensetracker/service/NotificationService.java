package com.harsh.expensetracker.service;

import com.harsh.expensetracker.dto.NotificationResponse;
import com.harsh.expensetracker.dto.UnreadCountResponse;
import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.User;

import java.time.YearMonth;
import java.util.List;

public interface NotificationService {

    List<NotificationResponse> getNotificationsForCurrentUser();

    UnreadCountResponse getUnreadCountForCurrentUser();

    NotificationResponse markAsRead(Long id);

    List<NotificationResponse> markAllAsRead();

    void evaluateUserBudgetsForCategory(User user, String category);

    void evaluateUserBudgetsForCategory(User user, String category, YearMonth month);

    void evaluateBudget(Budget budget);

    void evaluateBudget(Budget budget, YearMonth month);
}
