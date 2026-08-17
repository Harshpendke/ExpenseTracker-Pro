package com.harsh.expensetracker.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Builder
@AllArgsConstructor
public class GroupMemberResponse {

    private Long id;

    private Long groupId;

    private Long userId;

    private String userName;

    private LocalDateTime joinedAt;
}