package com.harsh.expensetracker.controller;

import com.harsh.expensetracker.dto.GroupResponse;
import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.service.ExpenseGroupService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/groups")
@RequiredArgsConstructor
public class ExpenseGroupController {

    private final ExpenseGroupService expenseGroupService;

    @GetMapping
    public ResponseEntity<List<GroupResponse>> getMyGroups() {
        return ResponseEntity.ok(
                expenseGroupService.getMyGroups()
        );
    }

    @GetMapping("/{id}")
    public ResponseEntity<GroupResponse> getGroupById(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                expenseGroupService.getGroupById(id)
        );
    }

    @PostMapping
    public ResponseEntity<GroupResponse> createGroup(
            @Valid @RequestBody ExpenseGroup group) {

        GroupResponse created =
                expenseGroupService.createGroup(group);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(created);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteGroup(
            @PathVariable Long id) {

        expenseGroupService.deleteGroup(id);

        return ResponseEntity.noContent().build();
    }
}