package com.harsh.expensetracker.controller;

import com.harsh.expensetracker.dto.SpendingInsightsResponse;
import com.harsh.expensetracker.service.SpendingInsightsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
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

    @GetMapping("/spending")
    public ResponseEntity<SpendingInsightsResponse> getSpendingInsights(
            @RequestParam(required = false) String month) {

        YearMonth targetMonth = parseMonth(month);
        return ResponseEntity.ok(
                spendingInsightsService.getSpendingInsights(targetMonth)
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
