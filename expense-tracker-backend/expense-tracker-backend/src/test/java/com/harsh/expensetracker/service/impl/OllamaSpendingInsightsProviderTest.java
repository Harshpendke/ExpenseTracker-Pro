package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.SpendingInsightsResponse;
import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.Expense;
import com.harsh.expensetracker.entity.Role;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.service.SpendingAnalysisInput;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.ObjectProvider;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class OllamaSpendingInsightsProviderTest {

    private RuleBasedSpendingInsightsProvider ruleBasedProvider;
    private ChatModel chatModelDelegate;
    private ObjectProvider<ChatClient.Builder> builderProvider;
    private User user;
    private YearMonth targetMonth;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        ruleBasedProvider = new RuleBasedSpendingInsightsProvider();
        chatModelDelegate = mock(ChatModel.class);
        ChatModel realDefaultsChatModel = new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                return chatModelDelegate.call(prompt);
            }
        };
        builderProvider = mock(ObjectProvider.class);
        when(builderProvider.getIfAvailable()).thenAnswer(inv -> ChatClient.builder(realDefaultsChatModel));

        targetMonth = YearMonth.of(2026, 12);
        user = User.builder()
                .id(42L)
                .fullName("Alice SecretName")
                .email("alice.private@example.com")
                .password("hashed")
                .role(Role.USER)
                .build();
    }

    private SpendingAnalysisInput sampleInput() {
        return SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        Expense.builder()
                                .user(user)
                                .title("Secret Dinner Note")
                                .description("Personal private memo")
                                .amount(new BigDecimal("3000.00"))
                                .category("Food")
                                .date(LocalDate.of(2026, 12, 5))
                                .build(),
                        Expense.builder()
                                .user(user)
                                .title("Shoes")
                                .amount(new BigDecimal("1000.00"))
                                .category("Shopping")
                                .date(LocalDate.of(2026, 12, 6))
                                .build()
                ))
                .previousMonthExpenses(List.of(
                        Expense.builder()
                                .user(user)
                                .title("Nov Food")
                                .amount(new BigDecimal("2000.00"))
                                .category("Food")
                                .date(LocalDate.of(2026, 11, 10))
                                .build()
                ))
                .priorBaselineExpenses(List.of())
                .budgets(List.of(
                        Budget.builder()
                                .user(user)
                                .category("Food")
                                .amount(new BigDecimal("3500.00"))
                                .build()
                ))
                .build();
    }

    @Test
    void enrichesVerifiedMetricsWhenOllamaSucceedsWithoutSendingPii() {
        String aiJson = """
                ```json
                {
                  "summary": "You spent ₹4,000 in December 2026, led by Food at ₹3,000.",
                  "categoryExplanation": "Food accounts for 75% of your monthly spending and is at 85.71% of its budget.",
                  "monthlyComparisonExplanation": "Food spending increased by 50% compared with November (₹2,000).",
                  "actionPlan": [
                    "Reduce Food dining by ₹500 to stay comfortably under your ₹3,500 budget."
                  ]
                }
                ```
                """;
        when(chatModelDelegate.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(aiJson)))));

        OllamaSpendingInsightsProvider provider = new OllamaSpendingInsightsProvider(
                ruleBasedProvider, builderProvider, true, "llama3.2", 5L);

        SpendingInsightsResponse response = provider.analyze(sampleInput());

        assertTrue(response.isAiEnhanced());
        assertFalse(response.isFallbackUsed());
        assertEquals("SPRING_AI_OLLAMA", response.getAnalysisEngine());
        assertEquals("llama3.2", response.getModel());
        assertNull(response.getFallbackReason());
        assertNotNull(response.getAiNarrative());
        assertTrue(response.getAiNarrative().getSummary().contains("₹4,000"));
        assertEquals(1, response.getAiNarrative().getActionPlan().size());

        // Java calculations remain unmodified
        assertEquals(new BigDecimal("4000.00"), response.getTotalMonthlySpending());
        assertEquals("Food", response.getHighestCategory().getCategory());

        // Verify no PII or raw expense memos are sent to the LLM
        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModelDelegate).call(promptCaptor.capture());
        String promptText = promptCaptor.getValue().getContents();
        assertFalse(promptText.contains("alice.private@example.com"));
        assertFalse(promptText.contains("SecretName"));
        assertFalse(promptText.contains("Personal private memo"));
    }

    @Test
    void fallsBackToRuleBasedWhenOllamaUnavailable() {
        when(chatModelDelegate.call(any(Prompt.class)))
                .thenThrow(new RuntimeException("Connection refused: http://localhost:11434"));

        OllamaSpendingInsightsProvider provider = new OllamaSpendingInsightsProvider(
                ruleBasedProvider, builderProvider, true, "llama3.2", 5L);

        SpendingInsightsResponse response = provider.analyze(sampleInput());

        assertFalse(response.isAiEnhanced());
        assertTrue(response.isFallbackUsed());
        assertEquals("EXPLAINABLE_RULE_BASED", response.getAnalysisEngine());
        assertNull(response.getModel());
        assertNotNull(response.getFallbackReason());
        assertNull(response.getAiNarrative());
        assertEquals(new BigDecimal("4000.00"), response.getTotalMonthlySpending());
        assertFalse(response.getRecommendations().isEmpty());
    }

    @Test
    void fallsBackWhenOllamaTimesOut() {
        when(chatModelDelegate.call(any(Prompt.class))).thenAnswer(inv -> {
            Thread.sleep(2500);
            return new ChatResponse(List.of(new Generation(new AssistantMessage("{}"))));
        });

        OllamaSpendingInsightsProvider provider = new OllamaSpendingInsightsProvider(
                ruleBasedProvider, builderProvider, true, "llama3.2", 1L);

        SpendingInsightsResponse response = provider.analyze(sampleInput());

        assertFalse(response.isAiEnhanced());
        assertTrue(response.isFallbackUsed());
        assertEquals("EXPLAINABLE_RULE_BASED", response.getAnalysisEngine());
        assertEquals(new BigDecimal("4000.00"), response.getTotalMonthlySpending());
    }

    @Test
    void skipsOllamaCallWhenUserHasNoCurrentMonthExpenses() {
        SpendingAnalysisInput emptyInput = SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of())
                .previousMonthExpenses(List.of())
                .priorBaselineExpenses(List.of())
                .budgets(List.of())
                .build();

        OllamaSpendingInsightsProvider provider = new OllamaSpendingInsightsProvider(
                ruleBasedProvider, builderProvider, true, "llama3.2", 5L);

        SpendingInsightsResponse response = provider.analyze(emptyInput);

        assertFalse(response.isHasExpenses());
        assertFalse(response.isAiEnhanced());
        assertFalse(response.isFallbackUsed());
        verifyNoInteractions(chatModelDelegate);
    }
}
