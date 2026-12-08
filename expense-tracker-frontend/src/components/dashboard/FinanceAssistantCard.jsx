import { useState } from "react";
import EmptyState from "../common/EmptyState";
import ErrorState from "../common/ErrorState";
import LoadingState from "../common/LoadingState";
import { askFinanceQuestion } from "../../services/insightsService";
import { getErrorMessage } from "../../utils/format";

const SUGGESTED_QUESTIONS = [
  "Why did my expenses increase this month?",
  "Which category consumes most of my money?",
  "How can I save ₹2,000 next month?",
  "Am I spending too much on food?",
  "Compare my spending with last month.",
];

const MAX_QUESTION_LENGTH = 500;

function FinanceAssistantCard() {
  const [question, setQuestion] = useState("");
  const [messages, setMessages] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [lastFailedQuestion, setLastFailedQuestion] = useState("");

  const submitQuestion = async (rawText) => {
    const trimmed = String(rawText || "").trim();
    if (!trimmed) {
      setError("Please enter a financial question.");
      return;
    }
    if (trimmed.length > MAX_QUESTION_LENGTH) {
      setError(`Question must be ${MAX_QUESTION_LENGTH} characters or fewer.`);
      return;
    }

    setError("");
    setLastFailedQuestion("");
    setLoading(true);

    try {
      const response = await askFinanceQuestion(trimmed);
      const data = response.data;
      setMessages((prev) => [
        ...prev,
        {
          id: `${Date.now()}-q`,
          role: "user",
          text: trimmed,
        },
        {
          id: `${Date.now()}-a`,
          role: "assistant",
          text: data.answer,
          aiEnhanced: Boolean(data.aiEnhanced),
          fallbackUsed: Boolean(data.fallbackUsed),
          model: data.model,
          fallbackReason: data.fallbackReason,
          dataSourcesUsed: data.dataSourcesUsed || [],
        },
      ]);
      setQuestion("");
    } catch (err) {
      setLastFailedQuestion(trimmed);
      setError(getErrorMessage(err, "Unable to get an answer right now."));
    } finally {
      setLoading(false);
    }
  };

  const handleSubmit = (event) => {
    event.preventDefault();
    submitQuestion(question);
  };

  return (
    <section
      className="card insights-shell"
      aria-label="Conversational Finance Assistant"
    >
      <div className="page-header">
        <div>
          <div className="insights-heading-row">
            <h3 className="section-title" style={{ marginBottom: 0 }}>
              AI Finance Assistant
            </h3>
            <span className="badge badge-neutral">Your data only</span>
          </div>
          <p className="muted">
            Ask questions about your monthly expenses, categories, budgets, and
            saving goals.
          </p>
        </div>
        {messages.length > 0 && (
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={() => {
              setMessages([]);
              setError("");
              setLastFailedQuestion("");
            }}
            disabled={loading}
          >
            Clear chat
          </button>
        )}
      </div>

      <div className="assistant-chips" style={{ marginTop: 12 }}>
        {SUGGESTED_QUESTIONS.map((sample) => (
          <button
            key={sample}
            type="button"
            className="assistant-chip"
            disabled={loading}
            onClick={() => submitQuestion(sample)}
          >
            {sample}
          </button>
        ))}
      </div>

      <form onSubmit={handleSubmit} className="assistant-form">
        <div className="assistant-input-wrap">
          <input
            type="text"
            className="input"
            maxLength={MAX_QUESTION_LENGTH}
            placeholder="Ask e.g. Why did my expenses increase this month?"
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
            disabled={loading}
            aria-label="Financial question"
          />
          <span className="muted assistant-char-count">
            {question.length}/{MAX_QUESTION_LENGTH}
          </span>
        </div>
        <button
          type="submit"
          className="btn btn-primary"
          disabled={loading || !question.trim()}
        >
          {loading ? "Thinking..." : "Ask"}
        </button>
      </form>

      {loading && <LoadingState label="Consulting your financial data..." />}

      {error && (
        <ErrorState
          message={error}
          onRetry={
            lastFailedQuestion
              ? () => submitQuestion(lastFailedQuestion)
              : undefined
          }
        />
      )}

      {!loading && messages.length === 0 && !error ? (
        <EmptyState
          title="Ask your first finance question"
          message="Choose a suggested prompt above or type a question about your spending, budgets, or savings."
        />
      ) : (
        messages.length > 0 && (
          <div className="assistant-thread">
            {messages.map((item) => (
              <div
                key={item.id}
                className={`assistant-msg ${
                  item.role === "user" ? "assistant-msg-user" : "assistant-msg-ai"
                }`}
              >
                <div className="assistant-msg-meta">
                  <strong>
                    {item.role === "user" ? "You" : "Finance Assistant"}
                  </strong>
                  {item.role === "assistant" && (
                    <span
                      className={`badge ${
                        item.aiEnhanced
                          ? "badge-ok"
                          : item.fallbackUsed
                            ? "badge-warn"
                            : "badge-neutral"
                      }`}
                    >
                      {item.aiEnhanced
                        ? `Ollama · ${item.model || "AI"}`
                        : item.fallbackUsed
                          ? "Rule-based fallback"
                          : "Verified data"}
                    </span>
                  )}
                </div>
                <p>{item.text}</p>
                {item.role === "assistant" &&
                  item.fallbackUsed &&
                  item.fallbackReason && (
                    <p className="muted assistant-fallback-note">
                      {item.fallbackReason}
                    </p>
                  )}
                {item.role === "assistant" &&
                  Array.isArray(item.dataSourcesUsed) &&
                  item.dataSourcesUsed.length > 0 && (
                    <p className="muted assistant-sources">
                      Sources: {item.dataSourcesUsed.join(" · ")}
                    </p>
                  )}
              </div>
            ))}
          </div>
        )
      )}
    </section>
  );
}

export default FinanceAssistantCard;
