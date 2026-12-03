import React, { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { apiRequest, setAuthSession } from '../api';

export default function AdminTokenLogin() {
  const navigate = useNavigate();
  const [tokenSerial, setTokenSerial] = useState('');
  const [tokenPasskey, setTokenPasskey] = useState('');
  const [tokenFileName, setTokenFileName] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const handleTokenFileUpload = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setError('');
    setTokenFileName(file.name);
    try {
      const content = await file.text();
      const parsed = JSON.parse(content);
      if (parsed.tokenSerial && parsed.tokenPasskey) {
        setTokenSerial(parsed.tokenSerial);
        setTokenPasskey(parsed.tokenPasskey);
      } else {
        setError('Invalid physical token file format.');
      }
    } catch {
      setError('Could not read physical token pass file (.token / .json).');
    }
  };

  const downloadSampleTokenPass = () => {
    const payload = JSON.stringify(
      {
        tokenSerial: 'CR-HW-TOKEN-2026-001',
        tokenPasskey: 'SOVEREIGN-KEY-9942-X9A7',
        hardwareLabel: 'YubiKey-5C NFC Hardware Pass #001',
      },
      null,
      2
    );
    const blob = new Blob([payload], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'admin-physical-pass.token';
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');
    setLoading(true);
    try {
      const res = await apiRequest('/auth/admin/token-login', {
        method: 'POST',
        body: JSON.stringify({ tokenSerial, tokenPasskey }),
      });
      setAuthSession({ accessToken: res.accessToken, user: res.user });
      window.location.href = '/Admin/Admin-Dashboard.html';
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
        <div className="w-full max-w-lg bg-surface-container rounded-2xl border border-error/40 p-8 shadow-2xl">
          <div className="flex items-center justify-between mb-6">
            <div>
              <span className="px-2.5 py-1 rounded-full bg-error/15 text-error text-[11px] font-semibold uppercase tracking-wider">
                Tier 1 Sovereign Clearance
              </span>
              <h1 className="text-2xl font-semibold text-on-surface mt-2">Physical Token Pass Required</h1>
              <p className="text-xs text-on-surface-variant mt-1">
                Admin access is locked behind a physical hardware token pass. Present your USB/NFC token keyfile or hardware passkey.
              </p>
            </div>
            <div className="w-12 h-12 rounded-xl bg-error/15 text-error flex items-center justify-center shrink-0">
              <span className="material-symbols-outlined text-[28px]">vpn_key</span>
            </div>
          </div>

          {error && (
            <div className="mb-4 p-3 rounded-xl bg-error-container/40 border border-error/40 text-error text-sm flex items-center gap-2">
              <span className="material-symbols-outlined text-[18px]">gpp_bad</span>
              <span>{error}</span>
            </div>
          )}

          <div className="mb-5">
            <label className="block border-2 border-dashed border-outline-variant/50 hover:border-primary/60 bg-surface-container-low rounded-xl p-4 text-center cursor-pointer transition-all">
              <input type="file" accept=".token,.key,.json" onChange={handleTokenFileUpload} className="hidden" />
              <span className="material-symbols-outlined text-primary text-[28px]">usb</span>
              <div className="text-sm font-medium text-on-surface mt-1">
                {tokenFileName ? `Loaded Token: ${tokenFileName}` : 'Insert / Upload Physical Token Pass (.token)'}
              </div>
              <div className="text-xs text-on-surface-variant mt-0.5">Or enter your hardware token serial &amp; passkey below</div>
            </label>
          </div>

          <form onSubmit={handleSubmit} className="space-y-4">
            <div>
              <label className="block text-xs text-on-surface-variant mb-1">Physical Token Serial</label>
              <input
                type="text"
                required
                value={tokenSerial}
                onChange={(e) => setTokenSerial(e.target.value)}
                placeholder="CR-HW-TOKEN-2026-001"
                className="w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border border-outline-variant/40 focus:border-primary outline-none text-sm font-mono"
              />
            </div>
            <div>
              <label className="block text-xs text-on-surface-variant mb-1">Hardware Token Passkey</label>
              <input
                type="password"
                required
                value={tokenPasskey}
                onChange={(e) => setTokenPasskey(e.target.value)}
                placeholder="SOVEREIGN-KEY-••••-••••"
                className="w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border border-outline-variant/40 focus:border-primary outline-none text-sm font-mono"
              />
            </div>
            <button
              type="submit"
              disabled={loading}
              className="w-full py-3 rounded-xl bg-error text-on-error font-semibold text-sm hover:opacity-95 transition-all flex items-center justify-center gap-2"
            >
              <span className="material-symbols-outlined text-[18px]">verified_user</span>
              {loading ? 'Verifying Hardware Token...' : 'Verify Physical Token & Unlock Admin Portal'}
            </button>
          </form>

          <div className="mt-5 p-3 rounded-xl bg-surface-container-low border border-outline-variant/30 text-xs text-on-surface-variant flex items-center justify-between gap-2">
            <div>
              <div className="font-semibold text-on-surface">Authorized Token #001</div>
              <div>Serial: <code className="text-primary">CR-HW-TOKEN-2026-001</code></div>
            </div>
            <button
              type="button"
              onClick={downloadSampleTokenPass}
              className="px-3 py-1.5 rounded-lg bg-surface-container-high hover:bg-surface-bright text-primary font-semibold shrink-0"
            >
              Download .token File
            </button>
          </div>
        </div>
      </main>
    </div>
  );
}
