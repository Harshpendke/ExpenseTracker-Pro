import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import test from "node:test";
import { fileURLToPath } from "node:url";

import {
  getBudgetSummary,
} from "../src/services/budgetService.js";
import {
  askFinanceQuestion,
  buildInsightsCacheKey,
  getSpendingInsights,
  invalidateSpendingInsightsCache,
  resolveInsightsMonth,
} from "../src/services/insightsService.js";
import {
  aggregateExpensesByCategory,
  computeDashboardPartialLoad,
  formatCurrency,
  formatDate,
  formatSignedCurrencyChange,
  formatSignedPercent,
  getLocalYearMonth,
  normalizeCategoryDisplay,
  normalizeCategoryKey,
  sortRecentExpenses,
  sumExpensesAmount,
} from "../src/utils/format.js";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const frontendRoot = path.resolve(__dirname, "..");

test("formatDate parses YYYY-MM-DD in local calendar without UTC day shift", () => {
  assert.equal(formatDate("2026-12-01"), "1 Dec 2026");
  assert.equal(formatDate("2026-01-05"), "5 Jan 2026");
  assert.equal(formatDate("2026-02-30"), "2026-02-30");
  assert.equal(formatDate(null), "—");
  assert.equal(formatDate(""), "—");
});

test("category normalization merges case and whitespace variants and reconciles totals", () => {
  assert.equal(normalizeCategoryDisplay("  Food  "), "Food");
  assert.equal(normalizeCategoryDisplay(null), "Uncategorized");
  assert.equal(normalizeCategoryDisplay("   "), "Uncategorized");
  assert.equal(normalizeCategoryKey(" food "), "food");
  assert.equal(normalizeCategoryKey("   "), "uncategorized");

  const expenses = [
    { id: 1, amount: 120.4, category: "food" },
    { id: 2, amount: 79.6, category: " Food " },
    { id: 3, amount: 50, category: "FOOD" },
    { id: 4, amount: 30, category: null },
    { id: 5, amount: 20, category: "   " },
  ];

  const categories = aggregateExpensesByCategory(expenses);
  assert.deepEqual(categories, [
    ["Food", 250],
    ["Uncategorized", 50],
  ]);

  const totalFromCategories = categories.reduce((sum, [, amount]) => sum + amount, 0);
  assert.equal(totalFromCategories, sumExpensesAmount(expenses));
  assert.equal(sumExpensesAmount(expenses), 300);
});

test("monetary precision avoids binary floating-point drift and formats zero change cleanly", () => {
  assert.equal(sumExpensesAmount([{ amount: 0.1 }, { amount: 0.2 }]), 0.3);
  assert.equal(formatSignedCurrencyChange(0), formatCurrency(0));
  assert.equal(formatSignedCurrencyChange(-0), formatCurrency(0));
  assert.equal(formatSignedCurrencyChange(0).startsWith("+"), false);
  assert.equal(formatSignedCurrencyChange(550), `+${formatCurrency(550)}`);
  assert.equal(formatSignedCurrencyChange(-200), `-${formatCurrency(200)}`);

  assert.equal(formatSignedPercent(0), "0%");
  assert.equal(formatSignedPercent(-0.001), "0%");
  assert.equal(formatSignedPercent(12.345), "+12.35%");
  assert.equal(formatSignedPercent(-100), "-100%");
  assert.equal(formatSignedPercent("invalid"), "0%");
});

test("sortRecentExpenses breaks equal dates deterministically by descending id", () => {
  const expenses = [
    { id: 10, date: "2026-12-01", title: "Older same day" },
    { id: 25, date: "2026-12-01", title: "Newer same day" },
    { id: 5, date: "2026-12-02", title: "Latest day" },
    { id: 1, date: "2026-11-29", title: "Previous month" },
  ];

  const sorted = sortRecentExpenses(expenses, 3);
  assert.deepEqual(
    sorted.map((item) => item.id),
    [5, 25, 10]
  );
});

