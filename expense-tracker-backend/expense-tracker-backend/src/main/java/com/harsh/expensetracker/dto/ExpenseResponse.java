package com.harsh.expensetracker.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Builder
@AllArgsConstructor
public class ExpenseResponse {

    private Long id;

    private String title;

    private BigDecimal amount;

    private String category;

    private String description;

    private LocalDate date;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}