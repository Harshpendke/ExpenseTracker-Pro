import EmptyState from "../common/EmptyState";
import ErrorState from "../common/ErrorState";
import LoadingState from "../common/LoadingState";
import { categoryColor, formatCurrency } from "../../utils/format";

function severityBadgeClass(severity) {
  if (severity === "ALERT") return "badge-danger";
  if (severity === "WARNING") return "badge-warn";
  if (severity === "POSITIVE") return "badge-ok";
  return "badge-neutral";
}

function formatMonthLabel(monthValue) {
  if (!monthValue) return "This month";
  const [year, month] = String(monthValue).split("-").map(Number);
  if (!year || !month) return monthValue;
  const date = new Date(year, month - 1, 1);
  return date.toLocaleDateString("en-IN", { month: "long", year: "numeric" });
}

function formatSignedPercent(value) {
  const num = Number(value);
  if (!Number.isFinite(num)) return "0%";
  const normalized = Math.abs(num) < 0.005 ? 0 : num;
  const prefix = normalized > 0 ? "+" : "";
  return `${prefix}${normalized.toFixed(2).replace(/\.?0+$/, "")}%`;
}

function ComparisonSummary({ comparison }) {
  if (!comparison) {
    return <div className="value">—</div>;
  }

  if (!comparison.hasPreviousMonthData) {
    return (
      <>
        <div className="value" style={{ fontSize: 20 }}>
          Insufficient history
        </div>
        <p className="muted insights-subtext">
          Add two months of expenses for comparison
        </p>
      </>
    );
  }

  const changeAmount = Number(comparison.changeAmount || 0);
  const changePct = comparison.changePercent;
  const badgeClass =
    comparison.trend === "INCREASED"
      ? "badge-warn"
      : comparison.trend === "DECREASED"
        ? "badge-ok"
        : "badge-neutral";

  return (
    <>
      <div className="insights-inline-stat">
        <span className="value" style={{ fontSize: 24 }}>
          {(() => {
            const paise = Math.round(Number(changeAmount || 0) * 100);
            if (paise === 0) return formatCurrency(0);
            return `${paise > 0 ? "+" : "-"}${formatCurrency(Math.abs(paise) / 100)}`;
          })()}
        </span>
        {changePct != null && (
          <span className={`badge ${badgeClass}`}>
            {formatSignedPercent(changePct)}
          </span>
        )}
      </div>
      <p className="muted insights-subtext">
        vs {formatMonthLabel(comparison.previousMonth)} (
        {formatCurrency(comparison.previousMonthTotal)})
      </p>
    </>
  );
}

