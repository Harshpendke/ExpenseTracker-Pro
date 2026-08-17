package com.harsh.expensetracker.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;

@Getter
@Builder
@AllArgsConstructor
public class SettlementResponse {

    private String fromUser;
    private String toUser;
    private BigDecimal amount;
}