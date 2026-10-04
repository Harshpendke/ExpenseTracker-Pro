package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.GroupResponse;
import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.GroupMember;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.repository.ExpenseGroupRepository;
import com.harsh.expensetracker.repository.GroupMemberRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.ExpenseGroupService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ExpenseGroupServiceImpl implements ExpenseGroupService {

    private final ExpenseGroupRepository expenseGroupRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final UserRepository userRepository;

    private User getLoggedInUser() {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        String email = authentication.getName();

        return userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new ResourceNotFoundException("User not found"));
    }

    private GroupResponse toResponse(ExpenseGroup group) {

        return GroupResponse.builder()
                .id(group.getId())
                .name(group.getName())
                .createdById(group.getCreatedBy().getId())
                .createdByName(group.getCreatedBy().getFullName())
                .createdAt(group.getCreatedAt())
                .build();
    }

    @Override
    public List<GroupResponse> getMyGroups() {

        User user = getLoggedInUser();

        // Groups created by the logged-in user
        List<ExpenseGroup> createdGroups =
                expenseGroupRepository.findByCreatedBy(user);

        // Groups where the logged-in user is a member
        List<GroupMember> memberships =
                groupMemberRepository.findByUser(user);

        List<ExpenseGroup> allGroups =
                new ArrayList<>(createdGroups);

        // Add member groups
        for (GroupMember membership : memberships) {

            ExpenseGroup group = membership.getGroup();

            // Avoid duplicate groups
            if (allGroups.stream()
                    .noneMatch(existingGroup ->
                            existingGroup.getId()
                                    .equals(group.getId()))) {

                allGroups.add(group);
            }
        }

        return allGroups.stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    public GroupResponse getGroupById(Long id) {

        User user = getLoggedInUser();

        ExpenseGroup group = expenseGroupRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Expense group not found"));

        // User is the creator
        boolean isCreator =
                group.getCreatedBy().getId()
                        .equals(user.getId());

        // User is a member
        boolean isMember =
                groupMemberRepository
                        .existsByGroupAndUser(group, user);

        // User must be either creator or member
        if (!isCreator && !isMember) {

            throw new ResourceNotFoundException(
                    "Expense group not found");
        }

        return toResponse(group);
    }

    @Override
    public GroupResponse createGroup(ExpenseGroup group) {

        User user = getLoggedInUser();

        group.setCreatedBy(user);

        ExpenseGroup savedGroup =
                expenseGroupRepository.save(group);

        return toResponse(savedGroup);
    }

    @Override
    public void deleteGroup(Long id) {

        User user = getLoggedInUser();

        ExpenseGroup group = expenseGroupRepository.findById(id)
                .filter(existingGroup ->
                        existingGroup.getCreatedBy().getId()
                                .equals(user.getId()))
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Expense group not found"));

        expenseGroupRepository.delete(group);
    }
}