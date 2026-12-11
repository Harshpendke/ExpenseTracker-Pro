package com.harsh.expensetracker.repository;

import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.GroupExpense;
import com.harsh.expensetracker.entity.GroupExpenseSplit;
import com.harsh.expensetracker.entity.SplitPaymentStatus;
import com.harsh.expensetracker.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface GroupExpenseSplitRepository
        extends JpaRepository<GroupExpenseSplit, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from GroupExpenseSplit s where s.id = :id")
    Optional<GroupExpenseSplit> findByIdForUpdate(@Param("id") Long id);

    List<GroupExpenseSplit> findByGroupExpense(GroupExpense groupExpense);

    @Query("select s from GroupExpenseSplit s " +
            "join fetch s.groupExpense e " +
            "join fetch e.paidBy " +
            "join fetch s.user " +
            "where e.group = :group")
    List<GroupExpenseSplit> findByGroupWithExpenseAndUsers(@Param("group") ExpenseGroup group);

    List<GroupExpenseSplit> findByUser(User user);

    boolean existsByGroupExpenseAndPaymentStatus(
            GroupExpense groupExpense,
            SplitPaymentStatus paymentStatus);

    @Query("select (count(s) > 0) from GroupExpenseSplit s " +
            "where s.groupExpense.group = :group " +
            "and s.user = :user " +
            "and s.paymentStatus = :status " +
            "and s.groupExpense.paidBy <> :user " +
            "and s.shareAmount > 0")
    boolean existsUnpaidNonSelfShareForUser(
            @Param("group") ExpenseGroup group,
            @Param("user") User user,
            @Param("status") SplitPaymentStatus status);

    @Query("select (count(s) > 0) from GroupExpenseSplit s " +
            "where s.groupExpense.group = :group " +
            "and s.groupExpense.paidBy = :payer " +
            "and s.paymentStatus = :status " +
            "and s.user <> :payer " +
            "and s.shareAmount > 0")
    boolean existsUnpaidReceivableForPayer(
            @Param("group") ExpenseGroup group,
            @Param("payer") User payer,
            @Param("status") SplitPaymentStatus status);

    void deleteByGroupExpense(GroupExpense groupExpense);
}