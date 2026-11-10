import { useState } from "react";
import { Link, Navigate, useNavigate } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import api from "../services/api";
import { getErrorMessage } from "../utils/format";

function Login() {
  const { isAuthenticated, login } = useAuth();
  const navigate = useNavigate();

  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);

  if (isAuthenticated) {
    return <Navigate to="/dashboard" replace />;
  }

  const handleSubmit = async (event) => {
    event.preventDefault();
    setError("");
    setLoading(true);

    try {
      const response = await api.post("/users/login", {
        email,
        password,
      });

      console.log("LOGIN RESPONSE:", response.data);

      const {
        token,
        userId,
        email: loggedInEmail,
      } = response.data;

      login(token, {
        id: userId,
        email: loggedInEmail,
      });

      navigate("/dashboard");
    } catch (err) {
      setError(getErrorMessage(err, "Invalid email or password"));

      console.log(
        "LOGIN ERROR:",
        err.response?.data || err.message
      );
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="auth-screen">
      <section className="auth-hero">
        <div>
          <p className="muted" style={{ color: "#99f6e4" }}>
            ExpenseTracker-Pro
          </p>

          <h2>
            Track spending, budgets, and shared expenses in one place.
          </h2>
        </div>

        <p style={{ maxWidth: 420, color: "#cbd5e1" }}>
          Sign in with your backend account. Your JWT stays in this browser
          and is sent on every protected request.
        </p>
      </section>

      <section className="auth-panel">
        <div className="auth-card">
          <h3>Sign in</h3>

          <p className="muted">
            Use your existing ExpenseTracker-Pro account.
          </p>

          {error && (
            <p
              className="alert alert-error"
              style={{ marginTop: 16 }}
            >
              {error}
            </p>
          )}

          <form
            onSubmit={handleSubmit}
            className="form-grid"
            style={{ marginTop: 20 }}
          >
            <div className="field">
              <label htmlFor="email">Email</label>

              <input
                id="email"
                className="input"
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                required
              />
            </div>

            <div className="field">
              <label htmlFor="password">Password</label>

              <input
                id="password"
                className="input"
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                required
              />
            </div>

            <button
              type="submit"
              className="btn btn-primary"
              disabled={loading}
            >
              {loading ? "Signing in..." : "Login"}
            </button>
          </form>

          <p className="muted" style={{ marginTop: 16 }}>
            New here? <Link to="/register">Create an account</Link>
          </p>
        </div>
      </section>
    </div>
  );
}

export default Login;