package com.harsh.expensetracker.repository;

import com.harsh.expensetracker.entity.Notification;
import com.harsh.expensetracker.entity.NotificationType;
import com.harsh.expensetracker.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findByUserOrderByCreatedAtDescIdDesc(User user);

    long countByUserAndReadFalse(User user);

    boolean existsByUserAndBudgetIdAndTypeAndBudgetPeriod(
            User user,
            Long budgetId,
            NotificationType type,
            String budgetPeriod
    );

    List<Notification> findByUserAndReadFalse(User user);
}
