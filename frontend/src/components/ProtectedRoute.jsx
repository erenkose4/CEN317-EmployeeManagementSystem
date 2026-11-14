import React from 'react';
import { Navigate } from 'react-router-dom';

export default function ProtectedRoute({ currentUser, allowedRoles, children }) {
  // 1. Kullanıcı giriş yapmamışsa Login sayfasına yönlendir
  if (!currentUser) {
    return <Navigate to="/login" replace />;
  }

  // 2. Kullanıcının rolü izin verilen roller arasında yoksa ana sayfaya/yetkisiz sayfasına yönlendir
  if (allowedRoles && !allowedRoles.includes(currentUser.role)) {
    alert("Bu sayfaya erişim yetkiniz bulunmamaktadır!");
    return <Navigate to="/" replace />;
  }

  // 3. Şartlar sağlanıyorsa sayfayı göster
  return children;
}