package com.harsh.expensetracker.repository;

import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface BudgetRepository extends JpaRepository<Budget, Long> {

    List<Budget> findByUser(User user);

    List<Budget> findByUserAndCategory(User user, String category);

    @Query("SELECT b FROM Budget b " +
            "WHERE b.user = :user " +
            "AND LOWER(TRIM(b.category)) = LOWER(TRIM(:category))")
    List<Budget> findByUserAndNormalizedCategory(
            @Param("user") User user,
            @Param("category") String category);
}