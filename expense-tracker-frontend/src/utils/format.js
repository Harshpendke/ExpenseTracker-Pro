export function formatCurrency(value) {
  const n = Number(value);
  if (Number.isNaN(n)) return "—";
  return new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    maximumFractionDigits: 2,
  }).format(n);
}

export function formatDate(value) {
  if (value === null || value === undefined || value === "") return "—";
  if (typeof value === "string") {
    const trimmed = value.trim();
    const dateOnlyMatch = /^(\d{4})-(\d{2})-(\d{2})$/.exec(trimmed);
    if (dateOnlyMatch) {
      const year = Number(dateOnlyMatch[1]);
      const month = Number(dateOnlyMatch[2]);
      const day = Number(dateOnlyMatch[3]);
      const localDate = new Date(year, month - 1, day);
      if (
        localDate.getFullYear() !== year ||
        localDate.getMonth() !== month - 1 ||
        localDate.getDate() !== day
      ) {
        return String(value);
      }
      return localDate.toLocaleDateString("en-IN", {
        year: "numeric",
        month: "short",
        day: "numeric",
      });
    }
  }
  const date = value instanceof Date ? value : new Date(value);
  if (Number.isNaN(date.getTime())) return String(value);
  return date.toLocaleDateString("en-IN", {
    year: "numeric",
    month: "short",
    day: "numeric",
  });
}

