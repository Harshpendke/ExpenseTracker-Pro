package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.GroupResponse;
import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.repository.ExpenseGroupRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.ExpenseGroupService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ExpenseGroupServiceImpl implements ExpenseGroupService {

    private final ExpenseGroupRepository expenseGroupRepository;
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

        return expenseGroupRepository.findByCreatedBy(user)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    public GroupResponse getGroupById(Long id) {

        User user = getLoggedInUser();

        ExpenseGroup group = expenseGroupRepository.findById(id)
                .filter(existingGroup ->
                        existingGroup.getCreatedBy().getId()
                                .equals(user.getId()))
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Expense group not found"));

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