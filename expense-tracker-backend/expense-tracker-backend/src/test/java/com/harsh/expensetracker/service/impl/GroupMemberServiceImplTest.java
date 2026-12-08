package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.GroupMemberResponse;
import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.GroupMember;
import com.harsh.expensetracker.entity.Role;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.AccessDeniedException;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import com.harsh.expensetracker.exception.UserAlreadyExistsException;
import com.harsh.expensetracker.repository.ExpenseGroupRepository;
import com.harsh.expensetracker.repository.GroupMemberRepository;
import com.harsh.expensetracker.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GroupMemberServiceImplTest {

    @Mock
    private GroupMemberRepository groupMemberRepository;

    @Mock
    private ExpenseGroupRepository expenseGroupRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private GroupMemberServiceImpl groupMemberService;

    private User creator;
    private User member;
    private User otherMember;
    private ExpenseGroup group;

    @BeforeEach
    void setUp() {
        creator = User.builder().id(1L).fullName("Creator").email("creator@example.com").role(Role.USER).build();
        member = User.builder().id(2L).fullName("Member").email("member@example.com").role(Role.USER).build();
        otherMember = User.builder().id(3L).fullName("Other").email("other@example.com").role(Role.USER).build();

        group = ExpenseGroup.builder().id(10L).name("Trip").createdBy(creator).build();
        when(expenseGroupRepository.findById(10L)).thenReturn(Optional.of(group));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate(User user) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user.getEmail(), null, List.of())
        );
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
    }

    @Test
    void creatorCanAddMemberByEmail() {
        authenticate(creator);
        when(userRepository.findByEmail("member@example.com")).thenReturn(Optional.of(member));
        when(groupMemberRepository.existsByGroupAndUser(group, member)).thenReturn(false);
        when(groupMemberRepository.save(any(GroupMember.class))).thenAnswer(inv -> {
            GroupMember gm = inv.getArgument(0);
            gm.setId(50L);
            return gm;
        });

        GroupMemberResponse response = groupMemberService.addMemberByEmail(10L, "member@example.com");

        assertEquals(2L, response.getUserId());
        assertEquals("Member", response.getUserName());
    }

    @Test
    void nonCreatorCannotAddMember() {
        authenticate(member);

        assertThrows(ResourceNotFoundException.class,
                () -> groupMemberService.addMemberByEmail(10L, "other@example.com"));
        verify(groupMemberRepository, never()).save(any());
    }

    @Test
    void rejectsDuplicateMemberAndCreatorSelfAdd() {
        authenticate(creator);
        when(userRepository.findByEmail("creator@example.com")).thenReturn(Optional.of(creator));
        assertThrows(UserAlreadyExistsException.class,
                () -> groupMemberService.addMemberByEmail(10L, "creator@example.com"));

        when(userRepository.findByEmail("member@example.com")).thenReturn(Optional.of(member));
        when(groupMemberRepository.existsByGroupAndUser(group, member)).thenReturn(true);
        assertThrows(UserAlreadyExistsException.class,
                () -> groupMemberService.addMemberByEmail(10L, "member@example.com"));
    }

    @Test
    void memberCanLeaveButCannotRemoveOthersAndCreatorCannotLeave() {
        authenticate(member);
        when(userRepository.findById(2L)).thenReturn(Optional.of(member));
        GroupMember membership = GroupMember.builder().id(51L).group(group).user(member).build();
        when(groupMemberRepository.findByGroupAndUser(group, member)).thenReturn(Optional.of(membership));

        groupMemberService.removeMember(10L, 2L);
        verify(groupMemberRepository).delete(membership);

        assertThrows(AccessDeniedException.class, () -> groupMemberService.removeMember(10L, 3L));

        authenticate(creator);
        assertThrows(AccessDeniedException.class, () -> groupMemberService.removeMember(10L, 1L));
    }
}
