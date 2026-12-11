import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Link } from "react-router-dom";
import EmptyState from "../components/common/EmptyState";
import ErrorState from "../components/common/ErrorState";
import LoadingState from "../components/common/LoadingState";
import FinanceAssistantCard from "../components/dashboard/FinanceAssistantCard";
import SpendingInsightsSection from "../components/dashboard/SpendingInsightsSection";
import { getBudgets, getBudgetSummary } from "../services/budgetService";
import { getExpenses } from "../services/expenseService";
import { getGroupExpenses, getGroups, getGroupSettlements } from "../services/groupService";
import {
  getSpendingInsights,
  invalidateSpendingInsightsCache,
} from "../services/insightsService";
import {
  aggregateExpensesByCategory,
  categoryColor,
  computeDashboardPartialLoad,
  formatCurrency,
  formatDate,
  getErrorMessage,
  normalizeCategoryDisplay,
  sortRecentExpenses,
  sumExpensesAmount,
  toPaise,
} from "../utils/format";

function Dashboard() {
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [expenses, setExpenses] = useState([]);
  const [budgetSummaries, setBudgetSummaries] = useState([]);
  const [groups, setGroups] = useState([]);
  const [sharedExpenses, setSharedExpenses] = useState([]);
  const [settlements, setSettlements] = useState([]);
  const [expensesFailed, setExpensesFailed] = useState(false);
  const [budgetsFailed, setBudgetsFailed] = useState(false);
  const [groupsFailed, setGroupsFailed] = useState(false);
  const [sharedExpensesFailed, setSharedExpensesFailed] = useState(false);
  const [settlementsFailed, setSettlementsFailed] = useState(false);
  const [partialWarnings, setPartialWarnings] = useState([]);
  const [insights, setInsights] = useState(null);
  const [insightsLoading, setInsightsLoading] = useState(true);
  const [insightsError, setInsightsError] = useState("");
  const [refreshingInsights, setRefreshingInsights] = useState(false);
  const insightsReqIdRef = useRef(0);
  const coreReqIdRef = useRef(0);

  const loadInsights = useCallback(async ({ silent = false, forceRefresh = false } = {}) => {
    const reqId = ++insightsReqIdRef.current;
    if (silent) {
      setRefreshingInsights(true);
    } else {
      setInsightsLoading(true);
    }
    setInsightsError("");
    try {
      const response = await getSpendingInsights(undefined, { refresh: forceRefresh });
      if (reqId !== insightsReqIdRef.current) return;
      setInsights(response.data || null);
    } catch (err) {
      if (reqId !== insightsReqIdRef.current) return;
      setInsightsError(getErrorMessage(err, "Failed to load spending insights"));
    } finally {
      if (reqId === insightsReqIdRef.current) {
        setInsightsLoading(false);
        setRefreshingInsights(false);
      }
    }
  }, []);

  const loadCore = useCallback(async () => {
    const reqId = ++coreReqIdRef.current;
    setLoading(true);
    setError("");
    setPartialWarnings([]);
    setExpensesFailed(false);
    setBudgetsFailed(false);
    setGroupsFailed(false);
    setSharedExpensesFailed(false);
    setSettlementsFailed(false);

    try {
      const [expenseRes, budgetRes, groupRes] = await Promise.allSettled([
        getExpenses(),
        getBudgets(),
        getGroups(),
      ]);
      if (reqId !== coreReqIdRef.current) return;

      const nextExpensesFailed = expenseRes.status === "rejected";
      const nextBudgetsFailed = budgetRes.status === "rejected";
      const nextGroupsFailed = groupRes.status === "rejected";

      if (nextExpensesFailed && nextBudgetsFailed && nextGroupsFailed) {
        throw expenseRes.reason;
      }

      const expenseList =
        expenseRes.status === "fulfilled" ? expenseRes.value.data || [] : [];
      const budgetList =
        budgetRes.status === "fulfilled" ? budgetRes.value.data || [] : [];
      const groupList =
        groupRes.status === "fulfilled" ? groupRes.value.data || [] : [];

      setExpenses(expenseList);
      setGroups(groupList);
      setExpensesFailed(nextExpensesFailed);
      setBudgetsFailed(nextBudgetsFailed);
      setGroupsFailed(nextGroupsFailed);

      const [budgetSummaryResults, groupExpenseResults, settlementResults] =
        await Promise.all([
          Promise.allSettled(budgetList.map((budget) => getBudgetSummary(budget.id))),
          Promise.allSettled(groupList.map((group) => getGroupExpenses(group.id))),
          Promise.allSettled(groupList.map((group) => getGroupSettlements(group.id))),
        ]);
      if (reqId !== coreReqIdRef.current) return;

      const partial = computeDashboardPartialLoad({
        expensesFailed: nextExpensesFailed,
        budgets: budgetList,
        budgetSummaryResults,
        budgetsFailed: nextBudgetsFailed,
        groups: groupList,
        groupExpenseResults,
        settlementResults,
        groupsFailed: nextGroupsFailed,
      });

      setBudgetSummaries(partial.budgetSummaries);
      setSharedExpenses(partial.groupsWithDetails.flatMap((item) => item.expenses));
      setSettlements(
        partial.groupsWithDetails.flatMap((item) => item.settlements || [])
      );
      setSharedExpensesFailed(partial.sharedExpensesFailed);
      setSettlementsFailed(partial.settlementsFailed);
      setPartialWarnings(partial.partialWarnings);
    } catch (err) {
      if (reqId !== coreReqIdRef.current) return;
      setError(getErrorMessage(err, "Failed to load dashboard"));
    } finally {
      if (reqId === coreReqIdRef.current) {
        setLoading(false);
      }
    }
  }, []);

  useEffect(() => {
    loadCore();
    loadInsights();
  }, [loadCore, loadInsights]);

  useEffect(() => {
    const handleFinancialChange = () => {
      invalidateSpendingInsightsCache();
      loadInsights({ silent: true, forceRefresh: true });
    };
    window.addEventListener("et:financial-data-changed", handleFinancialChange);
    return () =>
      window.removeEventListener("et:financial-data-changed", handleFinancialChange);
  }, [loadInsights]);

  const totalSpending = useMemo(() => sumExpensesAmount(expenses), [expenses]);

  const byCategory = useMemo(
    () => aggregateExpensesByCategory(expenses),
    [expenses]
  );

  const maxCategoryPaise = Math.max(toPaise(byCategory[0]?.[1] || 0), 1);
  const recent = useMemo(() => sortRecentExpenses(expenses, 5), [expenses]);

  if (loading) {
    return (
      <div className="page">
        <LoadingState label="Loading dashboard..." />
      </div>
    );
  }

  if (error) {
    return (
      <div className="page">
        <ErrorState message={error} onRetry={loadCore} />
      </div>
    );
  }

  return (
    <div className="page">
      <div className="page-header">
        <div>
          <h2>Dashboard</h2>
          <p>Live data from your ExpenseTracker-Pro backend.</p>
        </div>
      </div>

      {partialWarnings.length > 0 && (
        <div
          className="alert"
          role="status"
          style={{
            background: "var(--warning-soft)",
            color: "var(--warning)",
            borderColor: "var(--warning)",
            marginBottom: 16,
          }}
        >
          <strong>Partial data warning:</strong> {partialWarnings.join(" ")}
        </div>
      )}

      <section className="grid grid-4">
        <article className="card stat">
          <div className="label">All-time spending</div>
          <div className="value">
            {expensesFailed ? "—" : formatCurrency(totalSpending)}
          </div>
        </article>
        <article className="card stat">
          <div className="label">All-time expenses</div>
          <div className="value">{expensesFailed ? "—" : expenses.length}</div>
        </article>
        <article className="card stat">
          <div className="label">Groups</div>
          <div className="value">{groupsFailed ? "—" : groups.length}</div>
        </article>
        <article className="card stat">
          <div className="label">All-time shared expenses</div>
          <div className="value">
            {groupsFailed || sharedExpensesFailed ? "—" : sharedExpenses.length}
          </div>
        </article>
      </section>

      <SpendingInsightsSection
        insights={insights}
        loading={insightsLoading}
        error={insightsError}
        refreshing={refreshingInsights}
        onRefresh={() => loadInsights({ silent: Boolean(insights), forceRefresh: true })}
      />

      <FinanceAssistantCard />

      <section className="grid grid-2">
        <article className="card">
          <h3 className="section-title">All-time spending by category</h3>
          {expensesFailed ? (
            <p className="muted">All-time category spending could not be loaded.</p>
          ) : byCategory.length === 0 ? (
            <EmptyState
              title="No spending yet"
              message="Add expenses to see category totals."
            />
          ) : (
            byCategory.map(([category, amount]) => (
              <div key={category} className="chart-row">
                <div style={{ width: 110 }}>{category}</div>
                <div className="chart-bar">
                  <span
                    style={{
                      width: `${Math.min(100, (toPaise(amount) / maxCategoryPaise) * 100)}%`,
                      background: categoryColor(category),
                    }}
                  />
                </div>
                <strong>{formatCurrency(amount)}</strong>
              </div>
            ))
          )}
        </article>

        <article className="card">
          <h3 className="section-title">Current-month budget status</h3>
          {budgetsFailed ? (
            <p className="muted">Current-month budgets could not be loaded.</p>
          ) : budgetSummaries.length === 0 ? (
            <EmptyState
              title="No budgets"
              message="Create a budget to track category limits."
            />
          ) : (
            budgetSummaries.map((summary) => {
              if (summary.failed) {
                return (
                  <div key={summary.id} style={{ marginBottom: 16 }}>
                    <div style={{ display: "flex", justifyContent: "space-between" }}>
                      <strong>{summary.category}</strong>
                      <span className="badge badge-warn">UNAVAILABLE</span>
                    </div>
                    <p className="muted" style={{ marginTop: 6 }}>
                      Current-month summary unavailable.
                    </p>
                  </div>
                );
              }
              const pct = Math.min(Number(summary.percentageUsed || 0), 100);
              const tone =
                summary.status === "EXCEEDED"
                  ? "var(--danger)"
                  : summary.status === "WARNING"
                    ? "var(--warning)"
                    : "var(--ok)";
              return (
                <div key={summary.id} style={{ marginBottom: 16 }}>
                  <div style={{ display: "flex", justifyContent: "space-between" }}>
                    <strong>{summary.category}</strong>
                    <span
                      className={`badge ${
                        summary.status === "EXCEEDED"
                          ? "badge-danger"
                          : summary.status === "WARNING"
                            ? "badge-warn"
                            : "badge-ok"
                      }`}
                    >
                      {summary.status}
                    </span>
                  </div>
                  <div className="progress" style={{ margin: "8px 0" }}>
                    <span style={{ width: `${pct}%`, background: tone }} />
                  </div>
                  <p className="muted">
                    {formatCurrency(summary.spent)} of {formatCurrency(summary.budget)}
                  </p>
                </div>
              );
            })
          )}
        </article>
      </section>

      <section className="grid grid-2">
        <article className="card">
          <div className="page-header">
            <h3 className="section-title">Recent expenses</h3>
            <Link to="/expenses" className="muted">
              View all
            </Link>
          </div>
          {expensesFailed ? (
            <p className="muted">Recent expenses could not be loaded.</p>
          ) : recent.length === 0 ? (
            <EmptyState title="No expenses" message="Your latest expenses will appear here." />
          ) : (
            recent.map((expense) => (
              <div key={expense.id} className="group-item">
                <div>
                  <strong>{expense.title}</strong>
                  <p className="muted">
                    {normalizeCategoryDisplay(expense.category)} · {formatDate(expense.date)}
                  </p>
                </div>
                <strong>{formatCurrency(expense.amount)}</strong>
              </div>
            ))
          )}
        </article>

        <article className="card">
          <h3 className="section-title">Groups & settlements</h3>
          {groupsFailed ? (
            <p className="muted">Shared groups could not be loaded.</p>
          ) : groups.length === 0 ? (
            <EmptyState title="No groups" message="Create a group to split shared costs." />
          ) : (
            groups.slice(0, 4).map((group) => (
              <div key={group.id} className="group-item">
                <div>
                  <strong>{group.name}</strong>
                  <p className="muted">Created by {group.createdByName}</p>
                </div>
                <Link to={`/groups/${group.id}`}>Open</Link>
              </div>
            ))
          )}
          <div style={{ marginTop: 18 }}>
            <h4 style={{ marginBottom: 8 }}>Settlement snapshot</h4>
            {groupsFailed || (settlementsFailed && settlements.length === 0) ? (
              <p className="muted">Settlement snapshot could not be loaded.</p>
            ) : settlements.length === 0 ? (
              <p className="muted">No settlements available from the backend yet.</p>
            ) : (
              <>
                {settlements.slice(0, 5).map((item, index) => (
                  <p key={`${item.fromUser}-${item.toUser}-${index}`}>
                    {item.fromUser} owes {item.toUser} {formatCurrency(item.amount)}
                  </p>
                ))}
                {settlementsFailed && (
                  <p className="muted">
                    Some group settlements could not be loaded.
                  </p>
                )}
              </>
            )}
          </div>
        </article>
      </section>
    </div>
  );
}

export default Dashboard;
