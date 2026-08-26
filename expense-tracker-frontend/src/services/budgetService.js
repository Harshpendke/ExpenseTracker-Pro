import api from "./api";

export const getBudgets = () => api.get("/budgets");

export const getBudgetById = (id) => api.get(`/budgets/${id}`);

export const createBudget = (payload) => api.post("/budgets", payload);

export const updateBudget = (id, payload) => api.put(`/budgets/${id}`, payload);

export const deleteBudget = (id) => api.delete(`/budgets/${id}`);

export const getBudgetSummary = (id) => api.get(`/budgets/${id}/summary`);
