import React, { useEffect } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import PortalHome from './pages/PortalHome';
import StudentTeacherAuth from './pages/StudentTeacherAuth';
import ComplaintLogin from './pages/ComplaintLogin';
import AdminTokenLogin from './pages/AdminTokenLogin';

function HtmlRedirect({ to }) {
  useEffect(() => {
    window.location.replace(to);
  }, [to]);
  return null;
}

export default function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<PortalHome />} />
        <Route path="/students" element={<StudentTeacherAuth key="STUDENT" role="STUDENT" />} />
        <Route path="/students/dashboard" element={<HtmlRedirect to="/Students/Students-Dashboard.html" />} />
        <Route path="/students/profile" element={<HtmlRedirect to="/Students/Profile.html" />} />
        <Route path="/teachers" element={<StudentTeacherAuth key="TEACHER" role="TEACHER" />} />
        <Route path="/teachers/dashboard" element={<HtmlRedirect to="/Teachers/Teachers-Dashboard.html" />} />
        <Route path="/teachers/profile" element={<HtmlRedirect to="/Teachers/Profile.html" />} />
        <Route path="/complaint" element={<ComplaintLogin />} />
        <Route path="/complaint/dashboard" element={<HtmlRedirect to="/Complaint/Complaint-Dashboard.html" />} />
        <Route path="/admin" element={<AdminTokenLogin />} />
        <Route path="/admin/dashboard" element={<HtmlRedirect to="/Admin/Admin-Dashboard.html" />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </BrowserRouter>
  );
}
