package com.harsh.expensetracker.repository;

import com.harsh.expensetracker.entity.ExpenseGroup;
import com.harsh.expensetracker.entity.GroupMember;
import com.harsh.expensetracker.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface GroupMemberRepository extends JpaRepository<GroupMember, Long> {

    List<GroupMember> findByGroup(ExpenseGroup group);

    List<GroupMember> findByUser(User user);

    Optional<GroupMember> findByGroupAndUser(
            ExpenseGroup group,
            User user
    );

    boolean existsByGroupAndUser(
            ExpenseGroup group,
            User user
    );
    void deleteByGroup(ExpenseGroup group);
}