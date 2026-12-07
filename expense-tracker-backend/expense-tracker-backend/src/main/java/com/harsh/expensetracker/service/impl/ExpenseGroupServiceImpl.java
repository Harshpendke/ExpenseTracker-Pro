package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.GroupResponse;
import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.GroupExpense;
import com.harsh.expensetracker.entity.GroupMember;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.repository.ExpenseGroupRepository;
import jakarta.persistence.EntityManager;
import com.harsh.expensetracker.repository.GroupExpenseRepository;
import com.harsh.expensetracker.repository.GroupExpenseSplitRepository;
import com.harsh.expensetracker.repository.GroupMemberRepository;
import com.harsh.expensetracker.repository.SplitPaymentRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.ExpenseGroupService;
import com.harsh.expensetracker.exception.AccessDeniedException;
import lombok.RequiredArgsConstructor;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ExpenseGroupServiceImpl implements ExpenseGroupService {

    private final ExpenseGroupRepository expenseGroupRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final GroupExpenseRepository groupExpenseRepository;
    private final GroupExpenseSplitRepository groupExpenseSplitRepository;
    private final SplitPaymentRepository splitPaymentRepository;
    private final UserRepository userRepository;
    private final EntityManager entityManager;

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

        List<ExpenseGroup> createdGroups =
                expenseGroupRepository.findByCreatedBy(user);

        List<GroupMember> memberships =
                groupMemberRepository.findByUser(user);

        List<ExpenseGroup> allGroups =
                new ArrayList<>(createdGroups);

        for (GroupMember membership : memberships) {

            ExpenseGroup group = membership.getGroup();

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

        boolean isCreator =
                group.getCreatedBy().getId()
                        .equals(user.getId());

        boolean isMember =
                groupMemberRepository
                        .existsByGroupAndUser(group, user);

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
    @Transactional
    public void deleteGroup(Long id) {

        User user = getLoggedInUser();

        // Find group and verify creator permission
        ExpenseGroup group = expenseGroupRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Expense group not found"));

        if (!group.getCreatedBy().getId().equals(user.getId())) {
            throw new AccessDeniedException(
                    "Only the group creator can delete this group");
        }

        // Bulk deletes run immediately in foreign-key order.
        // Clearing the persistence context afterwards stops Hibernate
        // from flushing the already-loaded children after their rows are gone.
        splitPaymentRepository.detachSplitsForGroup(id);
        splitPaymentRepository.detachExpensesForGroup(id);
        splitPaymentRepository.detachGroup(id);

        List<GroupExpense> groupExpenses =
                groupExpenseRepository.findByGroup(group);

        for (GroupExpense expense : groupExpenses) {
            groupExpenseSplitRepository.deleteByGroupExpense(expense);
        }

        groupExpenseRepository.deleteByGroup(group);
        groupMemberRepository.deleteByGroup(group);

        entityManager.flush();
        entityManager.clear();

        expenseGroupRepository.deleteById(id);
    }
}