import api from "./api";

const CACHE_TTL_MS = 5 * 60 * 1000;
const cachedInsights = new Map();
const inFlightInsights = new Map();

function buildCacheKey(month) {
  const token =
    typeof localStorage !== "undefined" ? localStorage.getItem("token") || "anon" : "anon";
  return `${token}:${month || "current"}`;
}

export function invalidateSpendingInsightsCache() {
  cachedInsights.clear();
}

if (typeof window !== "undefined") {
  window.addEventListener("et:financial-data-changed", invalidateSpendingInsightsCache);
}

export const getSpendingInsights = async (month, { refresh = false } = {}) => {
  const key = buildCacheKey(month);

  if (refresh) {
    cachedInsights.delete(key);
  } else {
    const cached = cachedInsights.get(key);
    if (cached && Date.now() - cached.cachedAt < CACHE_TTL_MS) {
      return cached.response;
    }
  }

  const requestKey = `${key}:${refresh ? "refresh" : "normal"}`;
  const existing = inFlightInsights.get(requestKey);
  if (existing) {
    return existing;
  }

  const params = {};
  if (month) params.month = month;
  if (refresh) params.refresh = true;

  const requestPromise = api
    .get("/insights/spending", Object.keys(params).length > 0 ? { params } : undefined)
    .then((response) => {
      const data = response?.data;
      if (data && !data.fallbackUsed) {
        cachedInsights.set(key, { response, cachedAt: Date.now() });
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

export const askFinanceQuestion = (question, month) =>
  api.post("/insights/chat", month ? { question, month } : { question });
