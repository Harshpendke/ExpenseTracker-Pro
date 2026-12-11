package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.GroupExpense;
import com.harsh.expensetracker.entity.GroupExpenseSplit;
import com.harsh.expensetracker.entity.PaymentMethod;
import com.harsh.expensetracker.entity.PaymentStatus;
import com.harsh.expensetracker.entity.Role;
import com.harsh.expensetracker.entity.SplitPayment;
import com.harsh.expensetracker.entity.SplitPaymentStatus;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.AccessDeniedException;
import com.harsh.expensetracker.repository.ExpenseGroupRepository;
import com.harsh.expensetracker.repository.GroupExpenseRepository;
import com.harsh.expensetracker.repository.GroupExpenseSplitRepository;
import com.harsh.expensetracker.repository.GroupMemberRepository;
import com.harsh.expensetracker.repository.SplitPaymentRepository;
import com.harsh.expensetracker.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GroupExpenseServiceImplTest {

    @Mock
    private GroupExpenseRepository groupExpenseRepository;

    @Mock
    private GroupExpenseSplitRepository groupExpenseSplitRepository;

    @Mock
    private ExpenseGroupRepository expenseGroupRepository;

    @Mock
    private GroupMemberRepository groupMemberRepository;

    @Mock
    private SplitPaymentRepository splitPaymentRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private EntityManager entityManager;

    @InjectMocks
    private GroupExpenseServiceImpl groupExpenseService;

    private User creator;
    private User payer;
    private User otherMember;
    private ExpenseGroup group;
    private GroupExpense expense;

    @BeforeEach
    void setUp() {
        creator = User.builder().id(1L).fullName("Creator").email("creator@example.com").role(Role.USER).build();
        payer = User.builder().id(2L).fullName("Payer").email("payer@example.com").role(Role.USER).build();
        otherMember = User.builder().id(3L).fullName("Other").email("other@example.com").role(Role.USER).build();

        group = ExpenseGroup.builder().id(10L).name("Trip").createdBy(creator).build();
        expense = GroupExpense.builder()
                .id(20L)
                .group(group)
                .paidBy(payer)
                .title("Cab")
                .amount(new BigDecimal("600.00"))
                .date(LocalDate.now())
                .build();

        when(expenseGroupRepository.findById(10L)).thenReturn(Optional.of(group));
        when(groupExpenseRepository.findById(20L)).thenReturn(Optional.of(expense));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate(User user) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user.getEmail(), null, List.of())
        );
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
    }

    @Test
    void creatorCanDeleteEligibleExpensePaidByAnotherMemberInOrder() {
        authenticate(creator);
        when(groupMemberRepository.existsByGroupAndUser(group, creator)).thenReturn(false);
        when(splitPaymentRepository.existsByExpenseRefAndStatus(20L, PaymentStatus.CONFIRMED)).thenReturn(false);
        when(groupExpenseSplitRepository.existsByGroupExpenseAndPaymentStatus(expense, SplitPaymentStatus.PAID))
                .thenReturn(false);

        groupExpenseService.deleteGroupExpense(10L, 20L);

        InOrder order = inOrder(splitPaymentRepository, groupExpenseSplitRepository, groupExpenseRepository);
        order.verify(splitPaymentRepository).rejectPendingForExpense(20L, PaymentStatus.PENDING, PaymentStatus.REJECTED);
        order.verify(splitPaymentRepository).detachSplitsForExpense(20L);
        order.verify(splitPaymentRepository).detachExpense(20L);
        order.verify(groupExpenseSplitRepository).deleteByGroupExpense(expense);
        order.verify(groupExpenseRepository).delete(expense);
    }

    @Test
    void expensePayerCanDeleteEligibleExpense() {
        authenticate(payer);
        when(groupMemberRepository.existsByGroupAndUser(group, payer)).thenReturn(true);
        when(splitPaymentRepository.existsByExpenseRefAndStatus(20L, PaymentStatus.CONFIRMED)).thenReturn(false);
        when(groupExpenseSplitRepository.existsByGroupExpenseAndPaymentStatus(expense, SplitPaymentStatus.PAID))
                .thenReturn(false);

        groupExpenseService.deleteGroupExpense(10L, 20L);

        verify(splitPaymentRepository).rejectPendingForExpense(20L, PaymentStatus.PENDING, PaymentStatus.REJECTED);
        verify(groupExpenseRepository).delete(expense);
    }

    @Test
    void otherGroupMemberCannotDeleteExpense() {
        authenticate(otherMember);
        when(groupMemberRepository.existsByGroupAndUser(group, otherMember)).thenReturn(true);

        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> groupExpenseService.deleteGroupExpense(10L, 20L));
        assertEquals("Only the group creator or expense payer can delete this shared expense", ex.getMessage());

        verify(splitPaymentRepository, never()).rejectPendingForExpense(any(), any(), any());
        verify(splitPaymentRepository, never()).detachSplitsForExpense(any());
        verify(groupExpenseRepository, never()).delete(any());
    }

    @Test
    void confirmedPaymentBlocksDeletion() {
        authenticate(creator);
        when(groupMemberRepository.existsByGroupAndUser(group, creator)).thenReturn(false);
        when(splitPaymentRepository.existsByExpenseRefAndStatus(20L, PaymentStatus.CONFIRMED)).thenReturn(true);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> groupExpenseService.deleteGroupExpense(10L, 20L));
        assertEquals("Cannot delete a shared expense with confirmed or paid shares", ex.getMessage());

        verify(splitPaymentRepository, never()).rejectPendingForExpense(any(), any(), any());
        verify(splitPaymentRepository, never()).detachSplitsForExpense(any());
        verify(groupExpenseSplitRepository, never()).deleteByGroupExpense(any());
        verify(groupExpenseRepository, never()).delete(any());
    }

    @Test
    void paidSplitBlocksDeletion() {
        authenticate(payer);
        when(groupMemberRepository.existsByGroupAndUser(group, payer)).thenReturn(true);
        when(splitPaymentRepository.existsByExpenseRefAndStatus(20L, PaymentStatus.CONFIRMED)).thenReturn(false);
        when(groupExpenseSplitRepository.existsByGroupExpenseAndPaymentStatus(expense, SplitPaymentStatus.PAID))
                .thenReturn(true);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> groupExpenseService.deleteGroupExpense(10L, 20L));
        assertEquals("Cannot delete a shared expense with confirmed or paid shares", ex.getMessage());

        verify(splitPaymentRepository, never()).rejectPendingForExpense(any(), any(), any());
        verify(splitPaymentRepository, never()).detachSplitsForExpense(any());
        verify(groupExpenseSplitRepository, never()).deleteByGroupExpense(any());
        verify(groupExpenseRepository, never()).delete(any());
    }

    @Test
    void locksSplitsInAscendingIdOrderBeforePaymentsAndRechecksPendingState() {
        authenticate(creator);
        when(groupMemberRepository.existsByGroupAndUser(group, creator)).thenReturn(false);

        GroupExpenseSplit split30 = GroupExpenseSplit.builder()
                .id(30L).groupExpense(expense).user(creator)
                .shareAmount(new BigDecimal("300.00")).paymentStatus(SplitPaymentStatus.UNPAID).build();
        GroupExpenseSplit split40 = GroupExpenseSplit.builder()
                .id(40L).groupExpense(expense).user(payer)
                .shareAmount(new BigDecimal("300.00")).paymentStatus(SplitPaymentStatus.UNPAID).build();
        SplitPayment pending51 = SplitPayment.builder()
                .id(51L).groupRef(10L).expenseRef(20L).split(split30).pendingSplitId(30L)
                .payer(creator).receiver(payer).amount(new BigDecimal("300.00"))
                .method(PaymentMethod.IN_APP).status(PaymentStatus.PENDING).build();

        // Return out of ID order intentionally to verify ascending lock sort
        when(groupExpenseSplitRepository.findByGroupExpense(expense)).thenReturn(List.of(split40, split30));
        when(groupExpenseSplitRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(split30));
        when(groupExpenseSplitRepository.findByIdForUpdate(40L)).thenReturn(Optional.of(split40));
        when(splitPaymentRepository.findBySplit(split30)).thenReturn(List.of(pending51));
        when(splitPaymentRepository.findBySplit(split40)).thenReturn(List.of());
        when(splitPaymentRepository.findByIdForUpdate(51L)).thenReturn(Optional.of(pending51));
        when(splitPaymentRepository.existsByExpenseRefAndStatus(20L, PaymentStatus.CONFIRMED)).thenReturn(false);
        when(groupExpenseSplitRepository.existsByGroupExpenseAndPaymentStatus(expense, SplitPaymentStatus.PAID))
                .thenReturn(false);

        groupExpenseService.deleteGroupExpense(10L, 20L);

        InOrder order = inOrder(groupExpenseSplitRepository, splitPaymentRepository, groupExpenseRepository);
        order.verify(groupExpenseSplitRepository).findByIdForUpdate(30L);
        order.verify(groupExpenseSplitRepository).findByIdForUpdate(40L);
        order.verify(splitPaymentRepository).findByIdForUpdate(51L);
        order.verify(splitPaymentRepository).rejectPendingForExpense(20L, PaymentStatus.PENDING, PaymentStatus.REJECTED);
        order.verify(splitPaymentRepository).detachSplitsForExpense(20L);
        order.verify(splitPaymentRepository).detachExpense(20L);
        order.verify(groupExpenseSplitRepository).deleteByGroupExpense(expense);
        order.verify(groupExpenseRepository).delete(expense);
    }

    @Test
    void blocksDeletionWhenLockedSplitBecomesPaidAfterInitialRead() {
        authenticate(creator);
        when(groupMemberRepository.existsByGroupAndUser(group, creator)).thenReturn(false);

        GroupExpenseSplit staleUnpaid = GroupExpenseSplit.builder()
                .id(30L).groupExpense(expense).user(otherMember)
                .shareAmount(new BigDecimal("300.00")).paymentStatus(SplitPaymentStatus.UNPAID).build();
        GroupExpenseSplit freshPaid = GroupExpenseSplit.builder()
                .id(30L).groupExpense(expense).user(otherMember)
                .shareAmount(new BigDecimal("300.00")).paymentStatus(SplitPaymentStatus.PAID).build();

        when(groupExpenseSplitRepository.findByGroupExpense(expense)).thenReturn(List.of(staleUnpaid));
        when(groupExpenseSplitRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(freshPaid));
        when(splitPaymentRepository.findBySplit(freshPaid)).thenReturn(List.of());
        when(splitPaymentRepository.existsByExpenseRefAndStatus(20L, PaymentStatus.CONFIRMED)).thenReturn(false);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> groupExpenseService.deleteGroupExpense(10L, 20L));
        assertEquals("Cannot delete a shared expense with confirmed or paid shares", ex.getMessage());

        verify(splitPaymentRepository, never()).rejectPendingForExpense(any(), any(), any());
        verify(groupExpenseRepository, never()).delete(any());
    }

    @Test
    void blocksDeletionWhenLockedPaymentBecomesConfirmedAfterInitialRead() {
        authenticate(creator);
        when(groupMemberRepository.existsByGroupAndUser(group, creator)).thenReturn(false);

        GroupExpenseSplit split30 = GroupExpenseSplit.builder()
                .id(30L).groupExpense(expense).user(otherMember)
                .shareAmount(new BigDecimal("300.00")).paymentStatus(SplitPaymentStatus.UNPAID).build();
        SplitPayment stalePending = SplitPayment.builder()
                .id(51L).groupRef(10L).expenseRef(20L).split(split30).pendingSplitId(30L)
                .payer(otherMember).receiver(payer).amount(new BigDecimal("300.00"))
                .method(PaymentMethod.IN_APP).status(PaymentStatus.PENDING).build();
        SplitPayment freshConfirmed = SplitPayment.builder()
                .id(51L).groupRef(10L).expenseRef(20L).split(split30).pendingSplitId(null)
                .payer(otherMember).receiver(payer).amount(new BigDecimal("300.00"))
                .method(PaymentMethod.IN_APP).status(PaymentStatus.CONFIRMED).build();

        when(groupExpenseSplitRepository.findByGroupExpense(expense)).thenReturn(List.of(split30));
        when(groupExpenseSplitRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(split30));
        when(splitPaymentRepository.findBySplit(split30)).thenReturn(List.of(stalePending));
        when(splitPaymentRepository.findByIdForUpdate(51L)).thenReturn(Optional.of(freshConfirmed));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> groupExpenseService.deleteGroupExpense(10L, 20L));
        assertEquals("Cannot delete a shared expense with confirmed or paid shares", ex.getMessage());

        verify(splitPaymentRepository, never()).rejectPendingForExpense(any(), any(), any());
        verify(groupExpenseRepository, never()).delete(any());
    }
}
