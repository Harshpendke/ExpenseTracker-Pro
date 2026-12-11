package com.harsh.expensetracker.controller;

import com.harsh.expensetracker.config.SecurityConfig;
import com.harsh.expensetracker.dto.BudgetSummaryResponse;
import com.harsh.expensetracker.dto.FinanceChatRequest;
import com.harsh.expensetracker.dto.FinanceChatResponse;
import com.harsh.expensetracker.dto.SpendingInsightsResponse;
import com.harsh.expensetracker.security.CustomUserDetailsService;
import com.harsh.expensetracker.security.JwtAuthenticationFilter;
import com.harsh.expensetracker.security.JwtService;
import com.harsh.expensetracker.service.BudgetService;
import com.harsh.expensetracker.service.ExpenseService;
import com.harsh.expensetracker.service.FinanceAssistantService;
import com.harsh.expensetracker.service.NotificationService;
import com.harsh.expensetracker.service.SpendingInsightsService;
import com.harsh.expensetracker.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        SpendingInsightsController.class,
        ExpenseController.class,
        BudgetController.class,
        NotificationController.class,
        UserController.class
})
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        JwtService.class
})
class ApiSecurityAndControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    @MockitoBean
    private SpendingInsightsService spendingInsightsService;

    @MockitoBean
    private FinanceAssistantService financeAssistantService;

    @MockitoBean
    private ExpenseService expenseService;

    @MockitoBean
    private BudgetService budgetService;

    @MockitoBean
    private NotificationService notificationService;

    @MockitoBean
    private UserService userService;

    @Test
    void rejectsUnauthenticatedAccessToProtectedEndpoints() throws Exception {
        mockMvc.perform(get("/api/insights/spending"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/expenses"))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsInvalidJwtTokenWith401() throws Exception {
        mockMvc.perform(get("/api/insights/spending")
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid or expired token"));
    }

    @Test
    void allowsAuthenticatedInsightsRequestAndValidatesMonthParam() throws Exception {
        String token = jwtService.generateToken("alice@example.com");
        when(customUserDetailsService.loadUserByUsername("alice@example.com"))
                .thenReturn(new User("alice@example.com", "hashed", List.of()));

        when(spendingInsightsService.getSpendingInsights(YearMonth.of(2026, 12)))
                .thenReturn(SpendingInsightsResponse.builder()
                        .analysisEngine("EXPLAINABLE_RULE_BASED")
                        .month("2026-12")
                        .hasExpenses(true)
                        .totalMonthlySpending(new BigDecimal("2500.00"))
                        .potentialMonthlySavings(new BigDecimal("250.00"))
                        .categoryAnalysis(List.of())
                        .recommendations(List.of())
                        .savingsOpportunities(List.of())
                        .build());

        mockMvc.perform(get("/api/insights/spending")
                        .param("month", "2026-12")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2026-12"))
                .andExpect(jsonPath("$.totalMonthlySpending").value(2500.00));

        mockMvc.perform(get("/api/insights/spending")
                        .param("month", "bad-month")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid month format. Expected YYYY-MM"));

        when(spendingInsightsService.getSpendingInsights(YearMonth.of(2026, 12), true))
                .thenReturn(SpendingInsightsResponse.builder()
                        .analysisEngine("SPRING_AI_OLLAMA")
                        .aiEnhanced(true)
                        .month("2026-12")
                        .hasExpenses(true)
                        .totalMonthlySpending(new BigDecimal("2500.00"))
                        .potentialMonthlySavings(new BigDecimal("250.00"))
                        .categoryAnalysis(List.of())
                        .recommendations(List.of())
                        .savingsOpportunities(List.of())
                        .build());

        mockMvc.perform(get("/api/insights/spending")
                        .param("month", "2026-12")
                        .param("refresh", "true")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiEnhanced").value(true));

        YearMonth currentMonth = YearMonth.now();
        when(spendingInsightsService.getSpendingInsights(currentMonth))
                .thenReturn(SpendingInsightsResponse.builder()
                        .analysisEngine("EXPLAINABLE_RULE_BASED")
                        .month(currentMonth.toString())
                        .hasExpenses(false)
                        .totalMonthlySpending(BigDecimal.ZERO)
                        .potentialMonthlySavings(BigDecimal.ZERO)
                        .categoryAnalysis(List.of())
                        .recommendations(List.of())
                        .savingsOpportunities(List.of())
                        .build());

        mockMvc.perform(get("/api/insights/spending")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value(currentMonth.toString()));
    }

    @Test
    void validatesExpenseAndRegistrationPayloads() throws Exception {
        String token = jwtService.generateToken("alice@example.com");
        when(customUserDetailsService.loadUserByUsername("alice@example.com"))
                .thenReturn(new User("alice@example.com", "hashed", List.of()));

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"amount\":-50,\"date\":null}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"\",\"email\":\"not-an-email\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/budgets")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"\",\"amount\":0}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/notifications/read-all"))
                .andExpect(status().isForbidden());
    }

    @Test
    void protectsAndValidatesFinanceAssistantChatEndpoint() throws Exception {
        mockMvc.perform(post("/api/insights/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Why did my expenses increase?\"}"))
                .andExpect(status().isForbidden());

        String token = jwtService.generateToken("alice@example.com");
        when(customUserDetailsService.loadUserByUsername("alice@example.com"))
                .thenReturn(new User("alice@example.com", "hashed", List.of()));

        mockMvc.perform(post("/api/insights/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"\"}"))
                .andExpect(status().isBadRequest());

        String tooLong = "x".repeat(501);
        mockMvc.perform(post("/api/insights/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"" + tooLong + "\"}"))
                .andExpect(status().isBadRequest());

        when(financeAssistantService.askQuestion(any(FinanceChatRequest.class)))
                .thenReturn(FinanceChatResponse.builder()
                        .answer("Food is your highest category at ₹3,000.")
                        .month("2026-12")
                        .aiEnhanced(true)
                        .fallbackUsed(false)
                        .model("llama3.2")
                        .dataSourcesUsed(List.of("Monthly Expenses", "Category Breakdown"))
                        .build());

        mockMvc.perform(post("/api/insights/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Which category consumes most of my money?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiEnhanced").value(true))
                .andExpect(jsonPath("$.answer").value("Food is your highest category at ₹3,000."));
    }

    @Test
    void validatesOptionalMonthParamOnBudgetSummaryEndpoint() throws Exception {
        String token = jwtService.generateToken("alice@example.com");
        when(customUserDetailsService.loadUserByUsername("alice@example.com"))
                .thenReturn(new User("alice@example.com", "hashed", List.of()));

        when(budgetService.getBudgetSummary(10L))
                .thenReturn(BudgetSummaryResponse.builder()
                        .category("Food")
                        .budget(new BigDecimal("5000.00"))
                        .spent(new BigDecimal("1500.00"))
                        .remaining(new BigDecimal("3500.00"))
                        .percentageUsed(new BigDecimal("30.00"))
                        .status("WITHIN_BUDGET")
                        .build());

        when(budgetService.getBudgetSummary(10L, YearMonth.of(2026, 11)))
                .thenReturn(BudgetSummaryResponse.builder()
                        .category("Food")
                        .budget(new BigDecimal("5000.00"))
                        .spent(new BigDecimal("4200.00"))
                        .remaining(new BigDecimal("800.00"))
                        .percentageUsed(new BigDecimal("84.00"))
                        .status("WARNING")
                        .build());

        mockMvc.perform(get("/api/budgets/10/summary")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spent").value(1500.00))
                .andExpect(jsonPath("$.status").value("WITHIN_BUDGET"));

        mockMvc.perform(get("/api/budgets/10/summary")
                        .param("month", "2026-11")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spent").value(4200.00))
                .andExpect(jsonPath("$.status").value("WARNING"));

        mockMvc.perform(get("/api/budgets/10/summary")
                        .param("month", "bad-month")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid month format. Expected YYYY-MM"));
    }
}
