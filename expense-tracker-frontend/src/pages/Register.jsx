import { useState } from "react";
import { Link, Navigate, useNavigate } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import api from "../services/api";
import { getErrorMessage } from "../utils/format";

function Register() {
  const { isAuthenticated } = useAuth();
  const navigate = useNavigate();
  const [fullName, setFullName] = useState("");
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
      await api.post("/users/register", {
        fullName,
        email,
        password,
      });
      navigate("/", { replace: true });
    } catch (err) {
      setError(getErrorMessage(err, "Unable to register"));
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="auth-screen">
      <section className="auth-hero">
        <div>
          <p style={{ color: "#99f6e4" }}>ExpenseTracker-Pro</p>
          <h2>Create your account and start tracking real expenses.</h2>
        </div>
      </section>

      <section className="auth-panel">
        <div className="auth-card">
          <h3>Register</h3>
          <p className="muted">This uses the backend registration API.</p>

          {error && <p className="alert alert-error" style={{ marginTop: 16 }}>{error}</p>}

          <form onSubmit={handleSubmit} className="form-grid" style={{ marginTop: 20 }}>
            <div className="field">
              <label htmlFor="fullName">Full name</label>
              <input
                id="fullName"
                className="input"
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
                required
              />
            </div>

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

            <button type="submit" className="btn btn-primary" disabled={loading}>
              {loading ? "Creating account..." : "Register"}
            </button>
          </form>

          <p className="muted" style={{ marginTop: 16 }}>
            Already registered? <Link to="/">Sign in</Link>
          </p>
        </div>
      </section>
    </div>
  );
}

export default Register;
