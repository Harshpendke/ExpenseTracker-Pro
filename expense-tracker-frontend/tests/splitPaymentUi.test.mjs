import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import test from "node:test";
import { fileURLToPath } from "node:url";

import {
  getSplitDisplayState,
  runPaymentDialogAction,
} from "../src/utils/format.js";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const frontendRoot = path.resolve(__dirname, "..");

test("payer own share displays PAID (PAYER) without Mark Paid or Paid modal actions while staying redistributable", () => {
  const expense = { id: 20, paidById: 1, amount: 1000 };
  const payerSplit = {
    id: 30,
    user: { id: 1, fullName: "Creator" },
    shareAmount: 400,
    paymentStatus: "UNPAID",
  };

  const state = getSplitDisplayState({
    split: payerSplit,
    expense,
    isCreator: true,
    currentUserId: 1,
  });

  assert.equal(state.isPayerShare, true);
  assert.equal(state.statusLabel, "PAID (PAYER)");
  assert.equal(state.badgeClass, "badge-ok");
  assert.equal(state.canMarkPaid, false);
  assert.equal(state.canShowRemoveModalPaid, false);
  assert.equal(state.canRequestPay, false);
  assert.equal(state.isOutstandingDue, false);
  assert.equal(state.canRemoveFromSplits, true);
});

test("zero-value shares display SETTLED (₹0) and disable Mark Paid, Pay, and outstanding due rows", () => {
  const expense = { id: 20, paidById: 1, amount: 1000 };
  const zeroSplit = {
    id: 31,
    user: { id: 2, fullName: "Bob" },
    shareAmount: 0,
    paymentStatus: "UNPAID",
  };

  const creatorView = getSplitDisplayState({
    split: zeroSplit,
    expense,
    isCreator: true,
    currentUserId: 1,
  });
  assert.equal(creatorView.statusLabel, "SETTLED (₹0)");
  assert.equal(creatorView.badgeClass, "badge-neutral");
  assert.equal(creatorView.canMarkPaid, false);
  assert.equal(creatorView.canShowRemoveModalPaid, false);

  const memberView = getSplitDisplayState({
    split: zeroSplit,
    expense,
    isCreator: false,
    currentUserId: 2,
  });
  assert.equal(memberView.canRequestPay, false);
  assert.equal(memberView.isOutstandingDue, false);
});

test("positive unpaid, pending, and paid debtor shares expose exact allowed actions", () => {
  const expense = { id: 20, paidById: 1, amount: 1000 };
  const unpaidDebtorSplit = {
    id: 32,
    user: { id: 2, fullName: "Alice" },
    shareAmount: 600,
    paymentStatus: "UNPAID",
  };

  const creatorUnpaid = getSplitDisplayState({
    split: unpaidDebtorSplit,
    expense,
    isCreator: true,
    currentUserId: 1,
  });
  assert.equal(creatorUnpaid.statusLabel, "UNPAID");
  assert.equal(creatorUnpaid.canMarkPaid, true);
  assert.equal(creatorUnpaid.canShowRemoveModalPaid, true);
  assert.equal(creatorUnpaid.canRequestPay, false);

  const debtorUnpaid = getSplitDisplayState({
    split: unpaidDebtorSplit,
    expense,
    isCreator: false,
    currentUserId: 2,
  });
  assert.equal(debtorUnpaid.canRequestPay, true);
  assert.equal(debtorUnpaid.isOutstandingDue, true);

  const debtorPending = getSplitDisplayState({
    split: unpaidDebtorSplit,
    expense,
    pendingPayment: { id: 99, splitId: 32, status: "PENDING" },
    isCreator: false,
    currentUserId: 2,
  });
  assert.equal(debtorPending.statusLabel, "PENDING");
  assert.equal(debtorPending.badgeClass, "badge-warn");
  assert.equal(debtorPending.canRequestPay, false);
  assert.equal(debtorPending.isOutstandingDue, true);

  const paidDebtor = getSplitDisplayState({
    split: { ...unpaidDebtorSplit, paymentStatus: "PAID" },
    expense,
    isCreator: true,
    currentUserId: 1,
  });
  assert.equal(paidDebtor.statusLabel, "PAID");
  assert.equal(paidDebtor.badgeClass, "badge-ok");
  assert.equal(paidDebtor.canMarkPaid, false);
  assert.equal(paidDebtor.canRemoveFromSplits, false);
  assert.equal(paidDebtor.canShowRemoveModalPaid, false);
  assert.equal(paidDebtor.isOutstandingDue, false);
});

test("runPaymentDialogAction keeps dialog open with error and skips refresh on failure, refreshes on success", async () => {
  let closed = false;
  let refreshed = false;
  let errorShown = "";
  let splitStatus = "UNPAID";

  const failed = await runPaymentDialogAction({
    execute: async () => {
      const err = new Error("Bad Request");
      err.response = {
        data: { message: "Cannot record cash payment for the expense payer's own share" },
      };
      throw err;
    },
    onSuccess: () => {
      closed = true;
    },
    refresh: async () => {
      refreshed = true;
      splitStatus = "PAID";
    },
    onError: (msg) => {
      errorShown = msg;
    },
  });

  assert.equal(failed.ok, false);
  assert.equal(closed, false);
  assert.equal(refreshed, false);
  assert.equal(splitStatus, "UNPAID");
  assert.equal(
    errorShown,
    "Cannot record cash payment for the expense payer's own share"
  );

  errorShown = "";
  const succeeded = await runPaymentDialogAction({
    execute: async () => ({ status: "CONFIRMED", splitId: 32 }),
    onSuccess: () => {
      closed = true;
    },
    refresh: async () => {
      refreshed = true;
      splitStatus = "PAID";
    },
    onError: (msg) => {
      errorShown = msg;
    },
  });

  assert.equal(succeeded.ok, true);
  assert.equal(closed, true);
  assert.equal(refreshed, true);
  assert.equal(splitStatus, "PAID");
  assert.equal(errorShown, "");
});

test("GroupDetail and ConfirmDialog wire inline dialog errors and targeted payment refresh", () => {
  const groupDetailSource = fs.readFileSync(
    path.join(frontendRoot, "src", "pages", "GroupDetail.jsx"),
    "utf8"
  );
  const confirmDialogSource = fs.readFileSync(
    path.join(frontendRoot, "src", "components", "common", "ConfirmDialog.jsx"),
    "utf8"
  );

  assert.ok(confirmDialogSource.includes("{error && <p className=\"alert alert-error\">{error}</p>}"));
  assert.ok(groupDetailSource.includes("getSplitDisplayState"));
  assert.ok(groupDetailSource.includes("refreshPaymentData"));
  assert.ok(groupDetailSource.includes("error={cashError}"));
  assert.ok(groupDetailSource.includes("error={payError}"));
  assert.ok(groupDetailSource.includes("error={decisionError}"));
});
