package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.GroupMemberResponse;
import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.GroupMember;
import com.harsh.expensetracker.entity.PaymentStatus;
import com.harsh.expensetracker.entity.SplitPaymentStatus;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.AccessDeniedException;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.exception.UserAlreadyExistsException;
import com.harsh.expensetracker.repository.ExpenseGroupRepository;
import com.harsh.expensetracker.repository.GroupExpenseSplitRepository;
import com.harsh.expensetracker.repository.GroupMemberRepository;
import com.harsh.expensetracker.repository.SplitPaymentRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.GroupMemberService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class GroupMemberServiceImpl implements GroupMemberService {

    private final GroupMemberRepository groupMemberRepository;
    private final ExpenseGroupRepository expenseGroupRepository;
    private final GroupExpenseSplitRepository groupExpenseSplitRepository;
    private final SplitPaymentRepository splitPaymentRepository;
    private final UserRepository userRepository;

    private User getLoggedInUser() {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        String email = authentication.getName();

        return userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new ResourceNotFoundException("User not found"));
    }

    private ExpenseGroup getGroup(Long groupId) {

        return expenseGroupRepository.findById(groupId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Expense group not found"));
    }

    private void verifyCreator(
            ExpenseGroup group,
            User user) {

        if (!group.getCreatedBy().getId()
                .equals(user.getId())) {

            throw new ResourceNotFoundException(
                    "Expense group not found");
        }
    }

    private GroupMemberResponse toResponse(
            GroupMember member) {

        return GroupMemberResponse.builder()
                .id(member.getId())
                .groupId(member.getGroup().getId())
                .userId(member.getUser().getId())
                .userName(member.getUser().getFullName())
                .joinedAt(member.getJoinedAt())
                .build();
    }

    @Override
    public List<GroupMemberResponse> getGroupMembers(
            Long groupId) {

        User user = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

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

        return groupMemberRepository.findByGroup(group)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    public GroupMemberResponse addMember(
            Long groupId,
            Long userId) {

        User loggedInUser = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        verifyCreator(group, loggedInUser);

        User userToAdd = userRepository.findById(userId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "User not found"));

        if (group.getCreatedBy().getId()
                .equals(userToAdd.getId())) {

            throw new UserAlreadyExistsException(
                    "Group creator is already a member");
        }

        if (groupMemberRepository
                .existsByGroupAndUser(group, userToAdd)) {

            throw new UserAlreadyExistsException(
                    "User is already a member");
        }

        GroupMember member = GroupMember.builder()
                .group(group)
                .user(userToAdd)
                .build();

        GroupMember savedMember =
                groupMemberRepository.save(member);

        return toResponse(savedMember);
    }

    @Override
    public GroupMemberResponse addMemberByEmail(
            Long groupId,
            String email) {

        User loggedInUser = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        verifyCreator(group, loggedInUser);

        User userToAdd = userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "User not registered"));

        if (group.getCreatedBy().getId()
                .equals(userToAdd.getId())) {

            throw new UserAlreadyExistsException(
                    "Group creator is already a member");
        }

        if (groupMemberRepository
                .existsByGroupAndUser(group, userToAdd)) {

            throw new UserAlreadyExistsException(
                    "User is already a member");
        }

        GroupMember member = GroupMember.builder()
                .group(group)
                .user(userToAdd)
                .build();

        GroupMember savedMember =
                groupMemberRepository.save(member);

        return toResponse(savedMember);
    }

    @Override
    @Transactional
    public void removeMember(
            Long groupId,
            Long userId) {

        User loggedInUser = getLoggedInUser();

        ExpenseGroup group = getGroup(groupId);

        boolean isCreator =
                group.getCreatedBy().getId()
                        .equals(loggedInUser.getId());

        boolean isRemovingSelf =
                loggedInUser.getId()
                        .equals(userId);

        /*
         * Creator can remove any member.
         *
         * Normal member can remove only themselves.
         */
        if (!isCreator && !isRemovingSelf) {

            throw new AccessDeniedException(
                    "Only the group creator can remove other members");
        }

        /*
         * Creator cannot remove themselves
         * using the member removal action.
         */
        if (isCreator && isRemovingSelf) {

            throw new AccessDeniedException(
                    "Group creator cannot leave the group");
        }

        User userToRemove =
                userRepository.findById(userId)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "User not found"));

        GroupMember member =
                groupMemberRepository
                        .findByGroupAndUser(
                                group,
                                userToRemove
                        )
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Group member not found"));

        if (splitPaymentRepository.existsForGroupAndParticipantAndStatus(
                groupId,
                userToRemove,
                PaymentStatus.PENDING)) {
            throw new IllegalArgumentException(
                    "Cannot remove member with pending payment requests in this group");
        }

        if (groupExpenseSplitRepository.existsUnpaidNonSelfShareForUser(
                group,
                userToRemove,
                SplitPaymentStatus.UNPAID)) {
            throw new IllegalArgumentException(
                    "Cannot remove member with unpaid expense shares in this group");
        }

        if (groupExpenseSplitRepository.existsUnpaidReceivableForPayer(
                group,
                userToRemove,
                SplitPaymentStatus.UNPAID)) {
            throw new IllegalArgumentException(
                    "Cannot remove member while other members owe unpaid shares on their expenses");
        }

        groupMemberRepository.delete(member);
    }
}