package com.harsh.expensetracker;

import com.harsh.expensetracker.service.SpendingInsightsProvider;
import com.harsh.expensetracker.service.impl.OllamaSpendingInsightsProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.util.backoff.ExponentialBackOff;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class ExpenseTrackerBackendApplicationTests {

	@Autowired
	private SpendingInsightsProvider spendingInsightsProvider;

	@Autowired
	private RetryTemplate retryTemplate;

	@Test
	void contextLoads() {
		assertInstanceOf(OllamaSpendingInsightsProvider.class, spendingInsightsProvider);
		assertInstanceOf(ExponentialBackOff.class, retryTemplate.getRetryPolicy().getBackOff());
		assertEquals(0L, ((ExponentialBackOff) retryTemplate.getRetryPolicy().getBackOff()).getMaxAttempts());
	}

}
