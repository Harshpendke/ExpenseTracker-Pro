package com.harsh.expensetracker.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Builder
@AllArgsConstructor
public class GroupResponse {

    private Long id;

    private String name;

    private Long createdById;

    private String createdByName;

    private LocalDateTime createdAt;
}