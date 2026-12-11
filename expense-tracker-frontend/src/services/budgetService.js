import api from "./api.js";
import { getLocalYearMonth } from "../utils/format.js";

export const getBudgets = () => api.get("/budgets");

export const getBudgetById = (id) => api.get(`/budgets/${id}`);

export const createBudget = (payload) => api.post("/budgets", payload);

export const updateBudget = (id, payload) => api.put(`/budgets/${id}`, payload);

export const deleteBudget = (id) => api.delete(`/budgets/${id}`);

export const getBudgetSummary = (id, month, { now, client = api } = {}) => {
  const currentDate = now instanceof Date ? now : new Date();
  const resolvedMonth =
    typeof month === "string" && month.trim()
      ? month.trim()
      : getLocalYearMonth(currentDate);
  return client.get(`/budgets/${id}/summary`, { params: { month: resolvedMonth } });
};
