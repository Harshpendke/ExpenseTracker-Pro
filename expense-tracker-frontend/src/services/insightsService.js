import api from "./api";

export const getSpendingInsights = (month) =>
  api.get("/insights/spending", month ? { params: { month } } : undefined);
