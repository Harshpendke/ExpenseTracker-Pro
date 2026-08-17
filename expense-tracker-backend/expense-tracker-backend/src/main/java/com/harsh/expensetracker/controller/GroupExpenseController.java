package com.harsh.expensetracker.controller;

import com.harsh.expensetracker.dto.GroupExpenseResponse;
import com.harsh.expensetracker.entity.GroupExpense;
import com.harsh.expensetracker.service.GroupExpenseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/groups")
@RequiredArgsConstructor
public class GroupExpenseController {

    private final GroupExpenseService groupExpenseService;

    @GetMapping("/{groupId}/expenses")
    public ResponseEntity<List<GroupExpenseResponse>> getGroupExpenses(
            @PathVariable Long groupId) {

        return ResponseEntity.ok(
                groupExpenseService.getGroupExpenses(groupId)
        );
    }

    @GetMapping("/{groupId}/expenses/{expenseId}")
    public ResponseEntity<GroupExpenseResponse> getGroupExpenseById(
            @PathVariable Long groupId,
            @PathVariable Long expenseId) {

        return ResponseEntity.ok(
                groupExpenseService.getGroupExpenseById(
                        groupId,
                        expenseId
                )
        );
    }

    @PostMapping("/{groupId}/expenses")
    public ResponseEntity<GroupExpenseResponse> createGroupExpense(
            @PathVariable Long groupId,
            @Valid @RequestBody GroupExpense expense) {

        GroupExpenseResponse created =
                groupExpenseService.createGroupExpense(
                        groupId,
                        expense
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(created);
    }

    @DeleteMapping("/{groupId}/expenses/{expenseId}")
    public ResponseEntity<Void> deleteGroupExpense(
            @PathVariable Long groupId,
            @PathVariable Long expenseId) {

        groupExpenseService.deleteGroupExpense(
                groupId,
                expenseId
        );

        return ResponseEntity.noContent().build();
    }
}