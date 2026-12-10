package com.harsh.expensetracker.repository;

import com.harsh.expensetracker.entity.GroupExpense;
import com.harsh.expensetracker.entity.GroupExpenseSplit;
import com.harsh.expensetracker.entity.SplitPaymentStatus;
import com.harsh.expensetracker.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface GroupExpenseSplitRepository
        extends JpaRepository<GroupExpenseSplit, Long> {

    List<GroupExpenseSplit> findByGroupExpense(GroupExpense groupExpense);

    List<GroupExpenseSplit> findByUser(User user);

    boolean existsByGroupExpenseAndPaymentStatus(
            GroupExpense groupExpense,
            SplitPaymentStatus paymentStatus);

    void deleteByGroupExpense(GroupExpense groupExpense);
}