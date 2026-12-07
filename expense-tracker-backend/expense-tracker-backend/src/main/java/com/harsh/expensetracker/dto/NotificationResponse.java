package com.harsh.expensetracker.dto;

import com.harsh.expensetracker.entity.NotificationType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Builder
@AllArgsConstructor
public class NotificationResponse {

    private Long id;
    private Long budgetId;
    private String category;
    private String title;
    private String message;
    private NotificationType type;
    private String budgetPeriod;
    private boolean read;
    private LocalDateTime createdAt;
    private LocalDateTime readAt;
}
