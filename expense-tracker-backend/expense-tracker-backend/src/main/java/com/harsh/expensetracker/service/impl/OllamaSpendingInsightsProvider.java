package com.harsh.expensetracker.service.impl;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.harsh.expensetracker.dto.AiSpendingNarrative;
import com.harsh.expensetracker.dto.CategorySpendingInsight;
import com.harsh.expensetracker.dto.SpendingComparisonResponse;
import com.harsh.expensetracker.dto.SpendingInsightsResponse;
import com.harsh.expensetracker.dto.SpendingRecommendation;
import com.harsh.expensetracker.service.SpendingAnalysisInput;
import com.harsh.expensetracker.service.SpendingInsightsProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Spring AI + Ollama backed spending insights provider.
 * All financial math is computed first by {@link RuleBasedSpendingInsightsProvider}
 * in Java; the LLM receives only anonymized aggregated metrics to generate
 * natural-language explanations and saving guidance, falling back cleanly when
 * Ollama is unavailable or times out.
 */
@Slf4j
@Component
@Primary
public class OllamaSpendingInsightsProvider implements SpendingInsightsProvider {

    public static final String ENGINE_ID = "SPRING_AI_OLLAMA";

    private static final ObjectMapper OBJECT_MAPPER = JsonMapper.builder().build();
    private static final ExecutorService AI_CALL_EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private static final String SYSTEM_PROMPT = """
            You are a personal finance analyst inside ExpenseTracker-Pro.
            You will receive verified monthly spending metrics calculated by the backend in INR (₹).
            Rules:
            1. Use ONLY the numbers, categories, percentages, and budgets present in the provided JSON summary.
            2. NEVER invent transactions, categories, or financial amounts.
            3. If historical data or budgets are missing, explicitly note that limitation rather than guessing.
            4. Respond ONLY with a valid JSON object matching this exact schema (no markdown fences, no extra text):
            {
              "summary": "2-3 sentence personalized spending overview referencing the actual INR totals",
              "categoryExplanation": "1-2 sentence explanation of top categories and category shares",
              "monthlyComparisonExplanation": "1-2 sentence explanation of month-over-month change or unusual spending spikes",
              "actionPlan": [
                "Practical saving or budget improvement recommendation 1",
                "Practical saving or budget improvement recommendation 2",
                "Practical saving or budget improvement recommendation 3"
              ]
            }
            """;

    private final RuleBasedSpendingInsightsProvider fallbackProvider;
    private final ObjectProvider<ChatClient.Builder> chatClientBuilderProvider;
    private final boolean aiEnabled;
    private final String configuredModel;
    private final long timeoutSeconds;

    @Autowired
    public OllamaSpendingInsightsProvider(
            RuleBasedSpendingInsightsProvider fallbackProvider,
            ObjectProvider<ChatClient.Builder> chatClientBuilderProvider,
            @Value("${app.ai.enabled:true}") boolean aiEnabled,
            @Value("${spring.ai.ollama.chat.model:${spring.ai.ollama.chat.options.model:llama3.2}}") String configuredModel,
            @Value("${app.ai.timeout-seconds:15}") long timeoutSeconds) {
        this.fallbackProvider = fallbackProvider;
        this.chatClientBuilderProvider = chatClientBuilderProvider;
        this.aiEnabled = aiEnabled;
        this.configuredModel = configuredModel;
        this.timeoutSeconds = timeoutSeconds;
    }

