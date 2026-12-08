package com.harsh.expensetracker.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiSpendingNarrative {

    private String summary;
    private String categoryExplanation;
    private String monthlyComparisonExplanation;
    private List<String> actionPlan;
}