test("insightsService resolves local month key and invalidates across month rollover", async () => {
  invalidateSpendingInsightsCache();
  const novEnd = new Date(2026, 10, 30, 23, 59, 0);
  const decStart = new Date(2026, 11, 1, 0, 1, 0);

  assert.equal(getLocalYearMonth(novEnd), "2026-11");
  assert.equal(resolveInsightsMonth(undefined, novEnd), "2026-11");
  assert.equal(
    buildInsightsCacheKey(undefined, { token: "tok", now: novEnd }),
    "tok:2026-11"
  );

  const requestedMonths = [];
  const fakeClient = {
    async get(url, config) {
      requestedMonths.push(config?.params?.month);
      return { data: { month: config?.params?.month, fallbackUsed: false } };
    },
    async post(url, body) {
      return { url, body };
    },
  };

  const firstNov = await getSpendingInsights(undefined, {
    now: novEnd,
    token: "tok",
    client: fakeClient,
  });
  const secondNov = await getSpendingInsights(undefined, {
    now: new Date(2026, 10, 30, 23, 59, 30),
    token: "tok",
    client: fakeClient,
  });
  const decAfterRollover = await getSpendingInsights(undefined, {
    now: decStart,
    token: "tok",
    client: fakeClient,
  });

  assert.equal(firstNov.data.month, "2026-11");
  assert.equal(secondNov.data.month, "2026-11");
  assert.equal(decAfterRollover.data.month, "2026-12");
  assert.deepEqual(requestedMonths, ["2026-11", "2026-12"]);

  const chatRes = await askFinanceQuestion("How much did I spend?", undefined, {
    now: decStart,
    client: fakeClient,
  });
  assert.deepEqual(chatRes.body, {
    question: "How much did I spend?",
    month: "2026-12",
  });
  invalidateSpendingInsightsCache();
});

test("computeDashboardPartialLoad preserves successful sections without fake zeros", () => {
  const result = computeDashboardPartialLoad({
    budgets: [
      { id: 1, category: "Food", limitAmount: 5000 },
      { id: 2, category: " Travel ", limitAmount: 3000 },
    ],
    budgetSummaryResults: [
      {
        status: "fulfilled",
        value: { data: { category: "Food", spent: 1200, budget: 5000, status: "OK" } },
      },
      { status: "rejected", reason: new Error("timeout") },
    ],
    groups: [
      { id: 7, name: "Trip" },
      { id: 8, name: "Roommates" },
    ],
    groupExpenseResults: [
      { status: "fulfilled", value: { data: [{ id: 99 }] } },
      { status: "rejected", reason: new Error("500") },
    ],
    settlementResults: [
      { status: "fulfilled", value: { data: [] } },
      { status: "rejected", reason: new Error("500") },
    ],
  });

  assert.equal(result.failedBudgetCount, 1);
  assert.equal(result.budgetSummaries[0].failed, false);
  assert.equal(result.budgetSummaries[0].spent, 1200);
  assert.equal(result.budgetSummaries[1].failed, true);
  assert.equal(result.budgetSummaries[1].spent, null);
  assert.equal(result.budgetSummaries[1].status, "UNAVAILABLE");
  assert.equal(result.sharedExpensesFailed, true);
  assert.equal(result.settlementsFailed, true);
  assert.equal(result.groupsWithDetails[0].expenseCount, 1);
  assert.equal(result.groupsWithDetails[1].expenseCount, null);
  assert.equal(result.groupsWithDetails[1].settlements, null);
  assert.equal(result.partialWarnings.length, 2);
});

test("Dashboard explicitly labels all-time vs current-month scopes", () => {
  const dashboardSource = fs.readFileSync(
    path.join(frontendRoot, "src", "pages", "Dashboard.jsx"),
    "utf8"
  );
  for (const label of [
    "All-time spending",
    "All-time expenses",
    "All-time shared expenses",
    "All-time spending by category",
    "Current-month budget status",
    "Partial data warning:",
  ]) {
    assert.ok(dashboardSource.includes(label), `Expected label "${label}" in Dashboard.jsx`);
  }
});

test("budgetService resolves local month by default and preserves explicit month", async () => {
  const requests = [];
  const fakeClient = {
    async get(url, config) {
      requests.push({ url, params: config?.params });
      return { data: { status: "WITHIN_BUDGET" } };
    },
  };

  await getBudgetSummary(12, undefined, {
    now: new Date(2026, 11, 1, 0, 30, 0),
    client: fakeClient,
  });
  await getBudgetSummary(12, "2026-10", {
    now: new Date(2026, 11, 1, 0, 30, 0),
    client: fakeClient,
  });

  assert.deepEqual(requests, [
    { url: "/budgets/12/summary", params: { month: "2026-12" } },
    { url: "/budgets/12/summary", params: { month: "2026-10" } },
  ]);
});
