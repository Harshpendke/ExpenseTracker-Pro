import { useState } from "react";
import { Outlet } from "react-router-dom";
import { useAuth } from "../../context/AuthContext";
import NotificationBell from "./NotificationBell";
import Sidebar from "./Sidebar";
import ThemeToggle from "./ThemeToggle";

function AppLayout() {
  const { user } = useAuth();
  const [menuOpen, setMenuOpen] = useState(false);

  return (
    <div className="app-shell">
      <div
        className={`overlay ${menuOpen ? "show" : ""}`}
        onClick={() => setMenuOpen(false)}
      />
      <Sidebar open={menuOpen} onNavigate={() => setMenuOpen(false)} />

      <div className="main">
        <header className="topbar">
          <div className="topbar-left">
            <button
              type="button"
              className="btn btn-secondary menu-btn"
              onClick={() => setMenuOpen(true)}
            >
              Menu
            </button>
            <div>
              <strong>Welcome back</strong>
              <p className="muted">{user?.email}</p>
            </div>
          </div>

          <div className="topbar-actions">
            <ThemeToggle />
            <NotificationBell />
          </div>
        </header>
        <Outlet />
      </div>
    </div>
  );
}

export default AppLayout;
