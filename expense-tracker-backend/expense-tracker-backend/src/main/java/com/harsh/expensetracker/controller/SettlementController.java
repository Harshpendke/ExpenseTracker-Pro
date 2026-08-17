package com.harsh.expensetracker.controller;

import com.harsh.expensetracker.dto.SettlementResponse;
import com.harsh.expensetracker.service.SettlementService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/groups")
@RequiredArgsConstructor
public class SettlementController {

    private final SettlementService settlementService;

    @GetMapping("/{groupId}/settlements")
    public ResponseEntity<List<SettlementResponse>> getSettlements(
            @PathVariable Long groupId) {

        return ResponseEntity.ok(
                settlementService.getSettlements(groupId)
        );
    }
}