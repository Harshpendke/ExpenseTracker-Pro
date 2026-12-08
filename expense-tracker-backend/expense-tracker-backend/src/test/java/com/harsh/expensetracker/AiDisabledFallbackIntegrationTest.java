package com.harsh.expensetracker;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.ai.enabled=false"
})
@AutoConfigureMockMvc
@Transactional
class AiDisabledFallbackIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void usesRuleBasedFallbackEndToEndWhenAiDisabledInConfiguration() throws Exception {
        String email = "ai.disabled." + System.nanoTime() + "@example.com";

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"fullName\":\"Fallback User\",\"email\":\"%s\",\"password\":\"Pass123!\"}",
                                email)))
                .andExpect(status().isCreated());

        MvcResult loginRes = mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"email\":\"%s\",\"password\":\"Pass123!\"}",
                                email)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode loginJson = objectMapper.readTree(loginRes.getResponse().getContentAsString());
        String token = loginJson.get("token").asText();

        mockMvc.perform(post("/api/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"title\":\"Groceries\",\"amount\":2400.00,\"category\":\"Food\",\"date\":\"%s\"}",
                                LocalDate.now())))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/insights/spending")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysisEngine").value("EXPLAINABLE_RULE_BASED"))
                .andExpect(jsonPath("$.aiEnhanced").value(false))
                .andExpect(jsonPath("$.fallbackUsed").value(true))
                .andExpect(jsonPath("$.fallbackReason").value("Generative AI insights are disabled; showing rule-based analysis."))
                .andExpect(jsonPath("$.totalMonthlySpending").value(2400.00))
                .andExpect(jsonPath("$.highestCategory.category").value("Food"))
                .andExpect(jsonPath("$.aiNarrative").doesNotExist());

        mockMvc.perform(post("/api/insights/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Which category consumes most of my money?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiEnhanced").value(false))
                .andExpect(jsonPath("$.fallbackUsed").value(true))
                .andExpect(jsonPath("$.fallbackReason").value("Generative AI assistant is disabled; showing rule-based answer."))
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("Food")));
    }
}
