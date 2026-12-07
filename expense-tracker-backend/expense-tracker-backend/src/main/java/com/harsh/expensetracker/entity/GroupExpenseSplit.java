package com.harsh.expensetracker.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "group_expense_splits",
        uniqueConstraints = {
                @UniqueConstraint(
                        columnNames = {"group_expense_id", "user_id"}
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GroupExpenseSplit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "group_expense_id", nullable = false)
    private GroupExpense groupExpense;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @NotNull(message = "Share amount is required")
    @PositiveOrZero(message = "Share amount cannot be negative")
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal shareAmount;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status")
    private SplitPaymentStatus paymentStatus = SplitPaymentStatus.UNPAID;

    private LocalDateTime paidAt;

    @PrePersist
    public void onCreate() {
        if (paymentStatus == null) {
            paymentStatus = SplitPaymentStatus.UNPAID;
        }
    }
}