export function formatDateTime(value) {
  if (!value) return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return String(value);
  return date.toLocaleString("en-IN", {
    year: "numeric",
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export function getErrorMessage(error, fallback = "Something went wrong") {
  const data = error?.response?.data;

  if (typeof data === "string" && data.trim()) {
    return data;
  }

  if (data?.message) {
    return data.message;
  }

  if (Array.isArray(data?.errors) && data.errors[0]?.defaultMessage) {
    return data.errors[0].defaultMessage;
  }

  return fallback;
}

export function categoryColor(name) {
  const palette = [
    "#0f766e",
    "#0369a1",
    "#7c3aed",
    "#c2410c",
    "#be185d",
    "#15803d",
    "#4338ca",
    "#b45309",
  ];
  const key = String(name || "Other");
  let hash = 0;
  for (let i = 0; i < key.length; i += 1) {
    hash = key.charCodeAt(i) + ((hash << 5) - hash);
  }
  return palette[Math.abs(hash) % palette.length];
}

export function splitPersonName(split) {
  return (
    split?.user?.fullName ||
    split?.userName ||
    (split?.user?.email ? split.user.email : null) ||
    (split?.userId != null ? `User #${split.userId}` : "Unknown")
  );
}

export function splitPersonId(split) {
  return split?.user?.id ?? split?.userId ?? null;
}

export function getSplitDisplayState({
  split,
  expense,
  pendingPayment = null,
  isCreator = false,
  currentUserId = null,
}) {
  const isPaid = (split?.paymentStatus || "UNPAID") === "PAID";
  const personId = splitPersonId(split);
  const paidById = expense?.paidById ?? expense?.paidBy?.id ?? null;
  const isPayerShare =
    personId != null &&
    paidById != null &&
    Number(personId) === Number(paidById);
  const shareAmountPaise = toPaise(split?.shareAmount ?? 0);
  const hasPositiveShare = shareAmountPaise > 0;
  const hasPending = Boolean(pendingPayment);
  const ownsShare =
    personId != null &&
    currentUserId != null &&
    Number(personId) === Number(currentUserId);

  let statusLabel = "UNPAID";
  let badgeClass = "badge-neutral";
  if (isPaid) {
    statusLabel = "PAID";
    badgeClass = "badge-ok";
  } else if (isPayerShare) {
    statusLabel = "PAID (PAYER)";
    badgeClass = "badge-ok";
  } else if (!hasPositiveShare) {
    statusLabel = "SETTLED (₹0)";
    badgeClass = "badge-neutral";
  } else if (hasPending) {
    statusLabel = "PENDING";
    badgeClass = "badge-warn";
  }

  return {
    isPaid,
    isPayerShare,
    hasPositiveShare,
    hasPending,
    ownsShare,
    statusLabel,
    badgeClass,
    canMarkPaid: Boolean(isCreator && !isPaid && !isPayerShare && hasPositiveShare),
    canRemoveFromSplits: Boolean(isCreator && !isPaid),
    canShowRemoveModalPaid: Boolean(
      isCreator && !isPaid && !isPayerShare && hasPositiveShare
    ),
    canRequestPay: Boolean(
      ownsShare && !isPayerShare && hasPositiveShare && !isPaid && !hasPending
    ),
    isOutstandingDue: Boolean(
      ownsShare && !isPayerShare && hasPositiveShare && !isPaid
    ),
  };
}

export async function runPaymentDialogAction({
  execute,
  refresh,
  onSuccess,
  onError,
  fallbackError = "Payment action failed",
}) {
  let result;
  try {
    result = await execute();
  } catch (err) {
    const message = getErrorMessage(err, fallbackError);
    if (onError) {
      onError(message, err);
    }
    return { ok: false, result: null, error: message };
  }

  if (onSuccess) {
    onSuccess(result);
  }
  if (refresh) {
    await refresh(result);
  }
  return { ok: true, result, error: "" };
}

export function normalizeCategoryDisplay(category) {
  if (typeof category !== "string") return "Uncategorized";
  const trimmed = category.trim();
  return trimmed ? trimmed : "Uncategorized";
}

export function normalizeCategoryKey(category) {
  return normalizeCategoryDisplay(category).toLowerCase();
}

export function toPaise(amount) {
  const num = Number(amount);
  if (!Number.isFinite(num)) return 0;
  return Math.round(num * 100);
}

export function sumExpensesAmount(expenses = []) {
  const totalPaise = (Array.isArray(expenses) ? expenses : []).reduce(
    (sum, item) => sum + toPaise(item?.amount ?? 0),
    0
  );
  return totalPaise / 100;
}

export function aggregateExpensesByCategory(expenses = []) {
  const map = new Map();
  (Array.isArray(expenses) ? expenses : []).forEach((item) => {
    const display = normalizeCategoryDisplay(item?.category);
    const key = display.toLowerCase();
    const paise = toPaise(item?.amount ?? 0);
    const existing = map.get(key);
    if (!existing) {
      map.set(key, { label: display, paise });
      return;
    }
    const preferredLabel =
      existing.label === existing.label.toLowerCase() &&
      display !== display.toLowerCase()
        ? display
        : existing.label;
    map.set(key, {
      label: preferredLabel,
      paise: existing.paise + paise,
    });
  });
  return Array.from(map.values())
    .sort((a, b) => b.paise - a.paise || a.label.localeCompare(b.label))
    .map((entry) => [entry.label, entry.paise / 100]);
}

export function sortRecentExpenses(expenses = [], limit) {
  const sorted = [...(Array.isArray(expenses) ? expenses : [])].sort((a, b) => {
    const dateCmp = String(b?.date || "").localeCompare(String(a?.date || ""));
    if (dateCmp !== 0) return dateCmp;
    return Number(b?.id || 0) - Number(a?.id || 0);
  });
  return typeof limit === "number" ? sorted.slice(0, limit) : sorted;
}

export function getLocalYearMonth(date = new Date()) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  return `${year}-${month}`;
}

export function formatSignedPercent(value) {
  const num = Number(value);
  if (!Number.isFinite(num)) return "0%";
  const normalized = Math.abs(num) < 0.005 ? 0 : num;
  const prefix = normalized > 0 ? "+" : "";
  return `${prefix}${normalized.toFixed(2).replace(/\.?0+$/, "")}%`;
}

export function formatSignedCurrencyChange(changeAmount) {
  const paise = toPaise(changeAmount);
  if (paise === 0) return formatCurrency(0);
  const prefix = paise > 0 ? "+" : "-";
  return `${prefix}${formatCurrency(Math.abs(paise) / 100)}`;
}

export function computeDashboardPartialLoad({
  expensesFailed = false,
  budgets = [],
  budgetSummaryResults = [],
  budgetsFailed = false,
  groups = [],
  groupExpenseResults = [],
  settlementResults = [],
  groupsFailed = false,
}) {
  let failedBudgetCount = 0;
  const budgetSummaries = budgetsFailed
    ? []
    : budgets.map((budget, index) => {
        const result = budgetSummaryResults[index];
        if (result?.status === "fulfilled") {
          const payload = result.value?.data ?? result.value;
          return { id: budget.id, ...payload, failed: false };
        }
        failedBudgetCount += 1;
        return {
          id: budget.id,
          category: normalizeCategoryDisplay(budget?.category),
          budget: budget?.limitAmount ?? null,
          spent: null,
          percentageUsed: null,
          status: "UNAVAILABLE",
          failed: true,
        };
      });

  let failedGroupDetailCount = 0;
  let sharedExpensesFailed = groupsFailed;
  let settlementsFailed = groupsFailed;
  const groupsWithDetails = groupsFailed
    ? []
    : groups.map((group, index) => {
        const expRes = groupExpenseResults[index];
        const stlRes = settlementResults[index];
        const groupExpensesFailed = expRes?.status !== "fulfilled";
        const groupSettlementsFailed = stlRes?.status !== "fulfilled";
        if (groupExpensesFailed) {
          failedGroupDetailCount += 1;
          sharedExpensesFailed = true;
        }
        if (groupSettlementsFailed) {
          failedGroupDetailCount += 1;
          settlementsFailed = true;
        }
        const expensePayload = groupExpensesFailed ? [] : expRes.value?.data ?? expRes.value ?? [];
        const settlementPayload = groupSettlementsFailed
          ? []
          : stlRes.value?.data ?? stlRes.value ?? [];
        return {
          ...group,
          expenses: expensePayload,
          expenseCount: groupExpensesFailed ? null : expensePayload.length,
          settlements: groupSettlementsFailed ? null : settlementPayload,
          expensesFailed: groupExpensesFailed,
          settlementsFailed: groupSettlementsFailed,
        };
      });

  const partialWarnings = [];
  if (expensesFailed) {
    partialWarnings.push("Personal expenses could not be loaded.");
  }
  if (budgetsFailed) {
    partialWarnings.push("Current-month budgets could not be loaded.");
  } else if (failedBudgetCount > 0) {
    partialWarnings.push(
      `${failedBudgetCount} budget ${failedBudgetCount === 1 ? "summary" : "summaries"} failed to load.`
    );
  }
  if (groupsFailed) {
    partialWarnings.push("Shared groups could not be loaded.");
  } else if (failedGroupDetailCount > 0) {
    partialWarnings.push("Some shared group expense or settlement details could not be loaded.");
  }

  return {
    expensesFailed,
    budgetSummaries,
    budgetsFailed,
    failedBudgetCount,
    groupsWithDetails,
    groupsFailed,
    failedGroupDetailCount,
    sharedExpensesFailed,
    settlementsFailed,
    partialWarnings,
  };
}
