package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.SplitPaymentResponse;
import com.harsh.expensetracker.entity.*;
import com.harsh.expensetracker.exception.AccessDeniedException;
import com.harsh.expensetracker.exception.UserAlreadyExistsException;
import com.harsh.expensetracker.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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

    @InjectMocks
    private SplitPaymentServiceImpl splitPaymentService;

    private User creator;
    private User debtor;
    private ExpenseGroup group;
    private GroupExpense expense;
    private GroupExpenseSplit debtorSplit;

    @BeforeEach
    void setUp() {
        creator = User.builder().id(1L).fullName("Creator").email("creator@example.com").role(Role.USER).build();
        debtor = User.builder().id(2L).fullName("Debtor").email("debtor@example.com").role(Role.USER).build();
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
        when(splitRepository.findById(30L)).thenReturn(Optional.of(debtorSplit));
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
        when(splitRepository.findById(30L)).thenReturn(Optional.of(debtorSplit));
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
        when(paymentRepository.save(any(SplitPayment.class))).thenAnswer(inv -> inv.getArgument(0));

        SplitPaymentResponse confirmed = splitPaymentService.confirmPayment(10L, 41L);
        assertEquals(PaymentStatus.CONFIRMED, confirmed.getStatus());
        assertEquals(SplitPaymentStatus.PAID, debtorSplit.getPaymentStatus());
        assertNull(pending.getPendingSplitId());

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

        SplitPaymentResponse rejected = splitPaymentService.rejectPayment(10L, 42L);
        assertEquals(PaymentStatus.REJECTED, rejected.getStatus());
        assertEquals(SplitPaymentStatus.UNPAID, debtorSplit.getPaymentStatus());
    }

    @Test
    void nonReceiverCannotConfirmPayment() {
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
    }
}
