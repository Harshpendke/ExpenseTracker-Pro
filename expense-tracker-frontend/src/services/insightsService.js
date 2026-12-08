import api from "./api";

export const getSpendingInsights = (month) =>
  api.get("/insights/spending", month ? { params: { month } } : undefined);

export const askFinanceQuestion = (question, month) =>
  api.post("/insights/chat", month ? { question, month } : { question });
