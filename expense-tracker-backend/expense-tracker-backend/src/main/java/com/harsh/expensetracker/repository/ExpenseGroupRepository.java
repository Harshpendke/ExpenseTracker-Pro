package com.harsh.expensetracker.repository;

import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ExpenseGroupRepository extends JpaRepository<ExpenseGroup, Long> {

    List<ExpenseGroup> findByCreatedBy(User user);
}