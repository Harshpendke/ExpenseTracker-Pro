package com.harsh.expensetracker.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;

@Getter
@Builder
@AllArgsConstructor
public class HighestCategoryResponse {

    private String category;
    private BigDecimal amount;
    private BigDecimal percentageOfTotal;
    private int expenseCount;
}
