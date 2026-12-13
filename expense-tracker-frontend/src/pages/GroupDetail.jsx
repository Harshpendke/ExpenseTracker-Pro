import { useCallback, useEffect, useMemo, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import ConfirmDialog from "../components/common/ConfirmDialog";
import EmptyState from "../components/common/EmptyState";
import ErrorState from "../components/common/ErrorState";
import LoadingState from "../components/common/LoadingState";
import Modal from "../components/common/Modal";
import {
  addGroupMember,
  confirmSplitPayment,
  createGroupExpense,
  deleteGroupExpense,
  getExpenseSplits,
  getGroupById,
  getGroupExpenses,
  getGroupMembers,
  getGroupPayments,
  getGroupSettlements,
  markSplitPaidCash,
  rejectSplitPayment,
  removeGroupMember,
  requestSplitPayment,
  saveExpenseDistribution,
} from "../services/groupService";
import {
  formatCurrency,
  formatDate,
  formatDateTime,
  getErrorMessage,
  getSplitDisplayState,
  runPaymentDialogAction,
  splitPersonId,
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

  const [payments, setPayments] = useState([]);
  const [distributionExpense, setDistributionExpense] = useState(null);
  const [distributionRows, setDistributionRows] = useState([]);
  const [distributionError, setDistributionError] = useState("");
  const [savingDistribution, setSavingDistribution] = useState(false);
  const [newParticipantId, setNewParticipantId] = useState("");
  const [pendingCash, setPendingCash] = useState(null);
  const [cashError, setCashError] = useState("");
  const [pendingPay, setPendingPay] = useState(null);
  const [payError, setPayError] = useState("");
  const [pendingDecision, setPendingDecision] = useState(null);
  const [decisionError, setDecisionError] = useState("");
  const [removeChoice, setRemoveChoice] = useState(null);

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
      const [groupRes, memberRes, expenseRes, settlementRes, paymentRes] =
        await Promise.all([
          getGroupById(groupId),
          getGroupMembers(groupId),
          getGroupExpenses(groupId),
          getGroupSettlements(groupId),
          getGroupPayments(groupId),
        ]);

      const groupData = groupRes.data;
      const expenseList = expenseRes.data || [];

      setGroup(groupData);
      setMembers(memberRes.data || []);
      setExpenses(expenseList);
      setSettlements(settlementRes.data || []);
      setPayments(paymentRes.data || []);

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

  const refreshPaymentData = useCallback(
    async (expenseId) => {
      try {
        const requests = [
          getGroupSettlements(groupId),
          getGroupPayments(groupId),
        ];
        if (expenseId != null) {
          requests.push(getExpenseSplits(groupId, expenseId));
        }

        const [settlementResult, paymentResult, splitResult] =
          await Promise.allSettled(requests);

        if (settlementResult.status === "fulfilled") {
          setSettlements(settlementResult.value.data || []);
        }
        if (paymentResult.status === "fulfilled") {
          setPayments(paymentResult.value.data || []);
        }
        if (expenseId != null && splitResult?.status === "fulfilled") {
          setSplitsByExpense((prev) => ({
            ...prev,
            [expenseId]: splitResult.value.data || [],
          }));
        }

        const refreshFailed =
          settlementResult.status === "rejected" ||
          paymentResult.status === "rejected" ||
          (expenseId != null && splitResult?.status === "rejected");

        if (refreshFailed) {
          setError(
            "Payment saved, but some updated balances could not be refreshed automatically."
          );
        } else {
          setError("");
        }
      } catch (err) {
        setError(
          getErrorMessage(
            err,
            "Payment saved, but updated balances could not be refreshed."
          )
        );
      }
    },
    [groupId]
  );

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

  const openDistribution = (expense, omitSplitId) => {
    const splits = (splitsByExpense[expense.id] || []).filter(
      (split) => split.id !== omitSplitId
    );

    setDistributionExpense(expense);
    setDistributionError("");
    setNewParticipantId("");
    setDistributionRows(
      splits.map((split) => ({
        key: String(split.id),
        userId: splitPersonId(split),
        shareAmount:
          split.shareAmount === null || split.shareAmount === undefined
            ? ""
            : String(split.shareAmount),
        paymentStatus: split.paymentStatus || "UNPAID",
        name: splitPersonName(split),
      }))
    );
  };

  const distributionCents = distributionRows.reduce((sum, row) => {
    const amount = Number(row.shareAmount);
    if (!Number.isFinite(amount)) {
      return sum;
    }
    return sum + Math.round(amount * 100);
  }, 0);

  const handleAddDistributionRow = () => {
    if (!newParticipantId) {
      return;
    }

    if (
      distributionRows.some(
        (row) => Number(row.userId) === Number(newParticipantId)
      )
    ) {
      setDistributionError("That person is already in the distribution");
      return;
    }

    const person = peopleOptions.find(
      (option) => Number(option.id) === Number(newParticipantId)
    );

    setDistributionError("");
    setDistributionRows((rows) => [
      ...rows,
      {
        key: `new-${newParticipantId}`,
        userId: Number(newParticipantId),
        shareAmount: "",
        paymentStatus: "UNPAID",
        name: person?.name || `User #${newParticipantId}`,
      },
    ]);
    setNewParticipantId("");
  };

  const handleSaveDistribution = async (event) => {
    event.preventDefault();
    setSavingDistribution(true);
    setDistributionError("");

    const expected = Math.round(Number(distributionExpense.amount) * 100);
    const hasBlankShare = distributionRows.some(
      (row) => String(row.shareAmount).trim() === ""
    );
    const hasTooManyDecimals = distributionRows.some((row) => {
      const text = String(row.shareAmount).trim();
      const decimals = text.includes(".") ? text.split(".")[1].length : 0;
      return decimals > 2;
    });

    if (hasBlankShare || hasTooManyDecimals) {
      setDistributionError(
        "Enter each share with at most two decimal places"
      );
      setSavingDistribution(false);
      return;
    }

    if (distributionCents !== expected) {
      setDistributionError(
        "Shares must total the original expense before saving"
      );
      setSavingDistribution(false);
      return;
    }

    try {
      await saveExpenseDistribution(groupId, distributionExpense.id, {
        shares: distributionRows.map((row) => ({
          userId: Number(row.userId),
          shareAmount: Number(row.shareAmount).toFixed(2),
        })),
      });
      setDistributionExpense(null);
      setDistributionRows([]);
      await load();
    } catch (err) {
      setDistributionError(
        getErrorMessage(err, "Unable to save the distribution")
      );
    } finally {
      setSavingDistribution(false);
    }
  };

  const handleMarkCashPaid = async () => {
    setWorking(true);
    setCashError("");

    const targetExpenseId = pendingCash.expenseId;
    await runPaymentDialogAction({
      execute: () =>
        markSplitPaidCash(groupId, pendingCash.expenseId, pendingCash.splitId),
      fallbackError: "Unable to mark this share as paid",
      onSuccess: () => {
        setPendingCash(null);
        setRemoveChoice(null);
      },
      refresh: () => refreshPaymentData(targetExpenseId),
      onError: (message) => {
        setCashError(message);
      },
    });
    setWorking(false);
  };

  const handleRequestPayment = async () => {
    setWorking(true);
    setPayError("");

    const targetExpenseId = pendingPay.expenseId;
    await runPaymentDialogAction({
      execute: () =>
        requestSplitPayment(groupId, pendingPay.expenseId, pendingPay.splitId),
      fallbackError: "Unable to create the payment request",
      onSuccess: () => {
        setPendingPay(null);
      },
      refresh: () => refreshPaymentData(targetExpenseId),
      onError: (message) => {
        setPayError(message);
      },
    });
    setWorking(false);
  };

  const handlePaymentDecision = async () => {
    setWorking(true);
    setDecisionError("");

    const targetExpenseId = pendingDecision.payment.expenseId;
    await runPaymentDialogAction({
      execute: () =>
        pendingDecision.action === "confirm"
          ? confirmSplitPayment(groupId, pendingDecision.payment.id)
          : rejectSplitPayment(groupId, pendingDecision.payment.id),
      fallbackError: "Unable to update the payment request",
      onSuccess: () => {
        setPendingDecision(null);
      },
      refresh: () => refreshPaymentData(targetExpenseId),
      onError: (message) => {
        setDecisionError(message);
      },
    });
    setWorking(false);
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
                        {isCreator && (
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            onClick={() => openDistribution(expense)}
                          >
                            Edit split
                          </button>
                        )}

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
        <h3 className="section-title">Your outstanding payments</h3>
        {expenses.every((expense) => {
          const splits = splitsByExpense[expense.id] || [];
          return !splits.some(
            (split) =>
              getSplitDisplayState({
                split,
                expense,
                isCreator,
                currentUserId: user?.id,
              }).isOutstandingDue
          );
        }) ? (
          <p className="muted">You have no unpaid shares in this group.</p>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Expense</th>
                  <th>Payable to</th>
                  <th>Amount</th>
                  <th>Status</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {expenses.flatMap((expense) =>
                  (splitsByExpense[expense.id] || [])
                    .filter(
                      (split) =>
                        getSplitDisplayState({
                          split,
                          expense,
                          isCreator,
                          currentUserId: user?.id,
                        }).isOutstandingDue
                    )
                    .map((split) => {
                      const pending = payments.find(
                        (payment) =>
                          payment.splitId === split.id &&
                          payment.status === "PENDING"
                      );
                      return (
                        <tr key={split.id}>
                          <td>{expense.title}</td>
                          <td>
                            {expense.paidByName ||
                              `User #${expense.paidById}`}
                          </td>
                          <td>{formatCurrency(split.shareAmount)}</td>
                          <td>
                            <span
                              className={`badge ${
                                pending ? "badge-warn" : "badge-danger"
                              }`}
                            >
                              {pending ? "PENDING" : "UNPAID"}
                            </span>
                          </td>
                          <td>
                            {!pending && (
                              <button
                                type="button"
                                className="btn btn-primary btn-sm"
                                onClick={() => {
                                  setPayError("");
                                  setPendingPay({
                                    expenseId: expense.id,
                                    splitId: split.id,
                                    title: expense.title,
                                    amount: split.shareAmount,
                                  });
                                }}
                              >
                                Pay
                              </button>
                            )}
                          </td>
                        </tr>
                      );
                    })
                )}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <section className="card">
        <h3 className="section-title">Payment requests</h3>
        {payments.filter(
          (payment) =>
            payment.status === "PENDING" &&
            Number(payment.receiverId) === Number(user?.id)
        ).length === 0 ? (
          <p className="muted">No pending requests for you.</p>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Paid by</th>
                  <th>Expense</th>
                  <th>Amount</th>
                  <th>Status</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {payments
                  .filter(
                    (payment) =>
                      payment.status === "PENDING" &&
                      Number(payment.receiverId) === Number(user?.id)
                  )
                  .map((payment) => (
                    <tr key={payment.id}>
                      <td>{payment.payerName}</td>
                      <td>{payment.expenseTitle || `Expense #${payment.expenseId}`}</td>
                      <td>{formatCurrency(payment.amount)}</td>
                      <td>
                        <span className="badge badge-warn">PENDING</span>
                      </td>
                      <td>
                        <div className="row-actions">
                          <button
                            type="button"
                            className="btn btn-primary btn-sm"
                            onClick={() => {
                              setDecisionError("");
                              setPendingDecision({
                                payment,
                                action: "confirm",
                              });
                            }}
                          >
                            Confirm received
                          </button>
                          <button
                            type="button"
                            className="btn btn-danger btn-sm"
                            onClick={() => {
                              setDecisionError("");
                              setPendingDecision({
                                payment,
                                action: "reject",
                              });
                            }}
                          >
                            Reject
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
        <h3 className="section-title">Payment history</h3>
        {payments.length === 0 ? (
          <p className="muted">No payments recorded yet.</p>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Expense</th>
                  <th>Payer</th>
                  <th>Receiver</th>
                  <th>Amount</th>
                  <th>Method</th>
                  <th>Status</th>
                  <th>Time</th>
                </tr>
              </thead>
              <tbody>
                {payments.map((payment) => (
                  <tr key={payment.id}>
                    <td>
                      {payment.expenseTitle || `Expense #${payment.expenseId}`}
                    </td>
                    <td>{payment.payerName}</td>
                    <td>{payment.receiverName}</td>
                    <td>{formatCurrency(payment.amount)}</td>
                    <td>{payment.method}</td>
                    <td>
                      <span
                        className={`badge ${
                          payment.status === "CONFIRMED"
                            ? "badge-ok"
                            : payment.status === "REJECTED"
                              ? "badge-danger"
                              : "badge-warn"
                        }`}
                      >
                        {payment.status}
                      </span>
                    </td>
                    <td>
                      {formatDateTime(payment.paidAt || payment.createdAt)}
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
                          <th>Status</th>
                          <th></th>
                        </tr>
                      </thead>

                      <tbody>
                        {splits.map((split) => {
                          const pending = payments.find(
                            (payment) =>
                              payment.splitId === split.id &&
                              payment.status === "PENDING"
                          );
                          const splitState = getSplitDisplayState({
                            split,
                            expense,
                            pendingPayment: pending,
                            isCreator,
                            currentUserId: user?.id,
                          });

                          return (
                            <tr key={split.id}>
                              <td>{splitPersonName(split)}</td>
                              <td>{formatCurrency(split.shareAmount)}</td>
                              <td>
                                <span className={`badge ${splitState.badgeClass}`}>
                                  {splitState.statusLabel}
                                </span>
                              </td>
                              <td>
                                <div className="row-actions">
                                  {splitState.canMarkPaid && (
                                    <button
                                      type="button"
                                      className="btn btn-primary btn-sm"
                                      onClick={() => {
                                        setCashError("");
                                        setPendingCash({
                                          expenseId: expense.id,
                                          splitId: split.id,
                                          name: splitPersonName(split),
                                          amount: split.shareAmount,
                                        });
                                      }}
                                    >
                                      Mark Paid
                                    </button>
                                  )}
                                  {splitState.canRemoveFromSplits && (
                                    <button
                                      type="button"
                                      className="btn btn-danger btn-sm"
                                      onClick={() =>
                                        setRemoveChoice({
                                          expense,
                                          split,
                                          name: splitPersonName(split),
                                          canMarkPaid: splitState.canShowRemoveModalPaid,
                                        })
                                      }
                                    >
                                      Remove
                                    </button>
                                  )}
                                  {splitState.canRequestPay && (
                                    <button
                                      type="button"
                                      className="btn btn-primary btn-sm"
                                      onClick={() => {
                                        setPayError("");
                                        setPendingPay({
                                          expenseId: expense.id,
                                          splitId: split.id,
                                          title: expense.title,
                                          amount: split.shareAmount,
                                        });
                                      }}
                                    >
                                      Pay
                                    </button>
                                  )}
                                </div>
                              </td>
                            </tr>
                          );
                        })}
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

      {distributionExpense && (
        <Modal
          title={`Edit split for ${distributionExpense.title}`}
          onClose={() => setDistributionExpense(null)}
        >
          {distributionError && (
            <p className="alert alert-error">{distributionError}</p>
          )}

          <p className="muted" style={{ marginBottom: 12 }}>
            Expense total {formatCurrency(distributionExpense.amount)}. Assigned{" "}
            {formatCurrency(distributionCents / 100)}. Existing shares stay as
            entered until you change them.
          </p>

          <form onSubmit={handleSaveDistribution} className="form-grid">
            {distributionRows.map((row) => (
              <div className="field" key={row.key}>
                <label htmlFor={`share-${row.key}`}>
                  {row.name}
                  {row.paymentStatus === "PAID" ? " (paid)" : ""}
                </label>
                <div className="row-actions">
                  <input
                    id={`share-${row.key}`}
                    className="input"
                    type="number"
                    min="0"
                    step="0.01"
                    value={row.shareAmount}
                    disabled={row.paymentStatus === "PAID"}
                    onChange={(event) =>
                      setDistributionRows((rows) =>
                        rows.map((item) =>
                          item.key === row.key
                            ? { ...item, shareAmount: event.target.value }
                            : item
                        )
                      )
                    }
                    required
                  />
                  {row.paymentStatus !== "PAID" && (
                    <button
                      type="button"
                      className="btn btn-danger btn-sm"
                      onClick={() =>
                        setDistributionRows((rows) =>
                          rows.filter((item) => item.key !== row.key)
                        )
                      }
                    >
                      Remove
                    </button>
                  )}
                </div>
              </div>
            ))}

            <div className="field">
              <label htmlFor="newParticipant">Add participant</label>
              <div className="row-actions">
                <select
                  id="newParticipant"
                  className="select"
                  value={newParticipantId}
                  onChange={(event) => setNewParticipantId(event.target.value)}
                >
                  <option value="">Select a person</option>
                  {peopleOptions
                    .filter(
                      (person) =>
                        !distributionRows.some(
                          (row) => Number(row.userId) === Number(person.id)
                        )
                    )
                    .map((person) => (
                      <option key={person.id} value={person.id}>
                        {person.name}
                      </option>
                    ))}
                </select>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={handleAddDistributionRow}
                >
                  Add
                </button>
              </div>
            </div>

            <div className="form-actions">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setDistributionExpense(null)}
              >
                Cancel
              </button>
              <button
                type="submit"
                className="btn btn-primary"
                disabled={savingDistribution}
              >
                {savingDistribution ? "Saving..." : "Save distribution"}
              </button>
            </div>
          </form>
        </Modal>
      )}

      {removeChoice && (
        <Modal
          title="Remove participant"
          onClose={() => setRemoveChoice(null)}
        >
          <p className="muted">
            {removeChoice.canMarkPaid
              ? `${removeChoice.name} can be marked paid without changing other shares, or removed so you can adjust the remaining amounts yourself.`
              : `Remove ${removeChoice.name} from the split distribution so you can adjust the remaining amounts yourself.`}
          </p>
          <div className="form-actions">
            <button
              type="button"
              className="btn btn-secondary"
              onClick={() => setRemoveChoice(null)}
            >
              Cancel
            </button>
            {removeChoice.canMarkPaid && (
              <button
                type="button"
                className="btn btn-primary"
                onClick={() => {
                  setCashError("");
                  setPendingCash({
                    expenseId: removeChoice.expense.id,
                    splitId: removeChoice.split.id,
                    name: removeChoice.name,
                    amount: removeChoice.split.shareAmount,
                  });
                  setRemoveChoice(null);
                }}
              >
                Paid
              </button>
            )}
            <button
              type="button"
              className="btn btn-danger"
              onClick={() => {
                openDistribution(
                  removeChoice.expense,
                  removeChoice.split.id
                );
                setRemoveChoice(null);
              }}
            >
              Remove
            </button>
          </div>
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

      {pendingCash && (
        <ConfirmDialog
          title="Mark paid"
          message={`Record ${formatCurrency(pendingCash.amount)} from ${pendingCash.name} as cash received? Other shares stay unchanged.`}
          error={cashError}
          loading={working}
          onCancel={() => {
            setPendingCash(null);
            setCashError("");
          }}
          onConfirm={handleMarkCashPaid}
        />
      )}

      {pendingPay && (
        <ConfirmDialog
          title="Request payment"
          message={`Send a payment request for ${pendingPay.title} (${formatCurrency(pendingPay.amount)})? This stays unpaid until the receiver confirms.`}
          error={payError}
          loading={working}
          onCancel={() => {
            setPendingPay(null);
            setPayError("");
          }}
          onConfirm={handleRequestPayment}
        />
      )}

      {pendingDecision && (
        <ConfirmDialog
          title={
            pendingDecision.action === "confirm"
              ? "Confirm received"
              : "Reject payment"
          }
          message={
            pendingDecision.action === "confirm"
              ? `Confirm ${formatCurrency(pendingDecision.payment.amount)} from ${pendingDecision.payment.payerName}? Their share will be marked paid.`
              : `Reject the request from ${pendingDecision.payment.payerName}? Their share stays unpaid.`
          }
          error={decisionError}
          loading={working}
          onCancel={() => {
            setPendingDecision(null);
            setDecisionError("");
          }}
          onConfirm={handlePaymentDecision}
        />
      )}
    </div>
  );
}

export default GroupDetail;