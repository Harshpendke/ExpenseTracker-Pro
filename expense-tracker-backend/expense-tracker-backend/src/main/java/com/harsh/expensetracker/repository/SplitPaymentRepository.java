package com.harsh.expensetracker.repository;

import com.harsh.expensetracker.entity.GroupExpenseSplit;
import com.harsh.expensetracker.entity.PaymentStatus;
import com.harsh.expensetracker.entity.SplitPayment;
import com.harsh.expensetracker.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SplitPaymentRepository extends JpaRepository<SplitPayment, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from SplitPayment p where p.id = :id")
    Optional<SplitPayment> findByIdForUpdate(@Param("id") Long id);

    List<SplitPayment> findByGroupRefOrderByCreatedAtDesc(Long groupRef);

    List<SplitPayment> findBySplit(GroupExpenseSplit split);

    List<SplitPayment> findBySplitAndStatus(
            GroupExpenseSplit split,
            PaymentStatus status);

    boolean existsByExpenseRefAndStatus(
            Long expenseRef,
            PaymentStatus status);

    @Query("select (count(p) > 0) from SplitPayment p " +
            "where p.groupRef = :groupId " +
            "and p.status = :status " +
            "and (p.payer = :user or p.receiver = :user)")
    boolean existsForGroupAndParticipantAndStatus(
            @Param("groupId") Long groupId,
            @Param("user") User user,
            @Param("status") PaymentStatus status);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update SplitPayment p set p.status = :rejectedStatus, p.pendingSplitId = null " +
            "where p.expenseRef = :expenseId and p.status = :pendingStatus")
    void rejectPendingForExpense(
            @Param("expenseId") Long expenseId,
            @Param("pendingStatus") PaymentStatus pendingStatus,
            @Param("rejectedStatus") PaymentStatus rejectedStatus);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update SplitPayment p set p.split = null where p.expenseRef = :expenseId")
    void detachSplitsForExpense(@Param("expenseId") Long expenseId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update SplitPayment p set p.expense = null where p.expenseRef = :expenseId")
    void detachExpense(@Param("expenseId") Long expenseId);

    @Modifying(flushAutomatically = true)
    @Query("update SplitPayment p set p.split = null where p.groupRef = :groupId")
    void detachSplitsForGroup(@Param("groupId") Long groupId);

    @Modifying(flushAutomatically = true)
    @Query("update SplitPayment p set p.expense = null where p.groupRef = :groupId")
    void detachExpensesForGroup(@Param("groupId") Long groupId);

    @Modifying(flushAutomatically = true)
    @Query("update SplitPayment p set p.group = null where p.groupRef = :groupId")
    void detachGroup(@Param("groupId") Long groupId);
}
