package com.harsh.expensetracker.service;

import com.harsh.expensetracker.dto.SettlementResponse;

import java.util.List;

public interface SettlementService {

    List<SettlementResponse> getSettlements(Long groupId);
}