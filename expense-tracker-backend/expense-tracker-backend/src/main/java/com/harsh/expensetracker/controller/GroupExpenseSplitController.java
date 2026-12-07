package com.harsh.expensetracker.controller;

import com.harsh.expensetracker.dto.SaveDistributionRequest;
import com.harsh.expensetracker.entity.GroupExpenseSplit;
import com.harsh.expensetracker.service.GroupExpenseSplitService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/groups")
@RequiredArgsConstructor
public class GroupExpenseSplitController {

    private final GroupExpenseSplitService splitService;

    @GetMapping("/{groupId}/expenses/{expenseId}/splits")
    public ResponseEntity<List<GroupExpenseSplit>> getSplits(
            @PathVariable Long groupId,
            @PathVariable Long expenseId) {

        return ResponseEntity.ok(
                splitService.getSplits(groupId, expenseId)
        );
    }

    @PostMapping("/{groupId}/expenses/{expenseId}/splits")
    public ResponseEntity<GroupExpenseSplit> addSplit(
            @PathVariable Long groupId,
            @PathVariable Long expenseId,
            @RequestBody Map<String, Object> request) {

        if (request == null
                || request.get("userId") == null
                || request.get("shareAmount") == null) {
            throw new IllegalArgumentException(
                    "userId and shareAmount are required");
        }

        Long userId;
        BigDecimal shareAmount;

        try {
            userId = Long.valueOf(request.get("userId").toString());
            shareAmount = new BigDecimal(request.get("shareAmount").toString());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(
                    "userId and shareAmount must be valid numbers");
        }

        GroupExpenseSplit split =
                splitService.addSplit(
                        groupId,
                        expenseId,
                        userId,
                        shareAmount
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(split);
    }

    @PutMapping("/{groupId}/expenses/{expenseId}/splits")
    public ResponseEntity<List<GroupExpenseSplit>> saveDistribution(
            @PathVariable Long groupId,
            @PathVariable Long expenseId,
            @Valid @RequestBody SaveDistributionRequest request) {

        return ResponseEntity.ok(
                splitService.saveDistribution(
                        groupId,
                        expenseId,
                        request.getShares()));
    }

    @DeleteMapping(
            "/{groupId}/expenses/{expenseId}/splits/{splitId}"
    )
    public ResponseEntity<Void> deleteSplit(
            @PathVariable Long groupId,
            @PathVariable Long expenseId,
            @PathVariable Long splitId) {

        splitService.deleteSplit(
                groupId,
                expenseId,
                splitId
        );

        return ResponseEntity.noContent().build();
    }
}