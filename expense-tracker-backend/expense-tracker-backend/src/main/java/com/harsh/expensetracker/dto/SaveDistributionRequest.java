package com.harsh.expensetracker.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class SaveDistributionRequest {

    @NotEmpty(message = "At least one share is required")
    @Valid
    private List<DistributionShareRequest> shares;
}
