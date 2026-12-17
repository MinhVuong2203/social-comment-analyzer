import {
    HashRouter,
    Routes,
    Route,
    Navigate,
    Outlet
} from "react-router-dom";

import LoginPage from "../pages/LoginPage";
import AdminLoginPage from "../pages/AdminLoginPage";
import AdminDashboardPage from "../pages/AdminDashboardPage";
import AdminUsersPage from "../pages/AdminUsersPage";
import AdminSubscriptionsPage from "../pages/AdminSubscriptionsPage";
import AdminFeedbackPage from "../pages/AdminFeedbackPage";
import OverviewPage from "../pages/OverviewPage";
import CommentsPage from '../pages/CommentsPage';
import StatisticsPage from '../pages/StatisticsPage';
import PreCheckPage from '../pages/PreCheckPage';
import ProfilePage from '../pages/ProfilePage';
import SettingsPage from '../pages/SettingsPage';
import Header from '../components/layout/Header';
import { useAuth } from "../context/AuthContext";

function ProtectedRoute({ children }) {
    const { user, loading } = useAuth();

    if (loading) return <div style={{ color: '#94a3b8', padding: 20 }}>Loading...</div>;
    if (!user) return <Navigate to="/login" replace />;

    return children;
}

function hasValidAdminSession() {
    try {
        const raw = localStorage.getItem("admin_auth") || sessionStorage.getItem("admin_auth");
        if (!raw) return false;
        const parsed = JSON.parse(raw);
        return Boolean(parsed && typeof parsed === "object" && Object.keys(parsed).length > 0);
    } catch {
        return false;
    }
}

function AdminProtectedRoute({ children }) {
    if (!hasValidAdminSession()) {
        return <Navigate to="/admin/login" replace />;
    }
    return children;
}

function AppLayout() {
    return (
        <div style={{
            display: 'flex',
            flexDirection: 'column',
            height: '100%',
            overflow: 'hidden',
        }}>
            <Header />
            <div style={{ flex: 1, overflowY: 'auto', overflowX: 'hidden' }}>
                <Outlet />
            </div>
        </div>
    );
}

function AppRouter() {
    return (
        <HashRouter>
            <Routes>

                {/* Public & Admin routes*/}
                <Route path="/login" element={<LoginPage />} />
                <Route path="/admin/login" element={<AdminLoginPage />} />
                <Route path="/admin" element={<Navigate to="/admin/dashboard" replace />} />
                <Route path="/admin/dashboard" element={<AdminProtectedRoute><AdminDashboardPage /></AdminProtectedRoute>} />
                <Route path="/admin/users" element={<AdminProtectedRoute><AdminUsersPage /></AdminProtectedRoute>} />
                <Route path="/admin/subscriptions" element={<AdminProtectedRoute><AdminSubscriptionsPage /></AdminProtectedRoute>} />
                <Route path="/admin/feedback" element={<AdminProtectedRoute><AdminFeedbackPage /></AdminProtectedRoute>} />

                {/* Protected User App */}
                <Route element={
                    <ProtectedRoute>
                        <AppLayout />
                    </ProtectedRoute>
                }>
                    <Route path="/" element={<Navigate to="/overview" replace />} />
                    <Route path="/overview" element={<OverviewPage />} />
                    <Route path="/comments" element={<CommentsPage />} />
                    <Route path="/pre-check" element={<PreCheckPage />} />
                    <Route path="/statistics" element={<StatisticsPage />} />
                    <Route path="/profile" element={<ProfilePage />} />
                    <Route path="/settings" element={<SettingsPage />} />
                    <Route path="*" element={<Navigate to="/overview" replace />} />
                </Route>

            </Routes>
        </HashRouter>
    );
}

export default AppRouter;
