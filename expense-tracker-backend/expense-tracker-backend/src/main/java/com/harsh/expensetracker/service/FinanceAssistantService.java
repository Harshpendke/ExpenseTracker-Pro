package com.harsh.expensetracker.service;

import com.harsh.expensetracker.dto.FinanceChatRequest;
import com.harsh.expensetracker.dto.FinanceChatResponse;

public interface FinanceAssistantService {

    FinanceChatResponse askQuestion(FinanceChatRequest request);
}
