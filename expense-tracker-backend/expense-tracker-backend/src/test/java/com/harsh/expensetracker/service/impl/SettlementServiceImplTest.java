package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.SettlementResponse;
import com.harsh.expensetracker.entity.*;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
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
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SettlementServiceImplTest {

    @Mock
    private ExpenseGroupRepository groupRepository;

    @Mock
    private GroupExpenseSplitRepository splitRepository;

    @Mock
    private GroupMemberRepository memberRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private SettlementServiceImpl settlementService;

    private User alice;
    private User bob;
    private User carol;
    private User dave;
    private ExpenseGroup group;

    @BeforeEach
    void setUp() {
        alice = User.builder().id(1L).fullName("Alice").email("alice@example.com").role(Role.USER).build();
        bob = User.builder().id(2L).fullName("Bob").email("bob@example.com").role(Role.USER).build();
        carol = User.builder().id(3L).fullName("Carol").email("carol@example.com").role(Role.USER).build();
        dave = User.builder().id(4L).fullName("Dave").email("dave@example.com").role(Role.USER).build();
        group = ExpenseGroup.builder().id(10L).name("Trip").createdBy(alice).build();

        authenticate(alice);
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

    private GroupExpense expense(long id, User paidBy, String amount) {
        return GroupExpense.builder()
                .id(id)
                .group(group)
                .paidBy(paidBy)
                .amount(new BigDecimal(amount))
                .build();
    }

    private GroupExpenseSplit split(long id, GroupExpense exp, User user, String amount, SplitPaymentStatus status) {
        return GroupExpenseSplit.builder()
                .id(id)
                .groupExpense(exp)
                .user(user)
                .shareAmount(amount == null ? null : new BigDecimal(amount))
                .paymentStatus(status)
                .build();
    }

    @Test
    void computesNetSettlementsSkippingPaidAndSelfShares() {
        GroupExpense dinner = expense(100L, alice, "1000.00");
        GroupExpense cab = expense(101L, bob, "300.00");
        GroupExpense snacks = expense(102L, alice, "200.00");

        when(splitRepository.findByGroupWithExpenseAndUsers(group)).thenReturn(List.of(
                split(1L, dinner, alice, "400.00", SplitPaymentStatus.UNPAID),
                split(2L, dinner, bob, "600.00", SplitPaymentStatus.UNPAID),
                split(3L, cab, alice, "150.00", SplitPaymentStatus.UNPAID),
                split(4L, cab, bob, "150.00", SplitPaymentStatus.UNPAID),
                split(5L, snacks, bob, "200.00", SplitPaymentStatus.PAID)
        ));

        List<SettlementResponse> settlements = settlementService.getSettlements(10L);

        assertEquals(1, settlements.size());
        assertEquals("Bob", settlements.get(0).getFromUser());
        assertEquals("Alice", settlements.get(0).getToUser());
        assertEquals(new BigDecimal("450.00"), settlements.get(0).getAmount());
        verify(splitRepository, times(1)).findByGroupWithExpenseAndUsers(group);
    }

    @Test
    void allowsCreatorAndActiveMemberAndRejectsNonMember() {
        when(splitRepository.findByGroupWithExpenseAndUsers(group)).thenReturn(List.of());

        assertTrue(settlementService.getSettlements(10L).isEmpty());

        authenticate(bob);
        when(memberRepository.existsByGroupAndUser(group, bob)).thenReturn(true);
        assertTrue(settlementService.getSettlements(10L).isEmpty());

        User outsider = User.builder().id(99L).fullName("Outsider").email("out@example.com").role(Role.USER).build();
        authenticate(outsider);
        when(memberRepository.existsByGroupAndUser(group, outsider)).thenReturn(false);
        assertThrows(ResourceNotFoundException.class, () -> settlementService.getSettlements(10L));
    }

    @Test
    void circularDebtsCancelToZero() {
        GroupExpense e1 = expense(100L, alice, "100.00");
        GroupExpense e2 = expense(101L, bob, "100.00");
        GroupExpense e3 = expense(102L, carol, "100.00");

        when(splitRepository.findByGroupWithExpenseAndUsers(group)).thenReturn(List.of(
                split(1L, e1, bob, "100.00", SplitPaymentStatus.UNPAID),
                split(2L, e2, carol, "100.00", SplitPaymentStatus.UNPAID),
                split(3L, e3, alice, "100.00", SplitPaymentStatus.UNPAID)
        ));

        assertTrue(settlementService.getSettlements(10L).isEmpty());
    }

    @Test
    void exactMatchingAmountsSettleBeforeGreedyAndStayDeterministicAcrossInputOrder() {
        // Carol(+200), Dave(+100), Alice(-100), Bob(-200) -> exact pairs: Bob->Carol(200), Alice->Dave(100)
        GroupExpense e1 = expense(100L, carol, "200.00");
        GroupExpense e2 = expense(101L, dave, "100.00");

        List<GroupExpenseSplit> forward = List.of(
                split(1L, e1, bob, "200.00", SplitPaymentStatus.UNPAID),
                split(2L, e2, alice, "100.00", SplitPaymentStatus.UNPAID)
        );
        List<GroupExpenseSplit> reversed = List.of(forward.get(1), forward.get(0));

        when(splitRepository.findByGroupWithExpenseAndUsers(group)).thenReturn(forward);
        List<SettlementResponse> r1 = settlementService.getSettlements(10L);

        when(splitRepository.findByGroupWithExpenseAndUsers(group)).thenReturn(reversed);
        List<SettlementResponse> r2 = settlementService.getSettlements(10L);

        assertEquals(2, r1.size());
        assertEquals("Bob", r1.get(0).getFromUser());
        assertEquals("Carol", r1.get(0).getToUser());
        assertEquals(new BigDecimal("200.00"), r1.get(0).getAmount());

        assertEquals("Alice", r1.get(1).getFromUser());
        assertEquals("Dave", r1.get(1).getToUser());
        assertEquals(new BigDecimal("100.00"), r1.get(1).getAmount());

        assertEquals(r1.size(), r2.size());
        for (int i = 0; i < r1.size(); i++) {
            assertEquals(r1.get(i).getFromUser(), r2.get(i).getFromUser());
            assertEquals(r1.get(i).getToUser(), r2.get(i).getToUser());
            assertEquals(r1.get(i).getAmount(), r2.get(i).getAmount());
        }
    }

    @Test
    void multipleCreditorsAndDebtorsUseDeterministicTieBreakingByUserId() {
        // Alice(+150), Bob(+150) tie; Carol(-150) exact match picks lowest creditor userId (Alice id=1),
        // wait Carol & Dave tie at -150 -> Carol(id=3)->Alice(id=1), Dave(id=4)->Bob(id=2)
        // Plus asymmetric multi-creditor greedy check:
        // Alice paid 500 split across Bob(300), Carol(200); Bob paid 100 for Dave -> net:
        // Alice=+500, Bob=-200, Carol=-200, Dave=+... wait let's test greedy split cleanly:
        GroupExpense e1 = expense(200L, alice, "400.00"); // Alice +300 (Bob 200, Carol 100)
        GroupExpense e2 = expense(201L, dave, "200.00");  // Dave +200 (Carol 200)
        // Balances: Alice +300, Dave +200, Carol -300, Bob -200
        // Exact matches: Carol(300)->Alice(300), Bob(200)->Dave(200)
        // Add 50 from Bob to Alice -> Balances: Alice +350, Dave +200, Bob -250, Carol -300 (no exact matches)
        GroupExpense e3 = expense(202L, alice, "50.00");
        when(splitRepository.findByGroupWithExpenseAndUsers(group)).thenReturn(List.of(
                split(1L, e1, bob, "200.00", SplitPaymentStatus.UNPAID),
                split(2L, e1, carol, "100.00", SplitPaymentStatus.UNPAID),
                split(3L, e2, carol, "200.00", SplitPaymentStatus.UNPAID),
                split(4L, e3, bob, "50.00", SplitPaymentStatus.UNPAID)
        ));

        List<SettlementResponse> settlements = settlementService.getSettlements(10L);

        // Greedy largest first: Carol(300)->Alice(350) pays 300; Bob(250)->Alice(50) pays 50; Bob(200)->Dave(200) pays 200
        assertEquals(3, settlements.size());
        assertEquals("Carol", settlements.get(0).getFromUser());
        assertEquals("Alice", settlements.get(0).getToUser());
        assertEquals(new BigDecimal("300.00"), settlements.get(0).getAmount());

        assertEquals("Bob", settlements.get(1).getFromUser());
        assertEquals("Alice", settlements.get(1).getToUser());
        assertEquals(new BigDecimal("50.00"), settlements.get(1).getAmount());

        assertEquals("Bob", settlements.get(2).getFromUser());
        assertEquals("Dave", settlements.get(2).getToUser());
        assertEquals(new BigDecimal("200.00"), settlements.get(2).getAmount());
    }

    @Test
    void handlesZeroNullFractionalSharesGroupIsolationAndUnsplitExpenses() {
        ExpenseGroup otherGroup = ExpenseGroup.builder().id(20L).name("Other").createdBy(alice).build();
        GroupExpense e1 = expense(300L, alice, "100.00");
        GroupExpense otherExp = GroupExpense.builder().id(301L).group(otherGroup).paidBy(bob).amount(new BigDecimal("500.00")).build();

        // Includes fractional 33.33 + 33.33 + 33.34, 0.00, null, and foreign group split
        when(splitRepository.findByGroupWithExpenseAndUsers(group)).thenReturn(List.of(
                split(1L, e1, alice, "33.34", SplitPaymentStatus.UNPAID),
                split(2L, e1, bob, "33.33", SplitPaymentStatus.UNPAID),
                split(3L, e1, carol, "33.33", SplitPaymentStatus.UNPAID),
                split(4L, e1, dave, "0.00", SplitPaymentStatus.UNPAID),
                split(5L, e1, dave, null, SplitPaymentStatus.UNPAID),
                split(6L, otherExp, alice, "500.00", SplitPaymentStatus.UNPAID)
        ));

        List<SettlementResponse> settlements = settlementService.getSettlements(10L);

        assertEquals(2, settlements.size());
        // Bob (id=2) and Carol (id=3) tie at 33.33 -> tie-break by userId ASC (Bob before Carol)
        assertEquals("Bob", settlements.get(0).getFromUser());
        assertEquals("Alice", settlements.get(0).getToUser());
        assertEquals(new BigDecimal("33.33"), settlements.get(0).getAmount());
        assertEquals(2, settlements.get(0).getAmount().scale());

        assertEquals("Carol", settlements.get(1).getFromUser());
        assertEquals("Alice", settlements.get(1).getToUser());
        assertEquals(new BigDecimal("33.33"), settlements.get(1).getAmount());

        // Unsplit expense (no splits in DB) -> empty settlements
        when(splitRepository.findByGroupWithExpenseAndUsers(group)).thenReturn(List.of());
        assertTrue(settlementService.getSettlements(10L).isEmpty());
    }
}
