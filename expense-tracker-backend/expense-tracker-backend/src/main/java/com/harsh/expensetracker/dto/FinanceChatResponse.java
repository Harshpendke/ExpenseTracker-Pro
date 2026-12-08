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
public class FinanceChatResponse {

    private String answer;
    private String month;
    private boolean aiEnhanced;
    private boolean fallbackUsed;
    private String model;
    private String fallbackReason;
    private List<String> dataSourcesUsed;
}
