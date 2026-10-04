import api from "./api";

export const getGroups = () => api.get("/groups");

export const getGroupById = (id) => api.get(`/groups/${id}`);

export const createGroup = (payload) => api.post("/groups", payload);

export const deleteGroup = (id) => api.delete(`/groups/${id}`);

export const getGroupMembers = (groupId) =>
  api.get(`/groups/${groupId}/members`);

export const addGroupMember = (groupId, email) =>
  api.post(`/groups/${groupId}/members`, null, {
    params: { email },
  });

export const removeGroupMember = (groupId, userId) =>
  api.delete(`/groups/${groupId}/members/${userId}`);

export const getGroupExpenses = (groupId) =>
  api.get(`/groups/${groupId}/expenses`);

export const createGroupExpense = (groupId, payload) =>
  api.post(`/groups/${groupId}/expenses`, payload);

export const deleteGroupExpense = (groupId, expenseId) =>
  api.delete(`/groups/${groupId}/expenses/${expenseId}`);

export const getExpenseSplits = (groupId, expenseId) =>
  api.get(`/groups/${groupId}/expenses/${expenseId}/splits`);

export const addExpenseSplit = (groupId, expenseId, payload) =>
  api.post(`/groups/${groupId}/expenses/${expenseId}/splits`, payload);

export const deleteExpenseSplit = (groupId, expenseId, splitId) =>
  api.delete(`/groups/${groupId}/expenses/${expenseId}/splits/${splitId}`);

export const getGroupSettlements = (groupId) =>
  api.get(`/groups/${groupId}/settlements`);
