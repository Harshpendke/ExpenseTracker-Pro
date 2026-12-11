import { useEffect, useMemo, useState } from "react";
import ConfirmDialog from "../components/common/ConfirmDialog";
import EmptyState from "../components/common/EmptyState";
import ErrorState from "../components/common/ErrorState";
import LoadingState from "../components/common/LoadingState";
import Modal from "../components/common/Modal";
import { useNotifications } from "../context/NotificationContext";
import {
  createExpense,
  deleteExpense,
  getExpenses,
  updateExpense,
} from "../services/expenseService";
import {
  formatCurrency,
  formatDate,
  getErrorMessage,
  normalizeCategoryDisplay,
  normalizeCategoryKey,
} from "../utils/format";

const emptyForm = {
  title: "",
  amount: "",
  category: "",
  description: "",
  date: "",
};

function Expenses() {
  const { refreshNotifications } = useNotifications();
  const [expenses, setExpenses] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [search, setSearch] = useState("");
  const [category, setCategory] = useState("all");
  const [form, setForm] = useState(emptyForm);
  const [editing, setEditing] = useState(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState("");
  const [pendingDelete, setPendingDelete] = useState(null);
  const [deleting, setDeleting] = useState(false);

  const load = async () => {
    setLoading(true);
    setError("");
    try {
      const response = await getExpenses();
      setExpenses(response.data || []);
    } catch (err) {
      setError(getErrorMessage(err, "Failed to load expenses"));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, []);

  const categories = useMemo(() => {
    const map = new Map();
    expenses.forEach((item) => {
      const display = normalizeCategoryDisplay(item?.category);
      const key = display.toLowerCase();
      const existing = map.get(key);
      if (!existing) {
        map.set(key, display);
      } else if (
        existing === existing.toLowerCase() &&
        display !== display.toLowerCase()
      ) {
        map.set(key, display);
      }
    });
    return Array.from(map.entries())
      .map(([key, label]) => ({ key, label }))
      .sort((a, b) => a.label.localeCompare(b.label));
  }, [expenses]);

  const filtered = useMemo(() => {
    const term = search.trim().toLowerCase();
    return expenses.filter((item) => {
      const normalizedKey = normalizeCategoryKey(item?.category);
      const matchesCategory =
        category === "all" || normalizedKey === category;
      const normalizedDisplay = normalizeCategoryDisplay(item?.category);
      const haystack = `${item.title} ${item.description || ""} ${normalizedDisplay}`.toLowerCase();
      const matchesSearch = !term || haystack.includes(term);
      return matchesCategory && matchesSearch;
    });
  }, [expenses, search, category]);

  const openCreate = () => {
    setEditing(null);
    setForm(emptyForm);
    setFormError("");
    setModalOpen(true);
  };

  const openEdit = (expense) => {
    setEditing(expense);
    setForm({
      title: expense.title || "",
      amount: expense.amount ?? "",
      category: expense.category || "",
      description: expense.description || "",
      date: expense.date || "",
    });
    setFormError("");
    setModalOpen(true);
  };

  const handleSave = async (event) => {
    event.preventDefault();
    setSaving(true);
    setFormError("");

    const payload = {
      title: form.title,
      amount: Number(form.amount),
      category: form.category || null,
      description: form.description || null,
      date: form.date,
    };

    try {
      if (editing) {
        await updateExpense(editing.id, payload);
      } else {
        await createExpense(payload);
      }
      setModalOpen(false);
      await load();
      await refreshNotifications();
      window.dispatchEvent(new CustomEvent("et:financial-data-changed"));
    } catch (err) {
      setFormError(getErrorMessage(err, "Unable to save expense"));
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async () => {
    setDeleting(true);
    try {
      await deleteExpense(pendingDelete.id);
      setPendingDelete(null);
      await load();
      await refreshNotifications();
      window.dispatchEvent(new CustomEvent("et:financial-data-changed"));
    } catch (err) {
      setError(getErrorMessage(err, "Unable to delete expense"));
      setPendingDelete(null);
    } finally {
      setDeleting(false);
    }
  };

  return (
    <div className="page">
      <div className="page-header">
        <div>
          <h2>Expenses</h2>
          <p>Search, filter, and manage your personal expenses.</p>
        </div>
        <button type="button" className="btn btn-primary" onClick={openCreate}>
          Add expense
        </button>
      </div>

      <div className="toolbar">
        <input
          className="input"
          style={{ maxWidth: 280 }}
          placeholder="Search title, category, description"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
        />
        <select
          className="select"
          style={{ maxWidth: 200 }}
          value={category}
          onChange={(e) => setCategory(e.target.value)}
        >
          <option value="all">All categories</option>
          {categories.map((item) => (
            <option key={item.key} value={item.key}>
              {item.label}
            </option>
          ))}
        </select>
      </div>

      <div className="card">
        {loading ? (
          <LoadingState label="Loading expenses..." />
        ) : error ? (
          <ErrorState message={error} onRetry={load} />
        ) : filtered.length === 0 ? (
          <EmptyState
            title="No expenses found"
            message="Try a different search, or add your first expense."
          />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Title</th>
                  <th>Amount</th>
                  <th>Category</th>
                  <th>Description</th>
                  <th>Date</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {filtered.map((expense) => (
                  <tr key={expense.id}>
                    <td>{expense.title}</td>
                    <td>{formatCurrency(expense.amount)}</td>
                    <td>{normalizeCategoryDisplay(expense.category)}</td>
                    <td>{expense.description || "—"}</td>
                    <td>{formatDate(expense.date)}</td>
                    <td>
                      <div className="row-actions">
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          onClick={() => openEdit(expense)}
                        >
                          Edit
                        </button>
                        <button
                          type="button"
                          className="btn btn-danger btn-sm"
                          onClick={() => setPendingDelete(expense)}
                        >
                          Delete
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {modalOpen && (
        <Modal
          title={editing ? "Edit expense" : "Add expense"}
          onClose={() => setModalOpen(false)}
        >
          {formError && <p className="alert alert-error">{formError}</p>}
          <form onSubmit={handleSave} className="form-grid">
            <div className="field">
              <label htmlFor="title">Title</label>
              <input
                id="title"
                className="input"
                value={form.title}
                onChange={(e) => setForm({ ...form, title: e.target.value })}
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
            <div className="field">
              <label htmlFor="category">Category</label>
              <input
                id="category"
                className="input"
                value={form.category}
                onChange={(e) => setForm({ ...form, category: e.target.value })}
              />
            </div>
            <div className="field">
              <label htmlFor="description">Description</label>
              <textarea
                id="description"
                className="textarea"
                rows="3"
                value={form.description}
                onChange={(e) =>
                  setForm({ ...form, description: e.target.value })
                }
              />
            </div>
            <div className="field">
              <label htmlFor="date">Date</label>
              <input
                id="date"
                className="input"
                type="date"
                value={form.date}
                onChange={(e) => setForm({ ...form, date: e.target.value })}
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
          title="Delete expense"
          message={`Delete “${pendingDelete.title}”? This cannot be undone.`}
          loading={deleting}
          onCancel={() => setPendingDelete(null)}
          onConfirm={handleDelete}
        />
      )}
    </div>
  );
}

export default Expenses;
