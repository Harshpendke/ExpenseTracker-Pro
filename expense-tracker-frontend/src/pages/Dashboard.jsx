import { useEffect, useState } from "react";
import api from "../services/api";
import { useAuth } from "../context/AuthContext";

function Dashboard() {

  const { user, logout } = useAuth();

  const [expenses, setExpenses] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {

    const fetchExpenses = async () => {

      try {

        const response = await api.get("/expenses");

        setExpenses(response.data);

      } catch (error) {

        setError("Failed to load expenses");

      } finally {

        setLoading(false);
      }
    };

    fetchExpenses();

  }, []);

  if (loading) {
    return <p>Loading expenses...</p>;
  }

  return (
    <div>

      <h1>ExpenseTracker-Pro</h1>

      <h2>Welcome, {user?.email}</h2>

      <button onClick={logout}>
        Logout
      </button>

      <hr />

      <h2>Recent Expenses</h2>

      {error && <p>{error}</p>}

      {expenses.length === 0 ? (
        <p>No expenses found.</p>
      ) : (

        expenses.map((expense) => (

          <div key={expense.id}>

            <h3>{expense.title}</h3>

            <p>Amount: ₹{expense.amount}</p>

            <p>Category: {expense.category}</p>

            <p>{expense.description}</p>

            <p>Date: {expense.date}</p>

            <hr />

          </div>

        ))
      )}

    </div>
  );
}

export default Dashboard;