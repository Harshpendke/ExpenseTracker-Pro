package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.SpendingInsightsResponse;
import com.harsh.expensetracker.entity.Budget;
import com.harsh.expensetracker.entity.Expense;
import com.harsh.expensetracker.entity.Role;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.service.SpendingAnalysisInput;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.retry.RetryUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.web.client.ResourceAccessException;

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
    void fallsBackWhenOllamaTimesOut() throws InterruptedException {
        CountDownLatch interrupted = new CountDownLatch(1);
        when(chatModelDelegate.call(any(Prompt.class))).thenAnswer(inv -> {
            try {
                Thread.sleep(2500);
            } catch (InterruptedException ex) {
                interrupted.countDown();
                throw new RuntimeException(ex);
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage("{}"))));
        });

        OllamaSpendingInsightsProvider provider = new OllamaSpendingInsightsProvider(
                ruleBasedProvider, builderProvider, true, "llama3.2", 1L);

        SpendingInsightsResponse response = provider.analyze(sampleInput());

        assertFalse(response.isAiEnhanced());
        assertTrue(response.isFallbackUsed());
        assertEquals("EXPLAINABLE_RULE_BASED", response.getAnalysisEngine());
        assertTrue(response.getFallbackReason().contains("timed out"));
        assertTrue(interrupted.await(2, TimeUnit.SECONDS), "Timed-out AI task should be interrupted");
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

    @Test
    void fallsBackImmediatelyWhenAiDisabledThroughConfiguration() {
        OllamaSpendingInsightsProvider provider = new OllamaSpendingInsightsProvider(
                ruleBasedProvider, builderProvider, false, "llama3.2", 5L);

        SpendingInsightsResponse response = provider.analyze(sampleInput());

        assertFalse(response.isAiEnhanced());
        assertTrue(response.isFallbackUsed());
        assertEquals("EXPLAINABLE_RULE_BASED", response.getAnalysisEngine());
        assertNull(response.getModel());
        assertNull(response.getAiNarrative());
        assertTrue(response.getFallbackReason().contains("disabled"));
        assertEquals(new BigDecimal("4000.00"), response.getTotalMonthlySpending());
        assertEquals("Food", response.getHighestCategory().getCategory());
        assertFalse(response.getRecommendations().isEmpty());
        verifyNoInteractions(chatModelDelegate);
    }

    @Test
    void fallsBackWhenChatClientBuilderUnavailable() {
        @SuppressWarnings("unchecked")
        ObjectProvider<ChatClient.Builder> emptyProvider = mock(ObjectProvider.class);
        when(emptyProvider.getIfAvailable()).thenReturn(null);

        OllamaSpendingInsightsProvider provider = new OllamaSpendingInsightsProvider(
                ruleBasedProvider, emptyProvider, true, "llama3.2", 5L);

        SpendingInsightsResponse response = provider.analyze(sampleInput());

        assertFalse(response.isAiEnhanced());
        assertTrue(response.isFallbackUsed());
        assertEquals("EXPLAINABLE_RULE_BASED", response.getAnalysisEngine());
        assertEquals(new BigDecimal("4000.00"), response.getTotalMonthlySpending());
        assertFalse(response.getRecommendations().isEmpty());
    }

    @Test
    void fallsBackWhenOllamaReturnsIncompleteEmptyJsonNarrative() {
        String emptyJsonNarrative = """
                {
                  "summary": "   ",
                  "categoryExplanation": "",
                  "monthlyComparisonExplanation": "",
                  "actionPlan": []
                }
                """;
        when(chatModelDelegate.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(emptyJsonNarrative)))));

        OllamaSpendingInsightsProvider provider = new OllamaSpendingInsightsProvider(
                ruleBasedProvider, builderProvider, true, "llama3.2", 5L);

        SpendingInsightsResponse response = provider.analyze(sampleInput());

        assertFalse(response.isAiEnhanced());
        assertTrue(response.isFallbackUsed());
        assertEquals("EXPLAINABLE_RULE_BASED", response.getAnalysisEngine());
        assertNull(response.getAiNarrative());
        assertTrue(response.getFallbackReason().contains("incomplete"));
        assertEquals(new BigDecimal("4000.00"), response.getTotalMonthlySpending());
    }

    @Test
    void handlesAllHttpOllamaScenariosWithZeroRetriesAndDeterministicFallback() throws Exception {
        // Scenario 1: Ollama HTTP server responds 200 OK with structured narrative
        String ollamaBody = """
                {
                  "model": "llama3.2",
                  "created_at": "2026-12-09T00:00:00Z",
                  "message": {
                    "role": "assistant",
                    "content": "{\\"summary\\":\\"You spent ₹4,000 in December 2026.\\",\\"categoryExplanation\\":\\"Food is 75% of spending.\\",\\"monthlyComparisonExplanation\\":\\"Up 50% from November.\\",\\"actionPlan\\":[\\"Cook at home twice a week to save ₹500.\\"]}"
                  },
                  "done": true
                }
                """;
        AtomicInteger attempts = new AtomicInteger();
        HttpServer okServer = startStubOllamaServer(200, ollamaBody, 0L, attempts);
        try {
            OllamaSpendingInsightsProvider okProvider = buildHttpBackedProvider(
                    "http://127.0.0.1:" + okServer.getAddress().getPort(), 5L);
            SpendingInsightsResponse okResponse = okProvider.analyze(sampleInput());

            assertEquals(1, attempts.get());
            assertTrue(okResponse.isAiEnhanced());
            assertFalse(okResponse.isFallbackUsed());
            assertEquals("SPRING_AI_OLLAMA", okResponse.getAnalysisEngine());
            assertEquals("llama3.2", okResponse.getModel());
            assertNotNull(okResponse.getAiNarrative());
            assertEquals(new BigDecimal("4000.00"), okResponse.getTotalMonthlySpending());
        } finally {
            okServer.stop(0);
        }

        // Scenario 2: Ollama stopped (closed local port) -> immediate rule-based fallback
        int closedPort = findUnusedPort();
        OllamaSpendingInsightsProvider stoppedProvider = buildHttpBackedProvider(
                "http://127.0.0.1:" + closedPort, 5L);
        SpendingInsightsResponse stoppedResponse = stoppedProvider.analyze(sampleInput());
        assertFalse(stoppedResponse.isAiEnhanced());
        assertTrue(stoppedResponse.isFallbackUsed());
        assertEquals("EXPLAINABLE_RULE_BASED", stoppedResponse.getAnalysisEngine());
        assertEquals(new BigDecimal("4000.00"), stoppedResponse.getTotalMonthlySpending());
        assertFalse(stoppedResponse.getRecommendations().isEmpty());

        // Scenario 3: Ollama request times out -> fallback without blocking
        attempts.set(0);
        HttpServer slowServer = startStubOllamaServer(200, ollamaBody, 2500L, attempts);
        try {
            OllamaSpendingInsightsProvider slowProvider = buildHttpBackedProvider(
                    "http://127.0.0.1:" + slowServer.getAddress().getPort(), 1L);
            SpendingInsightsResponse timeoutResponse = slowProvider.analyze(sampleInput());

            assertEquals(1, attempts.get());
            assertFalse(timeoutResponse.isAiEnhanced());
            assertTrue(timeoutResponse.isFallbackUsed());
            assertEquals("EXPLAINABLE_RULE_BASED", timeoutResponse.getAnalysisEngine());
            assertTrue(timeoutResponse.getFallbackReason().contains("timed out"));
            assertEquals(new BigDecimal("4000.00"), timeoutResponse.getTotalMonthlySpending());
        } finally {
            slowServer.stop(0);
        }

        // Scenario 4: Ollama returns HTTP 500 error -> single attempt (no retry loop) + fallback
        attempts.set(0);
        HttpServer errorServer = startStubOllamaServer(500, "{\"error\":\"model crashed\"}", 0L, attempts);
        try {
            OllamaSpendingInsightsProvider errorProvider = buildHttpBackedProvider(
                    "http://127.0.0.1:" + errorServer.getAddress().getPort(), 5L);
            SpendingInsightsResponse errorResponse = errorProvider.analyze(sampleInput());

            assertEquals(1, attempts.get(), "Zero-retry policy must prevent retry delays when Ollama errors");
            assertFalse(errorResponse.isAiEnhanced());
            assertTrue(errorResponse.isFallbackUsed());
            assertEquals("EXPLAINABLE_RULE_BASED", errorResponse.getAnalysisEngine());
            assertEquals(new BigDecimal("4000.00"), errorResponse.getTotalMonthlySpending());
        } finally {
            errorServer.stop(0);
        }
    }

    @Test
    void coalescesConcurrentRequestsAndCachesUntilRefreshOrRecovery() throws Exception {
        String aiJson = "{\"summary\":\"Spent ₹4,000 in December 2026.\",\"categoryExplanation\":\"Food is 75%.\",\"monthlyComparisonExplanation\":\"Up 50%.\",\"actionPlan\":[\"Trim Food.\"]}";
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();

        when(chatModelDelegate.call(any(Prompt.class))).thenAnswer(inv -> {
            int attempt = calls.incrementAndGet();
            if (attempt == 1) {
                entered.countDown();
                assertTrue(release.await(3, TimeUnit.SECONDS));
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage(aiJson))));
        });

        OllamaSpendingInsightsProvider provider = new OllamaSpendingInsightsProvider(
                ruleBasedProvider, builderProvider, true, "llama3.2", 5L);

        SpendingAnalysisInput input = SpendingAnalysisInput.builder()
                .userId(42L)
                .targetMonth(targetMonth)
                .currentMonthExpenses(sampleInput().getCurrentMonthExpenses())
                .previousMonthExpenses(sampleInput().getPreviousMonthExpenses())
                .priorBaselineExpenses(List.of())
                .budgets(sampleInput().getBudgets())
                .build();

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<SpendingInsightsResponse> f1 = pool.submit((Callable<SpendingInsightsResponse>) () -> provider.analyze(input));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            Future<SpendingInsightsResponse> f2 = pool.submit((Callable<SpendingInsightsResponse>) () -> provider.analyze(input));
            release.countDown();

            SpendingInsightsResponse r1 = f1.get(3, TimeUnit.SECONDS);
            SpendingInsightsResponse r2 = f2.get(3, TimeUnit.SECONDS);
            assertTrue(r1.isAiEnhanced());
            assertTrue(r2.isAiEnhanced());
            assertEquals(1, calls.get(), "Concurrent identical requests must coalesce to one Ollama call");
        }

        // Subsequent non-refresh call uses cached AI narrative
        SpendingInsightsResponse cached = provider.analyze(input);
        assertTrue(cached.isAiEnhanced());
        assertEquals(1, calls.get());

        // Explicit refresh bypasses cached AI narrative
        SpendingAnalysisInput refreshInput = SpendingAnalysisInput.builder()
                .userId(42L)
                .targetMonth(targetMonth)
                .currentMonthExpenses(sampleInput().getCurrentMonthExpenses())
                .previousMonthExpenses(sampleInput().getPreviousMonthExpenses())
                .priorBaselineExpenses(List.of())
                .budgets(sampleInput().getBudgets())
                .forceRefresh(true)
                .build();
        SpendingInsightsResponse refreshed = provider.analyze(refreshInput);
        assertTrue(refreshed.isAiEnhanced());
        assertEquals(2, calls.get());
    }

    @Test
    void doesNotCacheFallbackAndRecoversWhenOllamaReturnsAndReportsHttpTimeoutsAccurately() {
        String aiJson = "{\"summary\":\"Recovered AI summary for ₹4,000.\",\"categoryExplanation\":\"Food 75%.\",\"monthlyComparisonExplanation\":\"Up 50%.\",\"actionPlan\":[\"Save ₹500.\"]}";
        when(chatModelDelegate.call(any(Prompt.class)))
                .thenThrow(new ResourceAccessException("Read timed out", new HttpTimeoutException("request timed out")))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(aiJson)))));

        OllamaSpendingInsightsProvider provider = new OllamaSpendingInsightsProvider(
                ruleBasedProvider, builderProvider, true, "llama3.2", 5L);

        SpendingInsightsResponse first = provider.analyze(sampleInput());
        assertFalse(first.isAiEnhanced());
        assertTrue(first.isFallbackUsed());
        assertTrue(first.getFallbackReason().contains("timed out"));

        // Next call must NOT use cached fallback and must recover with Ollama
        SpendingInsightsResponse recovered = provider.analyze(sampleInput());
        assertTrue(recovered.isAiEnhanced());
        assertFalse(recovered.isFallbackUsed());
        assertNull(recovered.getFallbackReason());
        assertEquals("SPRING_AI_OLLAMA", recovered.getAnalysisEngine());
        verify(chatModelDelegate, times(2)).call(any(Prompt.class));
    }

    @Test
    void includesStructuredRecommendationsAndSavingsOpportunitiesInPromptContext() {
        String aiJson = """
                {
                  "summary": "You spent ₹4000.00 in December 2026 across 2 expenses.",
                  "categoryExplanation": "Food is 75% of spending at 85.71% of your INR 3,500 budget.",
                  "monthlyComparisonExplanation": "Food rose 50% vs Rs. 2,000 in November.",
                  "actionPlan": [
                    "Trim Food increase by 500 INR to stay within your ₹3,500 limit."
                  ]
                }
                """;
        when(chatModelDelegate.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(aiJson)))));

        OllamaSpendingInsightsProvider provider = new OllamaSpendingInsightsProvider(
                ruleBasedProvider, builderProvider, true, "llama3.2", 5L);

        SpendingInsightsResponse response = provider.analyze(sampleInput());

        assertTrue(response.isAiEnhanced());
        assertFalse(response.isFallbackUsed());

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModelDelegate).call(promptCaptor.capture());
        String promptText = promptCaptor.getValue().getContents();
        assertTrue(promptText.contains("\"recommendations\":["));
        assertTrue(promptText.contains("\"savingsOpportunities\":["));
        assertTrue(promptText.contains("\"type\":\"SAVING_OPPORTUNITY\""));
        assertTrue(promptText.contains("\"title\":\"Trim Food increase\""));
        assertTrue(promptText.contains("\"potentialMonthlySavings\":500.00"));
        assertTrue(promptText.contains("do NOT suggest any rupee-denominated savings target"));
    }

    @Test
    void fallsBackAndDoesNotCacheWhenOllamaInventsUnsupportedCurrencyAmount() {
        String hallucinatedJson = """
                {
                  "summary": "You spent ₹4,000 in December 2026.",
                  "categoryExplanation": "Food is 75% of spending.",
                  "monthlyComparisonExplanation": "Spending increased by 50%.",
                  "actionPlan": [
                    "Cut ₹550 from Food to boost monthly savings."
                  ]
                }
                """;
        String validJson = """
                {
                  "summary": "You spent ₹4,000 in December 2026.",
                  "categoryExplanation": "Food is 75% of spending.",
                  "monthlyComparisonExplanation": "Spending increased by 50%.",
                  "actionPlan": [
                    "Trim Food increase by ₹500 to stay within your ₹3,500 budget."
                  ]
                }
                """;
        when(chatModelDelegate.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(hallucinatedJson)))))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(validJson)))));

        OllamaSpendingInsightsProvider provider = new OllamaSpendingInsightsProvider(
                ruleBasedProvider, builderProvider, true, "llama3.2", 5L);

        SpendingInsightsResponse rejected = provider.analyze(sampleInput());
        assertFalse(rejected.isAiEnhanced());
        assertTrue(rejected.isFallbackUsed());
        assertEquals("EXPLAINABLE_RULE_BASED", rejected.getAnalysisEngine());
        assertNull(rejected.getAiNarrative());
        assertTrue(rejected.getFallbackReason().contains("unverified"));

        // Ungrounded narrative must not have been cached; next call with valid grounded amounts succeeds
        SpendingInsightsResponse recovered = provider.analyze(sampleInput());
        assertTrue(recovered.isAiEnhanced());
        assertFalse(recovered.isFallbackUsed());
        assertNotNull(recovered.getAiNarrative());
        verify(chatModelDelegate, times(2)).call(any(Prompt.class));
    }

    @Test
    void rejectsPlainTextResponseWithUnsupportedCurrencyAndRejectsInventedSavingsWhenZeroOpportunities() {
        // 1. Non-JSON plain-text response (>= 20 chars) containing unsupported ₹550 must fall back
        when(chatModelDelegate.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(
                        new AssistantMessage("You spent ₹4,000 in December 2026 and could cut ₹550.")))));

        OllamaSpendingInsightsProvider provider = new OllamaSpendingInsightsProvider(
                ruleBasedProvider, builderProvider, true, "llama3.2", 5L);

        SpendingInsightsResponse plainTextRejected = provider.analyze(sampleInput());
        assertFalse(plainTextRejected.isAiEnhanced());
        assertTrue(plainTextRejected.isFallbackUsed());
        assertNull(plainTextRejected.getAiNarrative());
        assertTrue(plainTextRejected.getFallbackReason().contains("unverified"));

        // 2. Empty savingsOpportunities / 0 potentialMonthlySavings rejects invented ₹550 target
        SpendingAnalysisInput healthyBudgetInput = SpendingAnalysisInput.builder()
                .targetMonth(targetMonth)
                .currentMonthExpenses(List.of(
                        Expense.builder()
                                .user(user)
                                .title("Groceries")
                                .amount(new BigDecimal("3000.00"))
                                .category("Food")
                                .date(LocalDate.of(2026, 12, 5))
                                .build()
                ))
                .previousMonthExpenses(List.of(
                        Expense.builder()
                                .user(user)
                                .title("Prev Groceries")
                                .amount(new BigDecimal("3000.00"))
                                .category("Food")
                                .date(LocalDate.of(2026, 11, 5))
                                .build()
                ))
                .priorBaselineExpenses(List.of())
                .budgets(List.of(
                        Budget.builder()
                                .user(user)
                                .category("Food")
                                .amount(new BigDecimal("6000.00"))
                                .build()
                ))
                .build();

        String inventedTargetJson = """
                {
                  "summary": "You spent ₹3,000 in December 2026.",
                  "categoryExplanation": "Food used 50% of your ₹6,000 budget.",
                  "monthlyComparisonExplanation": "Spending matched November at ₹3,000.",
                  "actionPlan": [
                    "Cut ₹550 from Food to boost your savings."
                  ]
                }
                """;
        when(chatModelDelegate.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(inventedTargetJson)))));

        SpendingInsightsResponse zeroSavingsRejected = provider.analyze(healthyBudgetInput);
        assertFalse(zeroSavingsRejected.isAiEnhanced());
        assertTrue(zeroSavingsRejected.isFallbackUsed());
        assertEquals(new BigDecimal("0.00"), zeroSavingsRejected.getPotentialMonthlySavings());
        assertTrue(zeroSavingsRejected.getSavingsOpportunities().isEmpty());
        assertTrue(zeroSavingsRejected.getFallbackReason().contains("unverified"));
    }

    private OllamaSpendingInsightsProvider buildHttpBackedProvider(String baseUrl, long timeoutSeconds) {
        OllamaApi ollamaApi = OllamaApi.builder()
                .baseUrl(baseUrl)
                .responseErrorHandler(RetryUtils.DEFAULT_RESPONSE_ERROR_HANDLER)
                .build();
        RetryTemplate zeroRetryTemplate = new RetryTemplate(RetryPolicy.builder().maxRetries(0).build());
        OllamaChatModel chatModel = OllamaChatModel.builder()
                .ollamaApi(ollamaApi)
                .options(OllamaChatOptions.builder().model("llama3.2").build())
                .retryTemplate(zeroRetryTemplate)
                .build();

        @SuppressWarnings("unchecked")
        ObjectProvider<ChatClient.Builder> httpBuilderProvider = mock(ObjectProvider.class);
        when(httpBuilderProvider.getIfAvailable()).thenAnswer(inv -> ChatClient.builder(chatModel));

        return new OllamaSpendingInsightsProvider(
                ruleBasedProvider, httpBuilderProvider, true, "llama3.2", timeoutSeconds);
    }

    private static HttpServer startStubOllamaServer(
            int statusCode,
            String responseBody,
            long delayMillis,
            AtomicInteger attempts) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/chat", exchange -> {
            attempts.incrementAndGet();
            try {
                if (delayMillis > 0) {
                    Thread.sleep(delayMillis);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            try {
                exchange.sendResponseHeaders(statusCode, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            } catch (IOException ignored) {
                // Client disconnected after timeout
            }
        });
        server.start();
        return server;
    }

    private static int findUnusedPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
