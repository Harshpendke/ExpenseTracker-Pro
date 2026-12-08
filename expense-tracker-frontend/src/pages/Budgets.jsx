import { useEffect, useState } from "react";
import ConfirmDialog from "../components/common/ConfirmDialog";
import EmptyState from "../components/common/EmptyState";
import ErrorState from "../components/common/ErrorState";
import LoadingState from "../components/common/LoadingState";
import Modal from "../components/common/Modal";
import { useNotifications } from "../context/NotificationContext";
import {
  createBudget,
  deleteBudget,
  getBudgets,
  getBudgetSummary,
  updateBudget,
} from "../services/budgetService";
import { formatCurrency, getErrorMessage } from "../utils/format";

function statusClass(status) {
  if (status === "EXCEEDED") return "badge-danger";
  if (status === "WARNING") return "badge-warn";
  return "badge-ok";
}

function Budgets() {
  const { refreshNotifications } = useNotifications();
  const [budgets, setBudgets] = useState([]);
  const [summaries, setSummaries] = useState({});
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState(null);
  const [form, setForm] = useState({ category: "", amount: "" });
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);
  const [pendingDelete, setPendingDelete] = useState(null);
  const [deleting, setDeleting] = useState(false);

  const load = async () => {
    setLoading(true);
    setError("");
    try {
      const response = await getBudgets();
      const list = response.data || [];
      setBudgets(list);

      const nextSummaries = {};
      await Promise.all(
        list.map(async (budget) => {
          const summary = await getBudgetSummary(budget.id);
          nextSummaries[budget.id] = summary.data;
        })
      );
      setSummaries(nextSummaries);
    } catch (err) {
      setError(getErrorMessage(err, "Failed to load budgets"));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, []);

  const openCreate = () => {
    setEditing(null);
    setForm({ category: "", amount: "" });
    setFormError("");
    setModalOpen(true);
  };

  const openEdit = (budget) => {
    setEditing(budget);
    setForm({
      category: budget.category || "",
      amount: budget.amount ?? "",
    });
    setFormError("");
    setModalOpen(true);
  };

  const handleSave = async (event) => {
    event.preventDefault();
    setSaving(true);
    setFormError("");
    const payload = {
      category: form.category,
      amount: Number(form.amount),
    };

    try {
      if (editing) {
        await updateBudget(editing.id, payload);
      } else {
        await createBudget(payload);
      }
      setModalOpen(false);
      await load();
      await refreshNotifications();
      window.dispatchEvent(new CustomEvent("et:financial-data-changed"));
    } catch (err) {
      setFormError(getErrorMessage(err, "Unable to save budget"));
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async () => {
    setDeleting(true);
    try {
      await deleteBudget(pendingDelete.id);
      setPendingDelete(null);
      await load();
      window.dispatchEvent(new CustomEvent("et:financial-data-changed"));
    } catch (err) {
      setError(getErrorMessage(err, "Unable to delete budget"));
      setPendingDelete(null);
    } finally {
      setDeleting(false);
    }
  };

  return (
    <div className="page">
      <div className="page-header">
        <div>
          <h2>Budgets</h2>
          <p>Track category limits, remaining amount, and usage status.</p>
        </div>
        <button type="button" className="btn btn-primary" onClick={openCreate}>
          Add budget
        </button>
      </div>

      {loading ? (
        <LoadingState label="Loading budgets..." />
      ) : error ? (
        <ErrorState message={error} onRetry={load} />
      ) : budgets.length === 0 ? (
        <div className="card">
          <EmptyState
            title="No budgets yet"
            message="Create a budget for a spending category."
          />
        </div>
      ) : (
        <section className="grid grid-3">
          {budgets.map((budget) => {
            const summary = summaries[budget.id];
            const barPct = Math.min(Number(summary?.percentageUsed || 0), 100);
            const tone =
              summary?.status === "EXCEEDED"
                ? "var(--danger)"
                : summary?.status === "WARNING"
                  ? "var(--warning)"
                  : "var(--ok)";

            return (
              <article key={budget.id} className="card">
                <div className="page-header">
                  <div>
                    <h3>{budget.category}</h3>
                    <p className="muted">Limit {formatCurrency(budget.amount)}</p>
                  </div>
                  {summary?.status && (
                    <span className={`badge ${statusClass(summary.status)}`}>
                      {summary.status}
                    </span>
                  )}
                </div>

                {summary ? (
                  <>
                    <div className="progress" style={{ margin: "16px 0 10px" }}>
                      <span style={{ width: `${barPct}%`, background: tone }} />
                    </div>
                    <p>
                      Spent {formatCurrency(summary.spent)} · Remaining{" "}
                      {formatCurrency(summary.remaining)}
                    </p>
                    <p className="muted">{summary.percentageUsed}% used</p>
                  </>
                ) : (
                  <p className="muted">Summary unavailable.</p>
                )}

                <div className="row-actions" style={{ marginTop: 16 }}>
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={() => openEdit(budget)}
                  >
                    Edit
                  </button>
                  <button
                    type="button"
                    className="btn btn-danger btn-sm"
                    onClick={() => setPendingDelete(budget)}
                  >
                    Delete
                  </button>
                </div>
              </article>
            );
          })}
        </section>
      )}

      {modalOpen && (
        <Modal
          title={editing ? "Edit budget" : "Add budget"}
          onClose={() => setModalOpen(false)}
        >
          {formError && <p className="alert alert-error">{formError}</p>}
          <form onSubmit={handleSave} className="form-grid">
            <div className="field">
              <label htmlFor="category">Category</label>
              <input
                id="category"
                className="input"
                value={form.category}
                onChange={(e) => setForm({ ...form, category: e.target.value })}
                required
              />
            </div>
            <div className="field">
              <label htmlFor="amount">Amount</label>
              <input
                id="amount"
                className="input"
                type="number"
                min="0.01"
                step="0.01"
                value={form.amount}
                onChange={(e) => setForm({ ...form, amount: e.target.value })}
                required
              />
            </div>
            <div className="form-actions">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setModalOpen(false)}
              >
                Cancel
              </button>
              <button type="submit" className="btn btn-primary" disabled={saving}>
                {saving ? "Saving..." : "Save"}
              </button>
            </div>
          </form>
        </Modal>
      )}

      {pendingDelete && (
        <ConfirmDialog
          title="Delete budget"
          message={`Delete the ${pendingDelete.category} budget?`}
          loading={deleting}
          onCancel={() => setPendingDelete(null)}
          onConfirm={handleDelete}
        />
      )}
    </div>
  );
}

export default Budgets;