function SpendingInsightsSection({
  insights,
  loading,
  error,
  onRefresh,
  refreshing,
}) {
  return (
    <section className="card insights-shell" aria-label="AI Spending Insights">
      <div className="page-header">
        <div>
          <div className="insights-heading-row">
            <h3 className="section-title" style={{ marginBottom: 0 }}>
              AI Spending Insights
            </h3>
            {insights?.aiEnhanced ? (
              <span className="badge badge-ok">
                AI-powered · {insights.model || "Ollama"}
              </span>
            ) : insights?.fallbackUsed ? (
              <span className="badge badge-warn">Rule-based fallback</span>
            ) : (
              <span className="badge badge-neutral">Data-backed analysis</span>
            )}
          </div>
          <p className="muted">
            {insights?.month
              ? `Monthly analysis for ${formatMonthLabel(insights.month)} based on your recorded expenses and budgets.`
              : "Monthly spending analysis, trends, and saving opportunities from your recorded expenses."}
          </p>
        </div>

        {onRefresh && (
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={onRefresh}
            disabled={loading || refreshing}
          >
            {refreshing ? "Refreshing..." : "Refresh insights"}
          </button>
        )}
      </div>

      {loading ? (
        <LoadingState label="Analyzing your spending..." />
      ) : error ? (
        <ErrorState message={error} onRetry={onRefresh} />
      ) : !insights ? (
        <EmptyState
          title="Insights unavailable"
          message="Add personal expenses to generate monthly spending insights."
        />
      ) : (
        <>
          {insights.fallbackUsed && insights.fallbackReason && (
            <div className="insights-fallback-banner" role="status">
              <div>
                <strong>Using rule-based fallback analysis</strong>
                <p className="muted">{insights.fallbackReason}</p>
              </div>
              {onRefresh && (
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={onRefresh}
                  disabled={refreshing}
                >
                  {refreshing ? "Retrying..." : "Retry AI"}
                </button>
              )}
            </div>
          )}

          {insights.aiNarrative && (
            <div className="insights-ai-narrative">
              <div className="insights-rec-top">
                <strong>AI Spending Summary</strong>
                <span className="badge badge-ok">
                  Generated by {insights.model || "Ollama"}
                </span>
              </div>
              {insights.aiNarrative.summary && (
                <p>{insights.aiNarrative.summary}</p>
              )}
              <div className="grid grid-2" style={{ marginTop: 10 }}>
                {insights.aiNarrative.categoryExplanation && (
                  <div className="insights-ai-detail">
                    <span className="insights-ai-label">Category insights</span>
                    <p className="muted">
                      {insights.aiNarrative.categoryExplanation}
                    </p>
                  </div>
                )}
                {insights.aiNarrative.monthlyComparisonExplanation && (
                  <div className="insights-ai-detail">
                    <span className="insights-ai-label">
                      Monthly comparison
                    </span>
                    <p className="muted">
                      {insights.aiNarrative.monthlyComparisonExplanation}
                    </p>
                  </div>
                )}
              </div>
              {Array.isArray(insights.aiNarrative.actionPlan) &&
                insights.aiNarrative.actionPlan.length > 0 && (
                  <div className="insights-ai-actions">
                    <span className="insights-ai-label">
                      AI saving &amp; budget suggestions
                    </span>
                    <ul>
                      {insights.aiNarrative.actionPlan.map((step, idx) => (
                        <li key={idx}>{step}</li>
                      ))}
                    </ul>
                  </div>
                )}
            </div>
          )}

          <div className="grid grid-4" style={{ marginTop: 16 }}>
            <div className="insights-metric">
              <div className="label">Total monthly spending</div>
              <div className="value">
                {formatCurrency(insights.totalMonthlySpending)}
              </div>
              <p className="muted insights-subtext">
                {insights.currentMonthExpenseCount || 0} expense
                {insights.currentMonthExpenseCount === 1 ? "" : "s"} in{" "}
                {formatMonthLabel(insights.month)}
              </p>
            </div>

            <div className="insights-metric">
              <div className="label">Highest-spending category</div>
              {insights.highestCategory ? (
                <>
                  <div className="value" style={{ fontSize: 22 }}>
                    {insights.highestCategory.category}
                  </div>
                  <p className="muted insights-subtext">
                    {formatCurrency(insights.highestCategory.amount)} (
                    {insights.highestCategory.percentageOfTotal}% of total)
                  </p>
                </>
              ) : (
                <>
                  <div className="value" style={{ fontSize: 20 }}>
                    No spending yet
                  </div>
                  <p className="muted insights-subtext">
                    No category expenses this month
                  </p>
                </>
              )}
            </div>

            <div className="insights-metric">
              <div className="label">Monthly spending comparison</div>
              <ComparisonSummary comparison={insights.monthlyComparison} />
            </div>

            <div className="insights-metric">
              <div className="label">Potential savings</div>
              <div className="value" style={{ color: "var(--brand)" }}>
                {formatCurrency(insights.potentialMonthlySavings)}
              </div>
              <p className="muted insights-subtext">
                {insights.savingsOpportunities?.length
                  ? `${insights.savingsOpportunities.length} saving opportunit${insights.savingsOpportunities.length === 1 ? "y" : "ies"}`
                  : "No overspending flags"}
              </p>
            </div>
          </div>

          <div className="grid grid-2" style={{ marginTop: 18 }}>
            <div className="insights-panel">
              <h4 className="insights-panel-title">Category-wise analysis</h4>
              {!insights.categoryAnalysis ||
              insights.categoryAnalysis.length === 0 ? (
                <EmptyState
                  title="No category spending this month"
                  message="Add personal expenses for the current month to view category percentages and month-over-month shifts."
                />
              ) : (
                <div className="insights-list">
                  {insights.categoryAnalysis.map((item) => (
                    <div key={item.category} className="insights-category-row">
                      <div className="insights-category-top">
                        <div className="insights-category-name">
                          <strong>{item.category}</strong>
                          {item.unusualIncrease && (
                            <span className="badge badge-warn">
                              Unusual increase
                            </span>
                          )}
                          {item.budgetUsedPercent != null && (
                            <span
                              className={`badge ${
                                Number(item.budgetUsedPercent) >= 100
                                  ? "badge-danger"
                                  : Number(item.budgetUsedPercent) >= 80
                                    ? "badge-warn"
                                    : "badge-ok"
                              }`}
                            >
                              {item.budgetUsedPercent}% of budget
                            </span>
                          )}
                        </div>
                        <strong>
                          {formatCurrency(item.currentMonthAmount)} (
                          {item.percentageOfTotal}%)
                        </strong>
                      </div>

                      <div className="chart-bar">
                        <span
                          style={{
                            width: `${Math.min(
                              Number(item.percentageOfTotal || 0),
                              100
                            )}%`,
                            background: categoryColor(item.category),
                          }}
                        />
                      </div>

                      <div className="insights-category-meta muted">
                        <span>
                          {item.expenseCount} expense
                          {item.expenseCount === 1 ? "" : "s"}
                        </span>
                        <span>
                          {item.changePercent != null
                            ? `${formatSignedPercent(item.changePercent)} vs last month (${formatCurrency(item.previousMonthAmount)})`
                            : "No spending last month"}
                        </span>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>

            <div className="insights-panel">
              <h4 className="insights-panel-title">
                Personalized recommendations
              </h4>
              {!insights.recommendations ||
              insights.recommendations.length === 0 ? (
                <EmptyState
                  title="No recommendations yet"
                  message="Recommendations appear as your monthly expenses accumulate."
                />
              ) : (
                <div className="insights-list">
                  {insights.recommendations.map((rec, index) => (
                    <div
                      key={`${rec.type}-${rec.category || "all"}-${index}`}
                      className="insights-rec-item"
                    >
                      <div className="insights-rec-top">
                        <span
                          className={`badge ${severityBadgeClass(rec.severity)}`}
                        >
                          {rec.severity}
                        </span>
                        {Number(rec.potentialMonthlySavings) > 0 && (
                          <span className="insights-saving-tag">
                            Save {formatCurrency(rec.potentialMonthlySavings)}/mo
                          </span>
                        )}
                      </div>
                      <strong>{rec.title}</strong>
                      <p className="muted">{rec.message}</p>
                    </div>
                  ))}
                </div>
              )}

              {insights.savingsOpportunities &&
                insights.savingsOpportunities.length > 0 && (
                  <div className="insights-savings-box">
                    <h4 className="insights-panel-title">
                      Potential savings opportunities
                    </h4>
                    <div className="insights-list">
                      {insights.savingsOpportunities.map((item, index) => (
                        <div
                          key={`${item.category || "opp"}-${index}`}
                          className="insights-saving-row"
                        >
                          <div>
                            <strong>{item.title}</strong>
                            <p className="muted">{item.message}</p>
                          </div>
                          <span className="badge badge-ok">
                            +{formatCurrency(item.potentialMonthlySavings)}
                          </span>
                        </div>
                      ))}
                    </div>
                  </div>
                )}
            </div>
          </div>
        </>
      )}
    </section>
  );
}

export default SpendingInsightsSection;
