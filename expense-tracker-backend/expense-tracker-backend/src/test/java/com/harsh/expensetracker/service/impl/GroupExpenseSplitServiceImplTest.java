package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.DistributionShareRequest;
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
import com.harsh.expensetracker.exception.ResourceNotFoundException;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GroupExpenseSplitServiceImplTest {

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
    private SplitPaymentRepository paymentRepository;

    @Mock
    private EntityManager entityManager;

    @InjectMocks
    private GroupExpenseSplitServiceImpl splitService;

    private User creator;
    private User member;
    private ExpenseGroup group;
    private GroupExpense expense;

    @BeforeEach
    void setUp() {
        creator = User.builder().id(1L).fullName("Creator").email("creator@example.com").role(Role.USER).build();
        member = User.builder().id(2L).fullName("Member").email("member@example.com").role(Role.USER).build();
        group = ExpenseGroup.builder().id(10L).name("Trip").createdBy(creator).build();
        expense = GroupExpense.builder()
                .id(20L)
                .group(group)
                .paidBy(creator)
                .title("Hotel")
                .amount(new BigDecimal("1000.00"))
                .date(LocalDate.now())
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

    private DistributionShareRequest share(Long userId, String amount) {
        DistributionShareRequest req = new DistributionShareRequest();
        req.setUserId(userId);
        req.setShareAmount(new BigDecimal(amount));
        return req;
    }

    @Test
    void savesCustomDistributionWhenSharesTotalExpenseAmount() {
        authenticate(creator);
        when(expenseRepository.findById(20L)).thenReturn(Optional.of(expense));
        when(userRepository.findById(1L)).thenReturn(Optional.of(creator));
        when(userRepository.findById(2L)).thenReturn(Optional.of(member));
        when(memberRepository.existsByGroupAndUser(group, creator)).thenReturn(false);
        when(memberRepository.existsByGroupAndUser(group, member)).thenReturn(true);
        when(splitRepository.findByGroupExpense(expense)).thenReturn(List.of());
        when(splitRepository.save(any(GroupExpenseSplit.class))).thenAnswer(inv -> inv.getArgument(0));

        splitService.saveDistribution(10L, 20L, List.of(
                share(1L, "400.00"),
                share(2L, "600.00")
        ));

        verify(splitRepository, times(2)).save(any(GroupExpenseSplit.class));
        verify(splitRepository).flush();
    }

    @Test
    void rejectsDistributionWhenSharesDoNotTotalExpenseAmount() {
        authenticate(creator);
        when(expenseRepository.findById(20L)).thenReturn(Optional.of(expense));
        when(userRepository.findById(1L)).thenReturn(Optional.of(creator));
        when(userRepository.findById(2L)).thenReturn(Optional.of(member));
        when(memberRepository.existsByGroupAndUser(group, creator)).thenReturn(false);
        when(memberRepository.existsByGroupAndUser(group, member)).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () ->
                splitService.saveDistribution(10L, 20L, List.of(
                        share(1L, "400.00"),
                        share(2L, "500.00")
                )));
    }

    @Test
    void rejectsNonCreatorModifyingDistribution() {
        authenticate(member);

        assertThrows(AccessDeniedException.class, () ->
                splitService.saveDistribution(10L, 20L, List.of(share(1L, "1000.00"))));
    }

    @Test
    void rejectsModifyingPaidShare() {
        authenticate(creator);
        when(expenseRepository.findById(20L)).thenReturn(Optional.of(expense));
        when(userRepository.findById(1L)).thenReturn(Optional.of(creator));
        when(memberRepository.existsByGroupAndUser(group, creator)).thenReturn(false);

        GroupExpenseSplit paidMemberSplit = GroupExpenseSplit.builder()
                .id(31L)
                .groupExpense(expense)
                .user(member)
                .shareAmount(new BigDecimal("600.00"))
                .paymentStatus(SplitPaymentStatus.PAID)
                .build();
        when(splitRepository.findByGroupExpense(expense)).thenReturn(List.of(paidMemberSplit));
        when(splitRepository.findByIdForUpdate(31L)).thenReturn(Optional.of(paidMemberSplit));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                splitService.saveDistribution(10L, 20L, List.of(
                        share(1L, "500.00"),
                        share(2L, "500.00")
                )));
        assertEquals("Paid shares cannot be changed", ex.getMessage());
    }

    @Test
    void preservesUnchangedPaidShareOfFormerMemberAndRedistributesActiveUnpaidShares() {
        authenticate(creator);
        User activeThird = User.builder().id(3L).fullName("Third").email("third@example.com").role(Role.USER).build();

        when(expenseRepository.findById(20L)).thenReturn(Optional.of(expense));
        when(userRepository.findById(1L)).thenReturn(Optional.of(creator));
        when(userRepository.findById(3L)).thenReturn(Optional.of(activeThird));
        when(memberRepository.existsByGroupAndUser(group, creator)).thenReturn(false);
        when(memberRepository.existsByGroupAndUser(group, activeThird)).thenReturn(true);

        GroupExpenseSplit paidFormerMemberSplit = GroupExpenseSplit.builder()
                .id(31L)
                .groupExpense(expense)
                .user(member)
                .shareAmount(new BigDecimal("600.00"))
                .paymentStatus(SplitPaymentStatus.PAID)
                .build();
        GroupExpenseSplit unpaidCreatorSplit = GroupExpenseSplit.builder()
                .id(32L)
                .groupExpense(expense)
                .user(creator)
                .shareAmount(new BigDecimal("400.00"))
                .paymentStatus(SplitPaymentStatus.UNPAID)
                .build();

        when(splitRepository.findByGroupExpense(expense))
                .thenReturn(List.of(unpaidCreatorSplit, paidFormerMemberSplit));
        when(splitRepository.findByIdForUpdate(31L)).thenReturn(Optional.of(paidFormerMemberSplit));
        when(splitRepository.findByIdForUpdate(32L)).thenReturn(Optional.of(unpaidCreatorSplit));
        when(paymentRepository.findBySplitAndStatus(any(), any())).thenReturn(List.of());
        when(splitRepository.save(any(GroupExpenseSplit.class))).thenAnswer(inv -> inv.getArgument(0));

        List<GroupExpenseSplit> result = splitService.saveDistribution(10L, 20L, List.of(
                share(2L, "600.00"),
                share(1L, "100.00"),
                share(3L, "300.00")
        ));

        InOrder lockOrder = inOrder(splitRepository);
        lockOrder.verify(splitRepository).findByIdForUpdate(31L);
        lockOrder.verify(splitRepository).findByIdForUpdate(32L);

        assertEquals(new BigDecimal("600.00"), paidFormerMemberSplit.getShareAmount());
        assertEquals(new BigDecimal("100.00"), unpaidCreatorSplit.getShareAmount());
        assertFalse(result.isEmpty());
        verify(splitRepository, times(2)).save(any(GroupExpenseSplit.class));
        verify(splitRepository).flush();
    }

    @Test
    void rejectsRemovingOrModifyingFormerMemberPaidShareAndAddingNewShareForFormerMember() {
        authenticate(creator);
        when(expenseRepository.findById(20L)).thenReturn(Optional.of(expense));
        when(userRepository.findById(1L)).thenReturn(Optional.of(creator));
        when(memberRepository.existsByGroupAndUser(group, creator)).thenReturn(false);

        GroupExpenseSplit paidFormerMemberSplit = GroupExpenseSplit.builder()
                .id(31L)
                .groupExpense(expense)
                .user(member)
                .shareAmount(new BigDecimal("600.00"))
                .paymentStatus(SplitPaymentStatus.PAID)
                .build();
        when(splitRepository.findByGroupExpense(expense)).thenReturn(List.of(paidFormerMemberSplit));
        when(splitRepository.findByIdForUpdate(31L)).thenReturn(Optional.of(paidFormerMemberSplit));

        IllegalArgumentException removeEx = assertThrows(IllegalArgumentException.class, () ->
                splitService.saveDistribution(10L, 20L, List.of(share(1L, "1000.00"))));
        assertEquals("Paid shares cannot be removed", removeEx.getMessage());

        IllegalArgumentException modifyEx = assertThrows(IllegalArgumentException.class, () ->
                splitService.saveDistribution(10L, 20L, List.of(
                        share(1L, "500.00"),
                        share(2L, "500.00")
                )));
        assertEquals("Paid shares cannot be changed", modifyEx.getMessage());

        // New share for former/non-member remains rejected
        when(splitRepository.findByGroupExpense(expense)).thenReturn(List.of());
        when(userRepository.findById(2L)).thenReturn(Optional.of(member));
        when(memberRepository.existsByGroupAndUser(group, member)).thenReturn(false);
        assertThrows(ResourceNotFoundException.class, () ->
                splitService.saveDistribution(10L, 20L, List.of(
                        share(1L, "400.00"),
                        share(2L, "600.00")
                )));
    }

    @Test
    void redistributingPendingUnpaidShareToZeroRejectsPendingPayment() {
        authenticate(creator);
        when(expenseRepository.findById(20L)).thenReturn(Optional.of(expense));
        when(userRepository.findById(1L)).thenReturn(Optional.of(creator));
        when(userRepository.findById(2L)).thenReturn(Optional.of(member));
        when(memberRepository.existsByGroupAndUser(group, creator)).thenReturn(false);
        when(memberRepository.existsByGroupAndUser(group, member)).thenReturn(true);

        GroupExpenseSplit creatorSplit = GroupExpenseSplit.builder()
                .id(31L).groupExpense(expense).user(creator).shareAmount(new BigDecimal("400.00"))
                .paymentStatus(SplitPaymentStatus.UNPAID).build();
        GroupExpenseSplit memberSplit = GroupExpenseSplit.builder()
                .id(32L).groupExpense(expense).user(member).shareAmount(new BigDecimal("600.00"))
                .paymentStatus(SplitPaymentStatus.UNPAID).build();
        SplitPayment pending = SplitPayment.builder()
                .id(41L).group(group).groupRef(10L).expense(expense).expenseRef(20L)
                .split(memberSplit).pendingSplitId(32L).payer(member).receiver(creator)
                .amount(new BigDecimal("600.00")).method(PaymentMethod.IN_APP).status(PaymentStatus.PENDING).build();

        when(splitRepository.findByGroupExpense(expense)).thenReturn(List.of(creatorSplit, memberSplit));
        when(splitRepository.findByIdForUpdate(31L)).thenReturn(Optional.of(creatorSplit));
        when(splitRepository.findByIdForUpdate(32L)).thenReturn(Optional.of(memberSplit));
        when(paymentRepository.findBySplitAndStatus(creatorSplit, PaymentStatus.PENDING)).thenReturn(List.of());
        when(paymentRepository.findBySplitAndStatus(memberSplit, PaymentStatus.PENDING)).thenReturn(List.of(pending));
        when(paymentRepository.findByIdForUpdate(41L)).thenReturn(Optional.of(pending));
        when(splitRepository.save(any(GroupExpenseSplit.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        splitService.saveDistribution(10L, 20L, List.of(
                share(1L, "1000.00"),
                share(2L, "0.00")
        ));

        assertEquals(new BigDecimal("0.00"), memberSplit.getShareAmount());
        assertEquals(PaymentStatus.REJECTED, pending.getStatus());
        assertNull(pending.getPendingSplitId());
        verify(paymentRepository).saveAll(List.of(pending));
    }

    @Test
    void addSplitAcceptsWithinOrEqualRemainingAndRejectsExceedingAmount() {
        authenticate(creator);
        when(expenseRepository.findById(20L)).thenReturn(Optional.of(expense));
        when(userRepository.findById(2L)).thenReturn(Optional.of(member));
        when(memberRepository.existsByGroupAndUser(group, member)).thenReturn(true);

        GroupExpenseSplit existingCreatorSplit = GroupExpenseSplit.builder()
                .id(30L)
                .groupExpense(expense)
                .user(creator)
                .shareAmount(new BigDecimal("400.00"))
                .paymentStatus(SplitPaymentStatus.UNPAID)
                .build();
        when(splitRepository.findByGroupExpense(expense)).thenReturn(List.of(existingCreatorSplit));
        when(splitRepository.save(any(GroupExpenseSplit.class))).thenAnswer(inv -> inv.getArgument(0));

        // Exceeds remaining 600.00
        IllegalArgumentException exceedEx = assertThrows(IllegalArgumentException.class,
                () -> splitService.addSplit(10L, 20L, 2L, new BigDecimal("600.01")));
        assertTrue(exceedEx.getMessage().contains("600.00"), exceedEx.getMessage());
        verify(splitRepository, never()).save(any());

        // Within remaining 600.00
        GroupExpenseSplit within = splitService.addSplit(10L, 20L, 2L, new BigDecimal("500.00"));
        assertEquals(new BigDecimal("500.00"), within.getShareAmount());

        // Exactly equal to remaining 600.00
        GroupExpenseSplit exact = splitService.addSplit(10L, 20L, 2L, new BigDecimal("600.00"));
        assertEquals(new BigDecimal("600.00"), exact.getShareAmount());
        verify(splitRepository, times(2)).save(any(GroupExpenseSplit.class));
    }

    @Test
    void addSplitPreservesValidationForNegativeScaleDuplicateAndNonMember() {
        authenticate(creator);
        when(expenseRepository.findById(20L)).thenReturn(Optional.of(expense));
        when(userRepository.findById(2L)).thenReturn(Optional.of(member));
        when(memberRepository.existsByGroupAndUser(group, member)).thenReturn(true);

        assertThrows(IllegalArgumentException.class,
                () -> splitService.addSplit(10L, 20L, 2L, new BigDecimal("-10.00")));
        assertThrows(IllegalArgumentException.class,
                () -> splitService.addSplit(10L, 20L, 2L, new BigDecimal("10.123")));

        when(splitRepository.findByGroupExpense(expense)).thenReturn(List.of(
                GroupExpenseSplit.builder().id(31L).groupExpense(expense).user(member)
                        .shareAmount(new BigDecimal("500.00")).build()
        ));
        assertThrows(IllegalArgumentException.class,
                () -> splitService.addSplit(10L, 20L, 2L, new BigDecimal("100.00")));

        User outsider = User.builder().id(99L).fullName("Outsider").email("out@example.com").role(Role.USER).build();
        when(userRepository.findById(99L)).thenReturn(Optional.of(outsider));
        when(memberRepository.existsByGroupAndUser(group, outsider)).thenReturn(false);
        assertThrows(ResourceNotFoundException.class,
                () -> splitService.addSplit(10L, 20L, 99L, new BigDecimal("100.00")));
    }
}
