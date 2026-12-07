package com.harsh.expensetracker.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class DistributionShareRequest {

    @NotNull(message = "User is required")
    private Long userId;

    @NotNull(message = "Share amount is required")
    private BigDecimal shareAmount;
}
