package com.harsh.expensetracker.service;

import com.harsh.expensetracker.dto.GroupMemberResponse;
import com.harsh.expensetracker.entity.GroupMember;

import java.util.List;

public interface GroupMemberService {

    List<GroupMemberResponse> getGroupMembers(Long groupId);

    GroupMemberResponse addMember(
            Long groupId,
            Long userId
    );

    GroupMemberResponse addMemberByEmail(
            Long groupId,
            String email
    );

    void removeMember(
            Long groupId,
            Long userId
    );
}