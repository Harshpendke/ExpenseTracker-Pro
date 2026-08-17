package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.ExpenseResponse;
import com.harsh.expensetracker.entity.Expense;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.repository.ExpenseRepository;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.service.ExpenseService;
import com.harsh.expensetracker.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ExpenseServiceImpl implements ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final UserRepository userRepository;

    private User getLoggedInUser() {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        String email = authentication.getName();

        return userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new ResourceNotFoundException("User not found"));
    }

    private ExpenseResponse toResponse(Expense expense) {

        return ExpenseResponse.builder()
                .id(expense.getId())
                .title(expense.getTitle())
                .amount(expense.getAmount())
                .category(expense.getCategory())
                .description(expense.getDescription())
                .date(expense.getDate())
                .createdAt(expense.getCreatedAt())
                .updatedAt(expense.getUpdatedAt())
                .build();
    }

    @Override
    public List<ExpenseResponse> getAllExpenses() {

        User user = getLoggedInUser();

        return expenseRepository.findByUser(user)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    public ExpenseResponse getExpenseById(Long id) {

        User user = getLoggedInUser();

        Expense expense = expenseRepository.findById(id)
                .filter(existing ->
                        existing.getUser().getId()
                                .equals(user.getId()))
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Expense not found"));

        return toResponse(expense);
    }

    @Override
    public ExpenseResponse createExpense(Expense expense) {

        User user = getLoggedInUser();

        expense.setUser(user);

        Expense savedExpense =
                expenseRepository.save(expense);

        return toResponse(savedExpense);
    }

    @Override
    public ExpenseResponse updateExpense(
            Long id,
            Expense expense) {

        Expense existing = getExpenseByIdEntity(id);

        existing.setTitle(expense.getTitle());
        existing.setAmount(expense.getAmount());
        existing.setCategory(expense.getCategory());
        existing.setDescription(expense.getDescription());
        existing.setDate(expense.getDate());

        Expense updatedExpense =
                expenseRepository.save(existing);

        return toResponse(updatedExpense);
    }

    @Override
    public void deleteExpense(Long id) {

        Expense existing = getExpenseByIdEntity(id);

        expenseRepository.delete(existing);
    }

    private Expense getExpenseByIdEntity(Long id) {

        User user = getLoggedInUser();

        return expenseRepository.findById(id)
                .filter(expense ->
                        expense.getUser().getId()
                                .equals(user.getId()))
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Expense not found"));
    }
}