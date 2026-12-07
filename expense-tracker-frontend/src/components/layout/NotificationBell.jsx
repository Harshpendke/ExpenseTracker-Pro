import { useEffect, useRef, useState } from "react";
import { useNotifications } from "../../context/NotificationContext";
import { formatDateTime } from "../../utils/format";

function NotificationBell() {
  const {
    notifications,
    unreadCount,
    loading,
    refreshNotifications,
    markAsRead,
    markAllAsRead,
  } = useNotifications();

  const [open, setOpen] = useState(false);
  const [busyId, setBusyId] = useState(null);
  const [markingAll, setMarkingAll] = useState(false);
  const containerRef = useRef(null);

  useEffect(() => {
    if (!open) return;

    const handleOutsideClick = (event) => {
      if (
        containerRef.current &&
        !containerRef.current.contains(event.target)
      ) {
        setOpen(false);
      }
    };

    const handleKeyDown = (event) => {
      if (event.key === "Escape") {
        setOpen(false);
      }
    };

    document.addEventListener("mousedown", handleOutsideClick);
    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("mousedown", handleOutsideClick);
      document.removeEventListener("keydown", handleKeyDown);
    };
  }, [open]);

  const handleToggle = () => {
    const nextOpen = !open;
    setOpen(nextOpen);
    if (nextOpen) {
      refreshNotifications();
    }
  };

  const handleMarkAsRead = async (id) => {
    setBusyId(id);
    try {
      await markAsRead(id);
    } finally {
      setBusyId(null);
    }
  };

  const handleMarkAll = async () => {
    setMarkingAll(true);
    try {
      await markAllAsRead();
    } finally {
      setMarkingAll(false);
    }
  };

  return (
    <div className="notif-wrapper" ref={containerRef}>
      <button
        type="button"
        className="icon-btn notif-btn"
        onClick={handleToggle}
        aria-label={`Notifications${unreadCount > 0 ? ` (${unreadCount} unread)` : ""}`}
        aria-expanded={open}
      >
        <svg
          width="20"
          height="20"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="2"
          strokeLinecap="round"
          strokeLinejoin="round"
          aria-hidden="true"
        >
          <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" />
          <path d="M13.73 21a2 2 0 0 1-3.46 0" />
        </svg>
        {unreadCount > 0 && (
          <span className="notif-badge">
            {unreadCount > 99 ? "99+" : unreadCount}
          </span>
        )}
      </button>

      {open && (
        <div className="notif-panel" role="dialog" aria-label="Notifications">
          <div className="notif-panel-header">
            <div>
              <strong>Notifications</strong>
              <p className="muted notif-subtext">
                {unreadCount > 0
                  ? `${unreadCount} unread`
                  : "All caught up"}
              </p>
            </div>
            {unreadCount > 0 && (
              <button
                type="button"
                className="btn btn-ghost btn-sm"
                onClick={handleMarkAll}
                disabled={markingAll}
              >
                {markingAll ? "Updating..." : "Mark all read"}
              </button>
            )}
          </div>

          <div className="notif-list">
            {loading && notifications.length === 0 ? (
              <p className="notif-empty">Loading notifications...</p>
            ) : notifications.length === 0 ? (
              <p className="notif-empty">
                No budget alerts yet. Alerts appear at 80% and 100% of a budget.
              </p>
            ) : (
              notifications.map((item) => (
                <div
                  key={item.id}
                  className={`notif-item${item.read ? "" : " unread"}`}
                >
                  <div className="notif-item-top">
                    <span
                      className={`badge ${
                        item.type === "EXCEEDED"
                          ? "badge-danger"
                          : "badge-warn"
                      }`}
                    >
                      {item.type}
                    </span>
                    <span className="notif-time">
                      {formatDateTime(item.createdAt)}
                    </span>
                  </div>

                  <div className="notif-title">{item.title}</div>
                  <p className="notif-message">{item.message}</p>

                  {!item.read && (
                    <div className="notif-item-actions">
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        onClick={() => handleMarkAsRead(item.id)}
                        disabled={busyId === item.id}
                      >
                        {busyId === item.id ? "Marking..." : "Mark as read"}
                      </button>
                    </div>
                  )}
                </div>
              ))
            )}
          </div>
        </div>
      )}
    </div>
  );
}

export default NotificationBell;
