package com.harsh.expensetracker.repository;

import com.harsh.expensetracker.entity.Expense;
import com.harsh.expensetracker.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Repository
public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    List<Expense> findByUser(User user);

    List<Expense> findByUserOrderByDateDescIdDesc(User user);

    List<Expense> findByUserAndDateBetweenOrderByDateDescIdDesc(
            User user,
            LocalDate startDate,
            LocalDate endDate);

    @Query("SELECT COALESCE(SUM(e.amount), 0) " +
            "FROM Expense e " +
            "WHERE e.user = :user " +
            "AND e.category IS NOT NULL " +
            "AND LOWER(TRIM(e.category)) = LOWER(TRIM(:category)) " +
            "AND e.date >= :startDate " +
            "AND e.date <= :endDate")
    BigDecimal sumAmountByUserAndNormalizedCategoryAndDateBetween(
            @Param("user") User user,
            @Param("category") String category,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);
}