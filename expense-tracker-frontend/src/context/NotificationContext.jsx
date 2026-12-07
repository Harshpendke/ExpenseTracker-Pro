import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
} from "react";
import { useAuth } from "./AuthContext";
import {
  getNotifications,
  getUnreadNotificationCount,
  markAllNotificationsAsRead,
  markNotificationAsRead,
} from "../services/notificationService";

const NotificationContext = createContext(null);

export function NotificationProvider({ children }) {
  const { isAuthenticated, user } = useAuth();
  const [notifications, setNotifications] = useState([]);
  const [unreadCount, setUnreadCount] = useState(0);
  const [loading, setLoading] = useState(false);

  const refreshNotifications = useCallback(async () => {
    if (!isAuthenticated) {
      setNotifications([]);
      setUnreadCount(0);
      return;
    }

    setLoading(true);
    try {
      const [listRes, countRes] = await Promise.all([
        getNotifications(),
        getUnreadNotificationCount(),
      ]);
      const list = listRes.data || [];
      setNotifications(list);
      setUnreadCount(
        typeof countRes.data?.unreadCount === "number"
          ? countRes.data.unreadCount
          : list.filter((item) => !item.read).length
      );
    } catch {
      // Preserve existing state on transient errors
    } finally {
      setLoading(false);
    }
  }, [isAuthenticated]);

  useEffect(() => {
    refreshNotifications();
  }, [refreshNotifications, user?.id]);

  const markAsRead = useCallback(async (id) => {
    const response = await markNotificationAsRead(id);
    const updated = response.data;

    setNotifications((prev) => {
      const next = prev.map((item) =>
        item.id === id ? { ...item, ...updated, read: true } : item
      );
      setUnreadCount(next.filter((item) => !item.read).length);
      return next;
    });
  }, []);

  const markAllAsRead = useCallback(async () => {
    const response = await markAllNotificationsAsRead();
    const list = response.data || [];
    setNotifications(list);
    setUnreadCount(0);
  }, []);

  const value = useMemo(
    () => ({
      notifications,
      unreadCount,
      loading,
      refreshNotifications,
      markAsRead,
      markAllAsRead,
    }),
    [
      notifications,
      unreadCount,
      loading,
      refreshNotifications,
      markAsRead,
      markAllAsRead,
    ]
  );

  return (
    <NotificationContext.Provider value={value}>
      {children}
    </NotificationContext.Provider>
  );
}

export function useNotifications() {
  const context = useContext(NotificationContext);
  if (!context) {
    throw new Error(
      "useNotifications must be used within NotificationProvider"
    );
  }
  return context;
}