    @Override
    public SpendingInsightsResponse analyze(SpendingAnalysisInput input) {
        SpendingInsightsResponse baseline = fallbackProvider.analyze(input);

        if (!baseline.isHasExpenses()) {
            return baseline.toBuilder()
                    .aiEnhanced(false)
                    .fallbackUsed(false)
                    .fallbackReason(null)
                    .build();
        }

        if (!aiEnabled) {
            return withFallback(baseline, "Generative AI insights are disabled; showing rule-based analysis.");
        }

        ChatClient.Builder builder = chatClientBuilderProvider.getIfAvailable();
        if (builder == null) {
            return withFallback(baseline, "AI model client is unavailable; showing rule-based analysis.");
        }

        try {
            String summaryJson = serializeAnonymizedSummary(baseline);
            ChatClient chatClient = builder.build();

            String rawContent = executeWithTimeout(() ->
                    chatClient.prompt()
                            .system(SYSTEM_PROMPT)
                            .user("Verified monthly spending summary:\n" + summaryJson)
                            .call()
                            .content(),
                    timeoutSeconds
            );

            AiSpendingNarrative narrative = parseNarrative(rawContent);
            if (narrative == null) {
                log.warn("Ollama returned an empty or unparseable spending narrative; using rule-based fallback");
                return withFallback(baseline, "AI response was incomplete; showing rule-based analysis.");
            }

            return baseline.toBuilder()
                    .analysisEngine(ENGINE_ID)
                    .aiEnhanced(true)
                    .fallbackUsed(false)
                    .model(configuredModel)
                    .fallbackReason(null)
                    .aiNarrative(narrative)
                    .build();
        } catch (TimeoutException ex) {
            log.warn("Ollama spending insights timed out after {}s; using rule-based fallback", timeoutSeconds);
            return withFallback(baseline, "Local AI service (Ollama) request timed out; showing rule-based analysis.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("Ollama spending insights call interrupted; falling back to rule-based analysis");
            return withFallback(baseline, "Local AI service (Ollama) request was interrupted; showing rule-based analysis.");
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            log.warn("Ollama unavailable for spending insights ({}); using rule-based fallback", cause.getClass().getSimpleName());
            return withFallback(baseline, "Local AI service (Ollama) is unavailable; showing rule-based analysis.");
        } catch (Exception ex) {
            log.warn("Ollama unavailable for spending insights ({}); using rule-based fallback", ex.getClass().getSimpleName());
            return withFallback(baseline, "Local AI service (Ollama) is unavailable; showing rule-based analysis.");
        }
    }

    static String executeWithTimeout(Supplier<String> task, long timeoutSeconds)
            throws InterruptedException, ExecutionException, TimeoutException {
        Future<String> future = AI_CALL_EXECUTOR.submit(task::get);
        try {
            return future.get(Math.max(1L, timeoutSeconds), TimeUnit.SECONDS);
        } catch (TimeoutException | InterruptedException ex) {
            future.cancel(true);
            throw ex;
        }
    }

    private SpendingInsightsResponse withFallback(SpendingInsightsResponse baseline, String reason) {
        return baseline.toBuilder()
                .analysisEngine(RuleBasedSpendingInsightsProvider.ENGINE_ID)
                .aiEnhanced(false)
                .fallbackUsed(true)
                .model(null)
                .fallbackReason(reason)
                .aiNarrative(null)
                .build();
    }

    private String serializeAnonymizedSummary(SpendingInsightsResponse baseline) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("month", baseline.getMonth());
        payload.put("currency", "INR");
        payload.put("currentMonthExpenseCount", baseline.getCurrentMonthExpenseCount());
        payload.put("totalMonthlySpending", baseline.getTotalMonthlySpending());
        payload.put("potentialMonthlySavings", baseline.getPotentialMonthlySavings());
        payload.put("highestCategory", baseline.getHighestCategory());

        SpendingComparisonResponse cmp = baseline.getMonthlyComparison();
        if (cmp != null) {
            payload.put("monthlyComparison", cmp);
        }

        List<CategorySpendingInsight> categories = baseline.getCategoryAnalysis();
        payload.put("categories", categories == null ? List.of() : categories);

        List<String> ruleSignals = baseline.getRecommendations() == null
                ? List.of()
                : baseline.getRecommendations().stream()
                        .map(SpendingRecommendation::getMessage)
                        .toList();
        payload.put("verifiedObservations", ruleSignals);

        return OBJECT_MAPPER.writeValueAsString(payload);
    }

    static AiSpendingNarrative parseNarrative(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            return null;
        }

        String cleaned = stripCodeFences(rawContent.trim());
        int firstBrace = cleaned.indexOf('{');
        int lastBrace = cleaned.lastIndexOf('}');
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            String jsonSlice = cleaned.substring(firstBrace, lastBrace + 1);
            try {
                AiSpendingNarrative parsed = OBJECT_MAPPER.readValue(jsonSlice, AiSpendingNarrative.class);
                if (parsed == null || !hasUsefulContent(parsed)) {
                    return null;
                }
                if (parsed.getActionPlan() == null) {
                    parsed.setActionPlan(List.of());
                }
                return parsed;
            } catch (Exception ignored) {
                // Fall back cleanly if the model returned non-JSON prose below
            }
        }

        if (cleaned.length() >= 20) {
            return AiSpendingNarrative.builder()
                    .summary(cleaned)
                    .categoryExplanation(null)
                    .monthlyComparisonExplanation(null)
                    .actionPlan(List.of())
                    .build();
        }
        return null;
    }

    private static boolean hasUsefulContent(AiSpendingNarrative narrative) {
        return (narrative.getSummary() != null && !narrative.getSummary().isBlank())
                || (narrative.getCategoryExplanation() != null && !narrative.getCategoryExplanation().isBlank())
                || (narrative.getMonthlyComparisonExplanation() != null && !narrative.getMonthlyComparisonExplanation().isBlank())
                || (narrative.getActionPlan() != null && !narrative.getActionPlan().isEmpty());
    }

    private static String stripCodeFences(String text) {
        if (!text.startsWith("```")) {
            return text;
        }
        String withoutOpening = text.replaceFirst("^```[a-zA-Z]*\\s*", "");
        return withoutOpening.replaceFirst("\\s*```$", "").trim();
    }
}
