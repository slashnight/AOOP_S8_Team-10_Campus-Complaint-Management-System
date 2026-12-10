import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { apiRequest, encryptSensitivePayload, setAuthSession } from '../api';

export default function ComplaintLogin() {
  const [form, setForm] = useState({ idNo: '', email: '', branch: '', password: '' });
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');
    setLoading(true);
    try {
      const bodyPayload = await encryptSensitivePayload({
        idNo: form.idNo.trim(),
        email: form.email.trim(),
        branch: form.branch.trim(),
        password: form.password,
      });
      setForm({ idNo: '', email: '', branch: '', password: '' });
      const res = await apiRequest('/auth/complaint/login', {
        method: 'POST',
        body: JSON.stringify(bodyPayload),
      });
      setAuthSession({ accessToken: res.accessToken, user: res.user });
      window.location.href = '/Complaint/Complaint-Dashboard.html';
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-screen bg-surface flex flex-col">
      <header className="h-16 border-b border-outline-variant/30 bg-surface-container/70 backdrop-blur-xl px-6 flex items-center justify-between">
        <Link to="/" className="flex items-center gap-3 text-on-surface hover:text-primary transition-colors">
          <div className="w-9 h-9 rounded-xl bg-primary text-on-primary font-bold flex items-center justify-center">CR</div>
          <span className="font-semibold text-lg">CampusResolve</span>
        </Link>
        <Link to="/" className="text-xs text-on-surface-variant hover:text-primary flex items-center gap-1">
          <span className="material-symbols-outlined text-[16px]">arrow_back</span> All Portals
        </Link>
      </header>

      <main className="flex-1 flex items-center justify-center p-6">
        <div className="w-full max-w-md bg-surface-container rounded-2xl border border-amber-400/30 p-8 shadow-2xl">
          <div className="flex items-center justify-between mb-6">
            <div>
              <span className="px-2.5 py-1 rounded-full bg-amber-400/15 text-amber-300 text-[11px] font-semibold uppercase tracking-wider">
                Complaint Staff — Login Only
              </span>
              <h1 className="text-2xl font-semibold text-on-surface mt-2">Technician &amp; Dispatch Login</h1>
              <p className="text-xs text-on-surface-variant mt-1">
                Authorized personnel only. Enter your Branch to access your branch&apos;s complaint queue.
              </p>
            </div>
            <div className="w-12 h-12 rounded-xl bg-amber-400/15 text-amber-300 flex items-center justify-center shrink-0">
              <span className="material-symbols-outlined text-[28px]">engineering</span>
            </div>
          </div>

          {error && (
            <div className="mb-4 p-3 rounded-xl bg-error-container/40 border border-error/40 text-error text-sm flex items-center gap-2">
              <span className="material-symbols-outlined text-[18px]">error</span>
              <span>{error}</span>
            </div>
          )}

          <form onSubmit={handleSubmit} autoComplete="off" className="space-y-4">
            <div>
              <label className="block text-xs text-on-surface-variant mb-1">ID No</label>
              <input
                type="text"
                required
                autoComplete="off"
                value={form.idNo}
                onChange={(e) => setForm({ ...form, idNo: e.target.value })}
                placeholder="Enter Staff ID"
                className="w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border border-outline-variant/40 focus:border-primary outline-none text-sm"
              />
            </div>
            <div>
              <label className="block text-xs text-on-surface-variant mb-1">Email</label>
              <input
                type="email"
                required
                autoComplete="off"
                value={form.email}
                onChange={(e) => setForm({ ...form, email: e.target.value })}
                placeholder="Enter Authorized Email"
                className="w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border border-outline-variant/40 focus:border-primary outline-none text-sm"
              />
            </div>
            <div>
              <label className="block text-xs text-on-surface-variant mb-1">Branch</label>
              <input
                type="text"
                required
                autoComplete="off"
                value={form.branch}
                onChange={(e) => setForm({ ...form, branch: e.target.value })}
                placeholder="e.g. Hyderabad, CSE, Vijayawada"
                className="w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border border-outline-variant/40 focus:border-primary outline-none text-sm"
              />
            </div>
            <div>
              <label className="block text-xs text-on-surface-variant mb-1">Password</label>
              <input
                type="password"
                required
                autoComplete="new-password"
                value={form.password}
                onChange={(e) => setForm({ ...form, password: e.target.value })}
                placeholder="••••••••"
                className="w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border border-outline-variant/40 focus:border-primary outline-none text-sm"
              />
            </div>
            <button
              type="submit"
              disabled={loading}
              className="w-full py-3 rounded-xl bg-primary text-on-primary font-semibold text-sm hover:opacity-95 transition-all flex items-center justify-center gap-2"
            >
              <span className="material-symbols-outlined text-[18px]">lock</span>
              {loading ? 'Decrypting & Verifying...' : 'Sign In to Branch Complaint Board'}
            </button>
          </form>

          <div className="mt-5 p-3 rounded-xl bg-surface-container-low border border-outline-variant/30 text-[11px] text-on-surface-variant flex items-center gap-2">
            <span className="material-symbols-outlined text-emerald-400 text-[16px]">verified_user</span>
            <span>Protected with RSA-2048 OAEP transport encryption, AES-256-GCM vault storage &amp; BCrypt-12 hashing.</span>
          </div>
        </div>
      </main>
    </div>
  );
}
