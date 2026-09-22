package com.harsh.expensetracker.controller;

import com.harsh.expensetracker.dto.GroupMemberResponse;
import com.harsh.expensetracker.service.GroupMemberService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/groups")
@RequiredArgsConstructor
public class GroupMemberController {

    private final GroupMemberService groupMemberService;

    @GetMapping("/{groupId}/members")
    public ResponseEntity<List<GroupMemberResponse>> getGroupMembers(
            @PathVariable Long groupId) {

        return ResponseEntity.ok(
                groupMemberService.getGroupMembers(groupId)
        );
    }

    @PostMapping("/{groupId}/members/{userId}")
    public ResponseEntity<GroupMemberResponse> addMember(
            @PathVariable Long groupId,
            @PathVariable Long userId) {

        GroupMemberResponse member =
                groupMemberService.addMember(
                        groupId,
                        userId
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(member);
    }

    @PostMapping("/{groupId}/members")
    public ResponseEntity<GroupMemberResponse> addMemberByEmail(
            @PathVariable Long groupId,
            @RequestParam String email) {

        GroupMemberResponse member =
                groupMemberService.addMemberByEmail(
                        groupId,
                        email
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(member);
    }

    @DeleteMapping("/{groupId}/members/{userId}")
    public ResponseEntity<Void> removeMember(
            @PathVariable Long groupId,
            @PathVariable Long userId) {

        groupMemberService.removeMember(
                groupId,
                userId
        );

        return ResponseEntity.noContent().build();
    }
}