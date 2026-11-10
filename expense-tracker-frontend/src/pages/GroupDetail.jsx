import { useCallback, useEffect, useMemo, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import ConfirmDialog from "../components/common/ConfirmDialog";
import EmptyState from "../components/common/EmptyState";
import ErrorState from "../components/common/ErrorState";
import LoadingState from "../components/common/LoadingState";
import Modal from "../components/common/Modal";
import {
  addExpenseSplit,
  addGroupMember,
  createGroupExpense,
  deleteExpenseSplit,
  deleteGroupExpense,
  getExpenseSplits,
  getGroupById,
  getGroupExpenses,
  getGroupMembers,
  getGroupSettlements,
  removeGroupMember,
} from "../services/groupService";
import {
  formatCurrency,
  formatDate,
  formatDateTime,
  getErrorMessage,
  splitPersonName,
} from "../utils/format";

const emptyExpense = {
  title: "",
  amount: "",
  category: "",
  description: "",
  date: "",
};

function GroupDetail() {
  const { id } = useParams();
  const groupId = Number(id);
  const { user } = useAuth();
  const navigate = useNavigate();

  const [group, setGroup] = useState(null);

  const isCreator =
    Number(user?.id) === Number(group?.createdById);

  useEffect(() => {
    console.log("Logged-in User:", user);
    console.log("Group Details:", group);
  }, [user, group]);

  const [members, setMembers] = useState([]);
  const [expenses, setExpenses] = useState([]);
  const [splitsByExpense, setSplitsByExpense] = useState({});
  const [settlements, setSettlements] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const [memberEmail, setMemberEmail] = useState("");
  const [memberError, setMemberError] = useState("");
  const [addingMember, setAddingMember] = useState(false);
  const [pendingMember, setPendingMember] = useState(null);
  const [pendingLeave, setPendingLeave] = useState(false);

  const [expenseModal, setExpenseModal] = useState(false);
  const [expenseForm, setExpenseForm] = useState(emptyExpense);
  const [expenseError, setExpenseError] = useState("");
  const [savingExpense, setSavingExpense] = useState(false);
  const [pendingExpense, setPendingExpense] = useState(null);

  const [splitExpense, setSplitExpense] = useState(null);
  const [splitUserId, setSplitUserId] = useState("");
  const [shareAmount, setShareAmount] = useState("");
  const [splitError, setSplitError] = useState("");
  const [savingSplit, setSavingSplit] = useState(false);
  const [pendingSplit, setPendingSplit] = useState(null);

  const [working, setWorking] = useState(false);

  const peopleOptions = useMemo(() => {
    const options = [];

    if (group?.createdById) {
      options.push({
        id: group.createdById,
        name: `${group.createdByName || "Creator"} (creator)`,
      });
    }

    members.forEach((member) => {
      if (!options.some((option) => option.id === member.userId)) {
        options.push({
          id: member.userId,
          name: `${member.userName || `User #${member.userId}`}`,
        });
      }
    });

    return options;
  }, [group, members]);

  const load = useCallback(async () => {
    setLoading(true);
    setError("");

    try {
      const [groupRes, memberRes, expenseRes, settlementRes] =
        await Promise.all([
          getGroupById(groupId),
          getGroupMembers(groupId),
          getGroupExpenses(groupId),
          getGroupSettlements(groupId),
        ]);

      const groupData = groupRes.data;
      const expenseList = expenseRes.data || [];

      setGroup(groupData);
      setMembers(memberRes.data || []);
      setExpenses(expenseList);
      setSettlements(settlementRes.data || []);

      const splitEntries = await Promise.all(
        expenseList.map(async (expense) => {
          const splits = await getExpenseSplits(groupId, expense.id);
          return [expense.id, splits.data || []];
        })
      );

      setSplitsByExpense(Object.fromEntries(splitEntries));
    } catch (err) {
      setError(getErrorMessage(err, "Failed to load group"));
    } finally {
      setLoading(false);
    }
  }, [groupId]);

  useEffect(() => {
    load();
  }, [load]);

  const handleAddMember = async (event) => {
    event.preventDefault();
    setAddingMember(true);
    setMemberError("");

    try {
      await addGroupMember(groupId, memberEmail);
      setMemberEmail("");
      await load();
    } catch (err) {
      setMemberError(getErrorMessage(err, "Unable to add member"));
    } finally {
      setAddingMember(false);
    }
  };

  const handleRemoveMember = async () => {
    setWorking(true);

    try {
      await removeGroupMember(groupId, pendingMember.userId);
      setPendingMember(null);
      await load();
    } catch (err) {
      setError(getErrorMessage(err, "Unable to remove member"));
      setPendingMember(null);
    } finally {
      setWorking(false);
    }
  };

  const handleLeaveGroup = async () => {
    setWorking(true);

    try {
      await removeGroupMember(groupId, user.id);
      setPendingLeave(false);
      navigate("/groups");
    } catch (err) {
      setError(getErrorMessage(err, "Unable to leave group"));
      setPendingLeave(false);
    } finally {
      setWorking(false);
    }
  };

  const handleCreateExpense = async (event) => {
    event.preventDefault();
    setSavingExpense(true);
    setExpenseError("");

    try {
      await createGroupExpense(groupId, {
        title: expenseForm.title,
        amount: Number(expenseForm.amount),
        category: expenseForm.category || null,
        description: expenseForm.description || null,
        date: expenseForm.date,
      });

      setExpenseModal(false);
      setExpenseForm(emptyExpense);
      await load();
    } catch (err) {
      setExpenseError(
        getErrorMessage(err, "Unable to create shared expense")
      );
    } finally {
      setSavingExpense(false);
    }
  };

  const handleDeleteExpense = async () => {
    setWorking(true);

    try {
      await deleteGroupExpense(groupId, pendingExpense.id);
      setPendingExpense(null);
      await load();
    } catch (err) {
      setError(getErrorMessage(err, "Unable to delete shared expense"));
      setPendingExpense(null);
    } finally {
      setWorking(false);
    }
  };

  const handleAddSplit = async (event) => {
    event.preventDefault();
    setSavingSplit(true);
    setSplitError("");

    try {
      await addExpenseSplit(groupId, splitExpense.id, {
        userId: Number(splitUserId),
        shareAmount: Number(shareAmount),
      });

      setSplitExpense(null);
      setSplitUserId("");
      setShareAmount("");
      await load();
    } catch (err) {
      setSplitError(getErrorMessage(err, "Unable to add split"));
    } finally {
      setSavingSplit(false);
    }
  };

  const handleDeleteSplit = async () => {
    setWorking(true);

    try {
      await deleteExpenseSplit(
        groupId,
        pendingSplit.expenseId,
        pendingSplit.splitId
      );

      setPendingSplit(null);
      await load();
    } catch (err) {
      setError(getErrorMessage(err, "Unable to delete split"));
      setPendingSplit(null);
    } finally {
      setWorking(false);
    }
  };

  if (loading) {
    return (
      <div className="page">
        <LoadingState label="Loading group..." />
      </div>
    );
  }

  if (error && !group) {
    return (
      <div className="page">
        <ErrorState message={error} onRetry={load} />
        <Link to="/groups">Back to groups</Link>
      </div>
    );
  }

  return (
    <div className="page">
      <div className="page-header">
        <div>
          <p className="muted">
            <Link to="/groups">Groups</Link> / {group?.name}
          </p>

          <h2>{group?.name}</h2>

          {!isCreator && (
            <button
              type="button"
              className="btn btn-danger"
              onClick={() => setPendingLeave(true)}
              style={{ marginTop: 12 }}
            >
              Leave Group
            </button>
          )}

          <p>
            Created by{" "}
            {group?.createdByName || `User #${group?.createdById}`} on{" "}
            {formatDateTime(group?.createdAt)}
          </p>
        </div>
      </div>

      {error && <p className="alert alert-error">{error}</p>}

      <section className="grid grid-2">
        <article className="card">
          <h3 className="section-title">Members</h3>

          {isCreator && (
            <>
              <form
                onSubmit={handleAddMember}
                className="toolbar"
                style={{ marginBottom: 16 }}
              >
                <input
                  className="input"
                  style={{ maxWidth: 220 }}
                  type="email"
                  placeholder="User email"
                  value={memberEmail}
                  onChange={(e) => setMemberEmail(e.target.value)}
                  required
                />

                <button
                  type="submit"
                  className="btn btn-primary"
                  disabled={addingMember}
                >
                  {addingMember ? "Adding..." : "Add member"}
                </button>
              </form>

              <p className="muted" style={{ marginBottom: 12 }}>
                Add an existing registered user by email address.
              </p>

              {memberError && (
                <p className="alert alert-error">{memberError}</p>
              )}
            </>
          )}

          {members.length === 0 ? (
            <EmptyState
              title="No members listed"
              message="The group creator is already included by the backend. Add other registered users by email."
            />
          ) : (
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Name</th>
                    <th>User ID</th>
                    <th>Joined</th>
                    <th></th>
                  </tr>
                </thead>

                <tbody>
                  {members.map((member) => (
                    <tr key={member.id}>
                      <td>{member.userName}</td>
                      <td>{member.userId}</td>
                      <td>{formatDateTime(member.joinedAt)}</td>

                      <td>
                        {isCreator && (
                          <button
                            type="button"
                            className="btn btn-danger btn-sm"
                            onClick={() => setPendingMember(member)}
                          >
                            Remove
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </article>

        <article className="card">
          <h3 className="section-title">Settlements</h3>

          {settlements.length === 0 ? (
            <EmptyState
              title="No settlements"
              message="Settlements appear after shared expenses and splits exist."
            />
          ) : (
            settlements.map((item, index) => (
              <div
                key={`${item.fromUser}-${item.toUser}-${index}`}
                className="group-item"
              >
                <div>
                  <strong>{item.fromUser}</strong>
                  <p className="muted">pays {item.toUser}</p>
                </div>

                <strong>{formatCurrency(item.amount)}</strong>
              </div>
            ))
          )}
        </article>
      </section>

      <section className="card">
        <div className="page-header">
          <h3 className="section-title">Shared expenses</h3>

          <button
            type="button"
            className="btn btn-primary"
            onClick={() => {
              setExpenseForm(emptyExpense);
              setExpenseError("");
              setExpenseModal(true);
            }}
          >
            Add shared expense
          </button>
        </div>

        {expenses.length === 0 ? (
          <EmptyState
            title="No shared expenses"
            message="The payer is set by the backend to the signed-in user."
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
                  <th>Paid by</th>
                  <th>Group</th>
                  <th></th>
                </tr>
              </thead>

              <tbody>
                {expenses.map((expense) => (
                  <tr key={expense.id}>
                    <td>{expense.title}</td>
                    <td>{formatCurrency(expense.amount)}</td>
                    <td>{expense.category || "—"}</td>
                    <td>{expense.description || "—"}</td>
                    <td>{formatDate(expense.date)}</td>
                    <td>
                      {expense.paidByName ||
                        `User #${expense.paidById}`}
                    </td>
                    <td>{group?.name}</td>

                    <td>
                      <div className="row-actions">
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          onClick={() => {
                            setSplitExpense(expense);
                            setSplitError("");
                            setSplitUserId(
                              peopleOptions[0]?.id?.toString() || ""
                            );
                            setShareAmount("");
                          }}
                        >
                          Split
                        </button>

                        <button
                          type="button"
                          className="btn btn-danger btn-sm"
                          onClick={() => setPendingExpense(expense)}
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
      </section>

      <section className="card">
        <h3 className="section-title">Expense splits</h3>

        {expenses.length === 0 ? (
          <EmptyState
            title="Nothing to split"
            message="Create a shared expense first."
          />
        ) : (
          expenses.map((expense) => {
            const splits = splitsByExpense[expense.id] || [];

            return (
              <div key={expense.id} style={{ marginBottom: 24 }}>
                <strong>
                  {expense.title} · {formatCurrency(expense.amount)}
                </strong>

                {splits.length === 0 ? (
                  <p className="muted">No splits yet.</p>
                ) : (
                  <div
                    className="table-wrap"
                    style={{ marginTop: 8 }}
                  >
                    <table>
                      <thead>
                        <tr>
                          <th>Person</th>
                          <th>Amount</th>
                          <th></th>
                        </tr>
                      </thead>

                      <tbody>
                        {splits.map((split) => (
                          <tr key={split.id}>
                            <td>{splitPersonName(split)}</td>

                            <td>
                              {formatCurrency(split.shareAmount)}
                            </td>

                            <td>
                              <button
                                type="button"
                                className="btn btn-danger btn-sm"
                                onClick={() =>
                                  setPendingSplit({
                                    expenseId: expense.id,
                                    splitId: split.id,
                                    name: splitPersonName(split),
                                  })
                                }
                              >
                                Remove
                              </button>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            );
          })
        )}
      </section>

      {expenseModal && (
        <Modal
          title="Add shared expense"
          onClose={() => setExpenseModal(false)}
        >
          {expenseError && (
            <p className="alert alert-error">{expenseError}</p>
          )}

          <p className="muted" style={{ marginBottom: 12 }}>
            Paid by is assigned by the backend to your signed-in account.
          </p>

          <form onSubmit={handleCreateExpense} className="form-grid">
            <div className="field">
              <label htmlFor="title">Title</label>

              <input
                id="title"
                className="input"
                value={expenseForm.title}
                onChange={(e) =>
                  setExpenseForm({
                    ...expenseForm,
                    title: e.target.value,
                  })
                }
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
                value={expenseForm.amount}
                onChange={(e) =>
                  setExpenseForm({
                    ...expenseForm,
                    amount: e.target.value,
                  })
                }
                required
              />
            </div>

            <div className="field">
              <label htmlFor="category">Category</label>

              <input
                id="category"
                className="input"
                value={expenseForm.category}
                onChange={(e) =>
                  setExpenseForm({
                    ...expenseForm,
                    category: e.target.value,
                  })
                }
              />
            </div>

            <div className="field">
              <label htmlFor="description">Description</label>

              <textarea
                id="description"
                className="textarea"
                rows="3"
                value={expenseForm.description}
                onChange={(e) =>
                  setExpenseForm({
                    ...expenseForm,
                    description: e.target.value,
                  })
                }
              />
            </div>

            <div className="field">
              <label htmlFor="date">Date</label>

              <input
                id="date"
                className="input"
                type="date"
                value={expenseForm.date}
                onChange={(e) =>
                  setExpenseForm({
                    ...expenseForm,
                    date: e.target.value,
                  })
                }
                required
              />
            </div>

            <div className="form-actions">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setExpenseModal(false)}
              >
                Cancel
              </button>

              <button
                type="submit"
                className="btn btn-primary"
                disabled={savingExpense}
              >
                {savingExpense ? "Saving..." : "Save"}
              </button>
            </div>
          </form>
        </Modal>
      )}

      {splitExpense && (
        <Modal
          title={`Add split for ${splitExpense.title}`}
          onClose={() => setSplitExpense(null)}
        >
          {splitError && (
            <p className="alert alert-error">{splitError}</p>
          )}

          <form onSubmit={handleAddSplit} className="form-grid">
            <div className="field">
              <label htmlFor="splitUser">Person</label>

              <select
                id="splitUser"
                className="select"
                value={splitUserId}
                onChange={(e) => setSplitUserId(e.target.value)}
                required
              >
                <option value="">Select a person</option>

                {peopleOptions.map((person) => (
                  <option key={person.id} value={person.id}>
                    {person.name}
                  </option>
                ))}
              </select>
            </div>

            <div className="field">
              <label htmlFor="shareAmount">Share amount</label>

              <input
                id="shareAmount"
                className="input"
                type="number"
                min="0"
                step="0.01"
                value={shareAmount}
                onChange={(e) => setShareAmount(e.target.value)}
                required
              />
            </div>

            <div className="form-actions">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setSplitExpense(null)}
              >
                Cancel
              </button>

              <button
                type="submit"
                className="btn btn-primary"
                disabled={savingSplit}
              >
                {savingSplit ? "Saving..." : "Add split"}
              </button>
            </div>
          </form>
        </Modal>
      )}

      {pendingMember && (
        <ConfirmDialog
          title="Remove member"
          message={`Remove ${pendingMember.userName}?`}
          loading={working}
          onCancel={() => setPendingMember(null)}
          onConfirm={handleRemoveMember}
        />
      )}

      {pendingLeave && (
        <ConfirmDialog
          title="Leave Group"
          message="Are you sure you want to leave this group?"
          loading={working}
          onCancel={() => setPendingLeave(false)}
          onConfirm={handleLeaveGroup}
        />
      )}

      {pendingExpense && (
        <ConfirmDialog
          title="Delete shared expense"
          message={`Delete “${pendingExpense.title}”?`}
          loading={working}
          onCancel={() => setPendingExpense(null)}
          onConfirm={handleDeleteExpense}
        />
      )}

      {pendingSplit && (
        <ConfirmDialog
          title="Remove split"
          message={`Remove the split for ${pendingSplit.name}?`}
          loading={working}
          onCancel={() => setPendingSplit(null)}
          onConfirm={handleDeleteSplit}
        />
      )}
    </div>
  );
}

export default GroupDetail;