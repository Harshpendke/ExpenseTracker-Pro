package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.SplitPaymentResponse;
import com.harsh.expensetracker.entity.*;
import com.harsh.expensetracker.exception.AccessDeniedException;
import com.harsh.expensetracker.exception.UserAlreadyExistsException;
import com.harsh.expensetracker.repository.*;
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
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SplitPaymentServiceImplTest {

    @Mock
    private SplitPaymentRepository paymentRepository;

    @Mock
    private GroupExpenseSplitRepository splitRepository;

    @Mock
    private GroupExpenseRepository expenseRepository;

    @Mock
    private ExpenseGroupRepository groupRepository;

    @Mock
    private GroupMemberRepository memberRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private EntityManager entityManager;

    @InjectMocks
    private SplitPaymentServiceImpl splitPaymentService;

    private User creator;
    private User debtor;
    private User otherMember;
    private ExpenseGroup group;
    private GroupExpense expense;
    private GroupExpenseSplit debtorSplit;

    @BeforeEach
    void setUp() {
        creator = User.builder().id(1L).fullName("Creator").email("creator@example.com").role(Role.USER).build();
        debtor = User.builder().id(2L).fullName("Debtor").email("debtor@example.com").role(Role.USER).build();
        otherMember = User.builder().id(3L).fullName("Other").email("other@example.com").role(Role.USER).build();
        group = ExpenseGroup.builder().id(10L).name("Trip").createdBy(creator).build();
        expense = GroupExpense.builder().id(20L).group(group).paidBy(creator).title("Dinner").amount(new BigDecimal("1000.00")).build();
        debtorSplit = GroupExpenseSplit.builder()
                .id(30L)
                .groupExpense(expense)
                .user(debtor)
                .shareAmount(new BigDecimal("500.00"))
                .paymentStatus(SplitPaymentStatus.UNPAID)
                .build();

        when(groupRepository.findById(10L)).thenReturn(Optional.of(group));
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
    void creatorMarksCashPaidAndMarksSplitPaid() {
        authenticate(creator);
        when(expenseRepository.findById(20L)).thenReturn(Optional.of(expense));
        when(splitRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(debtorSplit));
        when(paymentRepository.findBySplitAndStatus(debtorSplit, PaymentStatus.PENDING)).thenReturn(List.of());
        when(paymentRepository.save(any(SplitPayment.class))).thenAnswer(inv -> {
            SplitPayment p = inv.getArgument(0);
            p.setId(40L);
            return p;
        });

        SplitPaymentResponse response = splitPaymentService.markCashPaid(10L, 20L, 30L);

        assertEquals(PaymentMethod.CASH, response.getMethod());
        assertEquals(PaymentStatus.CONFIRMED, response.getStatus());
        assertEquals(SplitPaymentStatus.PAID, debtorSplit.getPaymentStatus());
        verify(splitRepository).save(debtorSplit);
    }

    @Test
    void debtorRequestsPaymentAndRejectsDuplicatePending() {
        authenticate(debtor);
        when(memberRepository.existsByGroupAndUser(group, debtor)).thenReturn(true);
        when(expenseRepository.findById(20L)).thenReturn(Optional.of(expense));
        when(splitRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(debtorSplit));
        when(paymentRepository.findBySplitAndStatus(debtorSplit, PaymentStatus.PENDING)).thenReturn(List.of());
        when(paymentRepository.saveAndFlush(any(SplitPayment.class))).thenAnswer(inv -> {
            SplitPayment p = inv.getArgument(0);
            p.setId(41L);
            return p;
        });

        SplitPaymentResponse response = splitPaymentService.requestPayment(10L, 20L, 30L);

        assertEquals(PaymentMethod.IN_APP, response.getMethod());
        assertEquals(PaymentStatus.PENDING, response.getStatus());

        when(paymentRepository.findBySplitAndStatus(debtorSplit, PaymentStatus.PENDING))
                .thenReturn(List.of(SplitPayment.builder().id(41L).build()));
        assertThrows(UserAlreadyExistsException.class,
                () -> splitPaymentService.requestPayment(10L, 20L, 30L));
    }

    @Test
    void receiverCanConfirmAndRejectPendingPayment() {
        authenticate(creator);
        SplitPayment pending = SplitPayment.builder()
                .id(41L)
                .group(group)
                .groupRef(10L)
                .expense(expense)
                .expenseRef(20L)
                .split(debtorSplit)
                .pendingSplitId(30L)
                .payer(debtor)
                .receiver(creator)
                .amount(new BigDecimal("500.00"))
                .method(PaymentMethod.IN_APP)
                .status(PaymentStatus.PENDING)
                .build();

        when(paymentRepository.findById(41L)).thenReturn(Optional.of(pending));
        when(splitRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(debtorSplit));
        when(paymentRepository.findByIdForUpdate(41L)).thenReturn(Optional.of(pending));
        when(paymentRepository.save(any(SplitPayment.class))).thenAnswer(inv -> inv.getArgument(0));

        SplitPaymentResponse confirmed = splitPaymentService.confirmPayment(10L, 41L);
        assertEquals(PaymentStatus.CONFIRMED, confirmed.getStatus());
        assertEquals(SplitPaymentStatus.PAID, debtorSplit.getPaymentStatus());
        assertNull(pending.getPendingSplitId());

        InOrder order = inOrder(splitRepository, paymentRepository);
        order.verify(splitRepository).findByIdForUpdate(30L);
        order.verify(paymentRepository).findByIdForUpdate(41L);

        // Now test reject path on a separate pending request
        debtorSplit.setPaymentStatus(SplitPaymentStatus.UNPAID);
        SplitPayment pending2 = SplitPayment.builder()
                .id(42L)
                .group(group)
                .groupRef(10L)
                .expense(expense)
                .expenseRef(20L)
                .split(debtorSplit)
                .pendingSplitId(30L)
                .payer(debtor)
                .receiver(creator)
                .amount(new BigDecimal("500.00"))
                .method(PaymentMethod.IN_APP)
                .status(PaymentStatus.PENDING)
                .build();
        when(paymentRepository.findById(42L)).thenReturn(Optional.of(pending2));
        when(paymentRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(pending2));

        SplitPaymentResponse rejected = splitPaymentService.rejectPayment(10L, 42L);
        assertEquals(PaymentStatus.REJECTED, rejected.getStatus());
        assertEquals(SplitPaymentStatus.UNPAID, debtorSplit.getPaymentStatus());
        assertNull(pending2.getPendingSplitId());
    }

    @Test
    void nonReceiverCannotConfirmOrRejectPayment() {
        authenticate(debtor);
        when(memberRepository.existsByGroupAndUser(group, debtor)).thenReturn(true);
        SplitPayment pending = SplitPayment.builder()
                .id(41L)
                .groupRef(10L)
                .payer(debtor)
                .receiver(creator)
                .status(PaymentStatus.PENDING)
                .build();
        when(paymentRepository.findById(41L)).thenReturn(Optional.of(pending));

        assertThrows(AccessDeniedException.class, () -> splitPaymentService.confirmPayment(10L, 41L));
        assertThrows(AccessDeniedException.class, () -> splitPaymentService.rejectPayment(10L, 41L));
    }

    @Test
    void markCashPaidRejectsNonCreatorSelfPaymentNonPositiveAndAlreadyPaidShares() {
        authenticate(debtor);
        assertThrows(AccessDeniedException.class, () -> splitPaymentService.markCashPaid(10L, 20L, 30L));

        authenticate(creator);
        when(expenseRepository.findById(20L)).thenReturn(Optional.of(expense));

        GroupExpenseSplit selfSplit = GroupExpenseSplit.builder()
                .id(31L).groupExpense(expense).user(creator).shareAmount(new BigDecimal("500.00"))
                .paymentStatus(SplitPaymentStatus.UNPAID).build();
        when(splitRepository.findByIdForUpdate(31L)).thenReturn(Optional.of(selfSplit));
        IllegalArgumentException selfEx = assertThrows(IllegalArgumentException.class,
                () -> splitPaymentService.markCashPaid(10L, 20L, 31L));
        assertEquals("Cannot record cash payment for the expense payer's own share", selfEx.getMessage());

        for (BigDecimal badAmount : List.of(BigDecimal.ZERO, new BigDecimal("-5.00"))) {
            debtorSplit.setShareAmount(badAmount);
            when(splitRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(debtorSplit));
            IllegalArgumentException zeroEx = assertThrows(IllegalArgumentException.class,
                    () -> splitPaymentService.markCashPaid(10L, 20L, 30L));
            assertEquals("Only positive unpaid shares can be paid", zeroEx.getMessage());
        }

        debtorSplit.setShareAmount(null);
        IllegalArgumentException nullEx = assertThrows(IllegalArgumentException.class,
                () -> splitPaymentService.markCashPaid(10L, 20L, 30L));
        assertEquals("Only positive unpaid shares can be paid", nullEx.getMessage());

        debtorSplit.setShareAmount(new BigDecimal("500.00"));
        debtorSplit.setPaymentStatus(SplitPaymentStatus.PAID);
        IllegalArgumentException paidEx = assertThrows(IllegalArgumentException.class,
                () -> splitPaymentService.markCashPaid(10L, 20L, 30L));
        assertEquals("This share is already paid", paidEx.getMessage());
    }

    @Test
    void requestPaymentRejectsNonOwnerSelfShareNonPositiveAndAlreadyPaidShares() {
        authenticate(otherMember);
        when(memberRepository.existsByGroupAndUser(group, otherMember)).thenReturn(true);
        when(expenseRepository.findById(20L)).thenReturn(Optional.of(expense));
        when(splitRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(debtorSplit));
        assertThrows(AccessDeniedException.class, () -> splitPaymentService.requestPayment(10L, 20L, 30L));

        authenticate(creator);
        GroupExpenseSplit selfSplit = GroupExpenseSplit.builder()
                .id(31L).groupExpense(expense).user(creator).shareAmount(new BigDecimal("500.00"))
                .paymentStatus(SplitPaymentStatus.UNPAID).build();
        when(splitRepository.findByIdForUpdate(31L)).thenReturn(Optional.of(selfSplit));
        IllegalArgumentException selfEx = assertThrows(IllegalArgumentException.class,
                () -> splitPaymentService.requestPayment(10L, 20L, 31L));
        assertEquals("You cannot request payment for a share on an expense you paid", selfEx.getMessage());

        authenticate(debtor);
        when(memberRepository.existsByGroupAndUser(group, debtor)).thenReturn(true);
        when(splitRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(debtorSplit));

        debtorSplit.setShareAmount(BigDecimal.ZERO);
        IllegalArgumentException zeroEx = assertThrows(IllegalArgumentException.class,
                () -> splitPaymentService.requestPayment(10L, 20L, 30L));
        assertEquals("Only positive unpaid shares can be paid", zeroEx.getMessage());

        debtorSplit.setShareAmount(new BigDecimal("-10.00"));
        assertThrows(IllegalArgumentException.class,
                () -> splitPaymentService.requestPayment(10L, 20L, 30L));

        debtorSplit.setShareAmount(null);
        assertThrows(IllegalArgumentException.class,
                () -> splitPaymentService.requestPayment(10L, 20L, 30L));

        debtorSplit.setShareAmount(new BigDecimal("500.00"));
        debtorSplit.setPaymentStatus(SplitPaymentStatus.PAID);
        assertThrows(IllegalArgumentException.class,
                () -> splitPaymentService.requestPayment(10L, 20L, 30L));
    }

    @Test
    void decideRejectsInvalidStateTransitionsAmountMismatchAndDetachedConfirmation() {
        authenticate(creator);

        // CONFIRMED -> CONFIRMED and CONFIRMED -> REJECTED
        SplitPayment confirmedPayment = SplitPayment.builder()
                .id(50L).groupRef(10L).expense(expense).split(debtorSplit)
                .payer(debtor).receiver(creator).amount(new BigDecimal("500.00"))
                .status(PaymentStatus.CONFIRMED).build();
        when(paymentRepository.findById(50L)).thenReturn(Optional.of(confirmedPayment));
        when(splitRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(debtorSplit));
        when(paymentRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(confirmedPayment));
        assertThrows(IllegalArgumentException.class, () -> splitPaymentService.confirmPayment(10L, 50L));
        assertThrows(IllegalArgumentException.class, () -> splitPaymentService.rejectPayment(10L, 50L));

        // REJECTED -> CONFIRMED and REJECTED -> REJECTED
        SplitPayment rejectedPayment = SplitPayment.builder()
                .id(51L).groupRef(10L).expense(expense).split(debtorSplit)
                .payer(debtor).receiver(creator).amount(new BigDecimal("500.00"))
                .status(PaymentStatus.REJECTED).build();
        when(paymentRepository.findById(51L)).thenReturn(Optional.of(rejectedPayment));
        when(paymentRepository.findByIdForUpdate(51L)).thenReturn(Optional.of(rejectedPayment));
        assertThrows(IllegalArgumentException.class, () -> splitPaymentService.confirmPayment(10L, 51L));
        assertThrows(IllegalArgumentException.class, () -> splitPaymentService.rejectPayment(10L, 51L));

        // Amount mismatch on confirm (e.g. concurrent shareAmount redistribution)
        debtorSplit.setShareAmount(new BigDecimal("600.00"));
        SplitPayment mismatched = SplitPayment.builder()
                .id(52L).groupRef(10L).expense(expense).split(debtorSplit).pendingSplitId(30L)
                .payer(debtor).receiver(creator).amount(new BigDecimal("500.00"))
                .status(PaymentStatus.PENDING).build();
        when(paymentRepository.findById(52L)).thenReturn(Optional.of(mismatched));
        when(paymentRepository.findByIdForUpdate(52L)).thenReturn(Optional.of(mismatched));
        IllegalArgumentException mismatchEx = assertThrows(IllegalArgumentException.class,
                () -> splitPaymentService.confirmPayment(10L, 52L));
        assertEquals("Payment amount no longer matches the current share amount", mismatchEx.getMessage());

        // Already-paid split revalidation after lock
        debtorSplit.setShareAmount(new BigDecimal("500.00"));
        debtorSplit.setPaymentStatus(SplitPaymentStatus.PAID);
        SplitPayment stalePendingOnPaid = SplitPayment.builder()
                .id(53L).groupRef(10L).expense(expense).split(debtorSplit).pendingSplitId(30L)
                .payer(debtor).receiver(creator).amount(new BigDecimal("500.00"))
                .status(PaymentStatus.PENDING).build();
        when(paymentRepository.findById(53L)).thenReturn(Optional.of(stalePendingOnPaid));
        when(paymentRepository.findByIdForUpdate(53L)).thenReturn(Optional.of(stalePendingOnPaid));
        IllegalArgumentException paidEx = assertThrows(IllegalArgumentException.class,
                () -> splitPaymentService.confirmPayment(10L, 53L));
        assertEquals("This share is already paid", paidEx.getMessage());

        // Detached payment cannot be confirmed, but pending detached payment can still be rejected
        SplitPayment detached = SplitPayment.builder()
                .id(54L).groupRef(10L).expense(null).split(null).pendingSplitId(30L)
                .payer(debtor).receiver(creator).amount(new BigDecimal("500.00"))
                .status(PaymentStatus.PENDING).build();
        when(paymentRepository.findById(54L)).thenReturn(Optional.of(detached));
        when(paymentRepository.findByIdForUpdate(54L)).thenReturn(Optional.of(detached));
        IllegalArgumentException detachedEx = assertThrows(IllegalArgumentException.class,
                () -> splitPaymentService.confirmPayment(10L, 54L));
        assertEquals("Cannot confirm a payment without an active expense and split", detachedEx.getMessage());

        when(paymentRepository.save(any(SplitPayment.class))).thenAnswer(inv -> inv.getArgument(0));
        SplitPaymentResponse detachedRejected = splitPaymentService.rejectPayment(10L, 54L);
        assertEquals(PaymentStatus.REJECTED, detachedRejected.getStatus());
        assertNull(detached.getPendingSplitId());
    }

    @Test
    void markCashPaidConvertsFirstPendingAndRejectsStaleDuplicates() {
        authenticate(creator);
        when(expenseRepository.findById(20L)).thenReturn(Optional.of(expense));
        when(splitRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(debtorSplit));

        SplitPayment first = SplitPayment.builder()
                .id(61L).group(group).groupRef(10L).expense(expense).expenseRef(20L)
                .split(debtorSplit).pendingSplitId(30L).payer(debtor).receiver(creator)
                .amount(new BigDecimal("400.00")).method(PaymentMethod.IN_APP).status(PaymentStatus.PENDING).build();
        SplitPayment extra = SplitPayment.builder()
                .id(62L).group(group).groupRef(10L).expense(expense).expenseRef(20L)
                .split(debtorSplit).pendingSplitId(99L).payer(debtor).receiver(creator)
                .amount(new BigDecimal("400.00")).method(PaymentMethod.IN_APP).status(PaymentStatus.PENDING).build();

        when(paymentRepository.findBySplitAndStatus(debtorSplit, PaymentStatus.PENDING))
                .thenReturn(List.of(extra, first));
        when(paymentRepository.findByIdForUpdate(61L)).thenReturn(Optional.of(first));
        when(paymentRepository.findByIdForUpdate(62L)).thenReturn(Optional.of(extra));
        when(paymentRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        SplitPaymentResponse response = splitPaymentService.markCashPaid(10L, 20L, 30L);

        assertEquals(61L, response.getId());
        assertEquals(PaymentMethod.CASH, response.getMethod());
        assertEquals(PaymentStatus.CONFIRMED, response.getStatus());
        assertEquals(new BigDecimal("500.00"), response.getAmount());
        assertNull(first.getPendingSplitId());

        assertEquals(PaymentStatus.REJECTED, extra.getStatus());
        assertNull(extra.getPendingSplitId());
        assertEquals(SplitPaymentStatus.PAID, debtorSplit.getPaymentStatus());
        verify(paymentRepository).saveAll(List.of(first, extra));
        verify(splitRepository).save(debtorSplit);
    }
}
