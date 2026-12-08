package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.SettlementResponse;
import com.harsh.expensetracker.entity.*;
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
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SettlementServiceImplTest {

    @Mock
    private ExpenseGroupRepository groupRepository;

    @Mock
    private GroupExpenseRepository expenseRepository;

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
    private ExpenseGroup group;

    @BeforeEach
    void setUp() {
        alice = User.builder().id(1L).fullName("Alice").email("alice@example.com").role(Role.USER).build();
        bob = User.builder().id(2L).fullName("Bob").email("bob@example.com").role(Role.USER).build();
        group = ExpenseGroup.builder().id(10L).name("Trip").createdBy(alice).build();

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("alice@example.com", null, List.of())
        );
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(alice));
        when(groupRepository.findById(10L)).thenReturn(Optional.of(group));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void computesNetSettlementsSkippingPaidAndSelfShares() {
        GroupExpense dinner = GroupExpense.builder().id(100L).group(group).paidBy(alice).amount(new BigDecimal("1000.00")).build();
        GroupExpense cab = GroupExpense.builder().id(101L).group(group).paidBy(bob).amount(new BigDecimal("300.00")).build();
        GroupExpense snacks = GroupExpense.builder().id(102L).group(group).paidBy(alice).amount(new BigDecimal("200.00")).build();

        when(expenseRepository.findByGroup(group)).thenReturn(List.of(dinner, cab, snacks));
        when(splitRepository.findByGroupExpense(dinner)).thenReturn(List.of(
                GroupExpenseSplit.builder().user(alice).shareAmount(new BigDecimal("400.00")).paymentStatus(SplitPaymentStatus.UNPAID).build(),
                GroupExpenseSplit.builder().user(bob).shareAmount(new BigDecimal("600.00")).paymentStatus(SplitPaymentStatus.UNPAID).build()
        ));
        when(splitRepository.findByGroupExpense(cab)).thenReturn(List.of(
                GroupExpenseSplit.builder().user(alice).shareAmount(new BigDecimal("150.00")).paymentStatus(SplitPaymentStatus.UNPAID).build(),
                GroupExpenseSplit.builder().user(bob).shareAmount(new BigDecimal("150.00")).paymentStatus(SplitPaymentStatus.UNPAID).build()
        ));
        when(splitRepository.findByGroupExpense(snacks)).thenReturn(List.of(
                GroupExpenseSplit.builder().user(bob).shareAmount(new BigDecimal("200.00")).paymentStatus(SplitPaymentStatus.PAID).build()
        ));

        List<SettlementResponse> settlements = settlementService.getSettlements(10L);

        assertEquals(1, settlements.size());
        assertEquals("Bob", settlements.get(0).getFromUser());
        assertEquals("Alice", settlements.get(0).getToUser());
        assertEquals(new BigDecimal("450.00"), settlements.get(0).getAmount());
    }
}
