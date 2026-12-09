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
  categoryColor,
  formatCurrency,
  formatDate,
  getErrorMessage,
} from "../utils/format";

function Dashboard() {
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [expenses, setExpenses] = useState([]);
  const [budgetSummaries, setBudgetSummaries] = useState([]);
  const [groups, setGroups] = useState([]);
  const [sharedExpenses, setSharedExpenses] = useState([]);
  const [settlements, setSettlements] = useState([]);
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

    try {
      const [expenseRes, budgetRes, groupRes] = await Promise.all([
        getExpenses(),
        getBudgets(),
        getGroups(),
      ]);
      if (reqId !== coreReqIdRef.current) return;

      const expenseList = expenseRes.data || [];
      const budgetList = budgetRes.data || [];
      const groupList = groupRes.data || [];

      setExpenses(expenseList);
      setGroups(groupList);

      const [summaries, groupDetails] = await Promise.all([
        Promise.all(
          budgetList.map(async (budget) => {
            const summary = await getBudgetSummary(budget.id);
            return { id: budget.id, ...summary.data };
          })
        ),
        Promise.all(
          groupList.map(async (group) => {
            const [expenseResult, settlementResult] = await Promise.allSettled([
              getGroupExpenses(group.id),
              getGroupSettlements(group.id),
            ]);

            return {
              expenses:
                expenseResult.status === "fulfilled"
                  ? expenseResult.value.data || []
                  : [],
              settlements:
                settlementResult.status === "fulfilled"
                  ? settlementResult.value.data || []
                  : [],
            };
          })
        ),
      ]);
      if (reqId !== coreReqIdRef.current) return;

      setBudgetSummaries(summaries);
      setSharedExpenses(groupDetails.flatMap((item) => item.expenses));
      setSettlements(groupDetails.flatMap((item) => item.settlements));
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

  const totalSpending = useMemo(
    () => expenses.reduce((sum, item) => sum + Number(item.amount || 0), 0),
    [expenses]
  );

  const byCategory = useMemo(() => {
    const map = {};
    expenses.forEach((item) => {
      const key = item.category || "Uncategorized";
      map[key] = (map[key] || 0) + Number(item.amount || 0);
    });
    return Object.entries(map).sort((a, b) => b[1] - a[1]);
  }, [expenses]);

  const maxCategory = byCategory[0]?.[1] || 1;
  const recent = [...expenses]
    .sort((a, b) => String(b.date).localeCompare(String(a.date)))
    .slice(0, 5);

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

      <section className="grid grid-4">
        <article className="card stat">
          <div className="label">Total spending</div>
          <div className="value">{formatCurrency(totalSpending)}</div>
        </article>
        <article className="card stat">
          <div className="label">Expenses</div>
          <div className="value">{expenses.length}</div>
        </article>
        <article className="card stat">
          <div className="label">Groups</div>
          <div className="value">{groups.length}</div>
        </article>
        <article className="card stat">
          <div className="label">Shared expenses</div>
          <div className="value">{sharedExpenses.length}</div>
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
          <h3 className="section-title">Spending by category</h3>
          {byCategory.length === 0 ? (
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
                      width: `${(amount / maxCategory) * 100}%`,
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
          <h3 className="section-title">Budget status</h3>
          {budgetSummaries.length === 0 ? (
            <EmptyState
              title="No budgets"
              message="Create a budget to track category limits."
            />
          ) : (
            budgetSummaries.map((summary) => {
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
          {recent.length === 0 ? (
            <EmptyState title="No expenses" message="Your latest expenses will appear here." />
          ) : (
            recent.map((expense) => (
              <div key={expense.id} className="group-item">
                <div>
                  <strong>{expense.title}</strong>
                  <p className="muted">
                    {expense.category || "Uncategorized"} · {formatDate(expense.date)}
                  </p>
                </div>
                <strong>{formatCurrency(expense.amount)}</strong>
              </div>
            ))
          )}
        </article>

        <article className="card">
          <h3 className="section-title">Groups & settlements</h3>
          {groups.length === 0 ? (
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
            {settlements.length === 0 ? (
              <p className="muted">No settlements available from the backend yet.</p>
            ) : (
              settlements.slice(0, 5).map((item, index) => (
                <p key={`${item.fromUser}-${item.toUser}-${index}`}>
                  {item.fromUser} owes {item.toUser} {formatCurrency(item.amount)}
                </p>
              ))
            )}
          </div>
        </article>
      </section>
    </div>
  );
}

export default Dashboard;
