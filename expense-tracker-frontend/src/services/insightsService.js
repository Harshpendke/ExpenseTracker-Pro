import api from "./api.js";
import { getLocalYearMonth } from "../utils/format.js";

const CACHE_TTL_MS = 5 * 60 * 1000;
const cachedInsights = new Map();
const inFlightInsights = new Map();

export function resolveInsightsMonth(month, now = new Date()) {
  if (typeof month === "string" && month.trim()) {
    return month.trim();
  }
  return getLocalYearMonth(now);
}

export function buildInsightsCacheKey(month, { token, now = new Date() } = {}) {
  const resolvedToken =
    token !== undefined
      ? token || "anon"
      : typeof localStorage !== "undefined"
        ? localStorage.getItem("token") || "anon"
        : "anon";
  return `${resolvedToken}:${resolveInsightsMonth(month, now)}`;
}

export function invalidateSpendingInsightsCache() {
  cachedInsights.clear();
}

if (typeof window !== "undefined") {
  window.addEventListener("et:financial-data-changed", invalidateSpendingInsightsCache);
}

export const getSpendingInsights = async (
  month,
  { refresh = false, now, token, client = api } = {}
) => {
  const currentDate = now instanceof Date ? now : new Date();
  const nowMs = now instanceof Date ? now.getTime() : Date.now();
  const resolvedMonth = resolveInsightsMonth(month, currentDate);
  const key = buildInsightsCacheKey(resolvedMonth, { token, now: currentDate });

  if (refresh) {
    cachedInsights.delete(key);
  } else {
    const cached = cachedInsights.get(key);
    if (cached && nowMs - cached.cachedAt < CACHE_TTL_MS) {
      return cached.response;
    }
  }

  const requestKey = `${key}:${refresh ? "refresh" : "normal"}`;
  const existing = inFlightInsights.get(requestKey);
  if (existing) {
    return existing;
  }

  const params = { month: resolvedMonth };
  if (refresh) params.refresh = true;

  const requestPromise = client
    .get("/insights/spending", { params })
    .then((response) => {
      const data = response?.data;
      if (data && !data.fallbackUsed) {
        cachedInsights.set(key, { response, cachedAt: nowMs });
      } else {
        cachedInsights.delete(key);
      }
      return response;
    })
    .finally(() => {
      inFlightInsights.delete(requestKey);
    });

  inFlightInsights.set(requestKey, requestPromise);
  return requestPromise;
};

export const askFinanceQuestion = (question, month, { now, client = api } = {}) => {
  const currentDate = now instanceof Date ? now : new Date();
  const resolvedMonth = resolveInsightsMonth(month, currentDate);
  return client.post("/insights/chat", { question, month: resolvedMonth });
};
