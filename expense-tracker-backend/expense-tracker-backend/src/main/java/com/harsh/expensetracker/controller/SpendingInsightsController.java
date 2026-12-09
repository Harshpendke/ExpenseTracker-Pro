package com.harsh.expensetracker.controller;

import com.harsh.expensetracker.dto.FinanceChatRequest;
import com.harsh.expensetracker.dto.FinanceChatResponse;
import com.harsh.expensetracker.dto.SpendingInsightsResponse;
import com.harsh.expensetracker.service.FinanceAssistantService;
import com.harsh.expensetracker.service.SpendingInsightsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;

@RestController
@RequestMapping("/api/insights")
@RequiredArgsConstructor
@CrossOrigin("*")
public class SpendingInsightsController {

    private final SpendingInsightsService spendingInsightsService;
    private final FinanceAssistantService financeAssistantService;

    @GetMapping("/spending")
    public ResponseEntity<SpendingInsightsResponse> getSpendingInsights(
            @RequestParam(required = false) String month,
            @RequestParam(required = false, defaultValue = "false") boolean refresh) {

        YearMonth targetMonth = parseMonth(month);
        SpendingInsightsResponse response = refresh
                ? spendingInsightsService.getSpendingInsights(targetMonth, true)
                : spendingInsightsService.getSpendingInsights(targetMonth);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/chat")
    public ResponseEntity<FinanceChatResponse> askFinanceQuestion(
            @Valid @RequestBody FinanceChatRequest request) {

        return ResponseEntity.ok(
                financeAssistantService.askQuestion(request)
        );
    }

    private YearMonth parseMonth(String month) {
        if (month == null || month.isBlank()) {
            return YearMonth.now();
        }
        try {
            return YearMonth.parse(month.trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(
                    "Invalid month format. Expected YYYY-MM");
        }
    }
}
