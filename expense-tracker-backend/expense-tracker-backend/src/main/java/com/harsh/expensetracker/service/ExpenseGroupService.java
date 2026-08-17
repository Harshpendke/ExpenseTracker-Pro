package com.harsh.expensetracker.service;

import com.harsh.expensetracker.dto.GroupResponse;
import com.harsh.expensetracker.entity.ExpenseGroup;

import java.util.List;

public interface ExpenseGroupService {

    List<GroupResponse> getMyGroups();

    GroupResponse getGroupById(Long id);

    GroupResponse createGroup(ExpenseGroup group);

    void deleteGroup(Long id);
}