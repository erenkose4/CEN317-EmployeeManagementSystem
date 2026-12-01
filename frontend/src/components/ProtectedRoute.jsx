import { Navigate } from 'react-router-dom';

export default function ProtectedRoute({ currentUser, allowedRoles, children }) {
  if (!currentUser) {
    return <Navigate to="/login" replace />;
  }
  const userRoles = currentUser.rawRoles || (currentUser.roles || []).map((r) => r.name);
  if (allowedRoles && !allowedRoles.some((role) => userRoles.includes(role))) {
    return <Navigate to="/overview" replace />;
  }
  return children;
}
