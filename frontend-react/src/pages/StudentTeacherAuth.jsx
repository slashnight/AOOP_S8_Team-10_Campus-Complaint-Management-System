import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { apiRequest, setAuthSession } from '../api';

export default function StudentTeacherAuth({ role }) {
  const isStudent = role === 'STUDENT';
  const savedIdentifier = localStorage.getItem(`campusresolve_last_id_${role}`) || '';

  const [mode, setMode] = useState(savedIdentifier ? 'login' : 'register'); // 'login' | 'register'
  const [step, setStep] = useState('form'); // 'form' | 'mfa'
  const [showQrOnLogin, setShowQrOnLogin] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [fieldErrors, setFieldErrors] = useState({});
  const [info, setInfo] = useState('');

  // Registration fields
  const [regForm, setRegForm] = useState({
    name: '',
    rollNumber: '',
    branch: '',
    department: '',
    collegeEmail: '',
    phoneNumber: '',
    password: '',
    confirmPassword: '',
  });

  // Login fields
  const [loginForm, setLoginForm] = useState({
    identifier: savedIdentifier,
    password: '',
  });

  // MFA challenge state
  const [mfaChallenge, setMfaChallenge] = useState(null);
  const [mfaCode, setMfaCode] = useState('');

  const handleRegisterSubmit = async (e) => {
    e.preventDefault();
    setError('');
    setFieldErrors({});
    setInfo('');
    if (regForm.password.length < 6) {
      setError('Password must be at least 6 characters long.');
      return;
    }
    if (regForm.password !== regForm.confirmPassword) {
      setError('Password and Confirm Password do not match.');
      return;
    }
    setLoading(true);
    try {
      const res = await apiRequest('/auth/register', {
        method: 'POST',
        body: JSON.stringify({
          ...regForm,
          name: regForm.name.trim(),
          rollNumber: regForm.rollNumber.trim(),
          branch: regForm.branch.trim(),
          department: regForm.department.trim(),
          collegeEmail: regForm.collegeEmail.trim(),
          phoneNumber: regForm.phoneNumber.trim(),
          role,
        }),
      });
      localStorage.setItem(`campusresolve_last_id_${role}`, regForm.collegeEmail.trim());
      setMfaCode('');
      setMfaChallenge(res);
      setShowQrOnLogin(true);
      setInfo(res.message);
      setStep('mfa');
    } catch (err) {
      if (err?.details && typeof err.details === 'object') {
        setFieldErrors(err.details);
      }
      setError(err.message || 'Registration failed. Please check your details and try again.');
    } finally {
      setLoading(false);
    }
  };

  const handleLoginSubmit = async (e) => {
    e.preventDefault();
    setError('');
    setInfo('');
    setLoading(true);
    try {
      const res = await apiRequest('/auth/login', {
        method: 'POST',
        body: JSON.stringify({
          identifier: loginForm.identifier.trim(),
          password: loginForm.password,
          role,
        }),
      });
      localStorage.setItem(`campusresolve_last_id_${role}`, loginForm.identifier.trim());
      setMfaChallenge(res);
      setShowQrOnLogin(Boolean(res.enrollmentRequired));
      setInfo(res.message);
      setStep('mfa');
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  const handleMfaVerify = async (e) => {
    e.preventDefault();
    setError('');
    setLoading(true);
    try {
      const res = await apiRequest('/auth/mfa/verify', {
        method: 'POST',
        body: JSON.stringify({
          pendingToken: mfaChallenge.pendingToken,
          code: mfaCode.trim(),
        }),
      });
      if (res.user?.collegeEmail) {
        localStorage.setItem(`campusresolve_last_id_${role}`, res.user.collegeEmail);
      }
      setAuthSession({ accessToken: res.accessToken, user: res.user });
      window.location.href = isStudent
        ? '/Students/Students-Dashboard.html'
        : '/Teachers/Teachers-Dashboard.html';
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
        <div className="w-full max-w-xl bg-surface-container rounded-2xl border border-outline-variant/40 p-8 shadow-2xl">
          <div className="flex items-center justify-between mb-6">
            <div>
              <span className={`px-2.5 py-1 rounded-full text-[11px] font-semibold uppercase tracking-wider ${isStudent ? 'bg-primary/15 text-primary' : 'bg-tertiary/15 text-tertiary'
                }`}>
                {isStudent ? 'Student Front Page' : 'Teacher / Faculty Front Page'}
              </span>
              <h1 className="text-2xl font-semibold text-on-surface mt-2">
                {step === 'mfa'
                  ? 'Two-Factor Authenticator Verification'
                  : mode === 'register'
                    ? `${isStudent ? 'Student' : 'Teacher'} Registration`
                    : `${isStudent ? 'Student' : 'Teacher'} Sign In`}
              </h1>
            </div>
            <div className={`w-12 h-12 rounded-xl flex items-center justify-center ${isStudent ? 'bg-primary/15 text-primary' : 'bg-tertiary/15 text-tertiary'
              }`}>
              <span className="material-symbols-outlined text-[28px]">
                {step === 'mfa' ? 'qr_code_scanner' : isStudent ? 'school' : 'co_present'}
              </span>
            </div>
          </div>

          {error && (
            <div className="mb-4 p-3 rounded-xl bg-error-container/40 border border-error/40 text-error text-sm flex items-center gap-2">
              <span className="material-symbols-outlined text-[18px]">error</span>
              <span>{error}</span>
            </div>
          )}

          {info && (
            <div className="mb-4 p-3 rounded-xl bg-primary/10 border border-primary/30 text-primary text-sm flex items-center gap-2">
              <span className="material-symbols-outlined text-[18px]">verified_user</span>
              <span>{info}</span>
            </div>
          )}

          {step === 'form' && (
            <>
              <div className="grid grid-cols-2 gap-2 p-1 rounded-xl bg-surface-container-low mb-6">
                <button
                  type="button"
                  onClick={() => { setMode('login'); setError(''); setFieldErrors({}); setInfo(''); }}
                  className={`py-2 rounded-lg text-sm font-semibold transition-all cursor-pointer ${mode === 'login' ? 'bg-primary text-on-primary shadow' : 'text-on-surface-variant hover:text-on-surface'
                    }`}
                >
                  Login (Existing User)
                </button>
                <button
                  type="button"
                  onClick={() => { setMode('register'); setError(''); setFieldErrors({}); setInfo(''); }}
                  className={`py-2 rounded-lg text-sm font-semibold transition-all cursor-pointer ${mode === 'register' ? 'bg-primary text-on-primary shadow' : 'text-on-surface-variant hover:text-on-surface'
                    }`}
                >
                  Register (New User)
                </button>
              </div>

              {mode === 'register' ? (
                <form onSubmit={handleRegisterSubmit} autoComplete="off" className="space-y-4">
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div>
                      <label className="block text-xs text-on-surface-variant mb-1">Full Name</label>
                      <input
                        type="text"
                        required
                        value={regForm.name}
                        onChange={(e) => {
                          setRegForm({ ...regForm, name: e.target.value });
                          if (fieldErrors.name) setFieldErrors((prev) => ({ ...prev, name: undefined }));
                        }}
                        placeholder={isStudent ? 'Aarav Sharma' : 'Prof. Marcus Miller'}
                        className={`w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border outline-none text-sm ${
                          fieldErrors.name ? 'border-error ring-1 ring-error/40' : 'border-outline-variant/40 focus:border-primary'
                        }`}
                      />
                      {fieldErrors.name && (
                        <p className="mt-1 text-xs text-error flex items-center gap-1">
                          <span className="material-symbols-outlined text-[14px]">error</span>
                          <span>{fieldErrors.name}</span>
                        </p>
                      )}
                    </div>
                    <div>
                      <label className="block text-xs text-on-surface-variant mb-1">
                        {isStudent ? 'Roll Number' : 'Roll Number / Faculty ID'}
                      </label>
                      <input
                        type="text"
                        required
                        value={regForm.rollNumber}
                        onChange={(e) => {
                          setRegForm({ ...regForm, rollNumber: e.target.value });
                          if (fieldErrors.rollNumber) setFieldErrors((prev) => ({ ...prev, rollNumber: undefined }));
                        }}
                        placeholder={isStudent ? '22CS1045' : 'FAC-312'}
                        className={`w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border outline-none text-sm ${
                          fieldErrors.rollNumber ? 'border-error ring-1 ring-error/40' : 'border-outline-variant/40 focus:border-primary'
                        }`}
                      />
                      {fieldErrors.rollNumber && (
                        <p className="mt-1 text-xs text-error flex items-center gap-1">
                          <span className="material-symbols-outlined text-[14px]">error</span>
                          <span>{fieldErrors.rollNumber}</span>
                        </p>
                      )}
                    </div>
                    <div>
                      <label className="block text-xs text-on-surface-variant mb-1">Branch</label>
                      <input
                        type="text"
                        required
                        value={regForm.branch}
                        onChange={(e) => setRegForm({ ...regForm, branch: e.target.value })}
                        placeholder="Computer Science & Engg"
                        className="w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border border-outline-variant/40 focus:border-primary outline-none text-sm"
                      />
                    </div>
                    <div>
                      <label className="block text-xs text-on-surface-variant mb-1">Department</label>
                      <input
                        type="text"
                        required
                        value={regForm.department}
                        onChange={(e) => setRegForm({ ...regForm, department: e.target.value })}
                        placeholder="School of Computing"
                        className="w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border border-outline-variant/40 focus:border-primary outline-none text-sm"
                      />
                    </div>
                    <div>
                      <label className="block text-xs text-on-surface-variant mb-1">College Mail</label>
                      <input
                        type="email"
                        required
                        value={regForm.collegeEmail}
                        onChange={(e) => {
                          setRegForm({ ...regForm, collegeEmail: e.target.value });
                          if (fieldErrors.collegeEmail) setFieldErrors((prev) => ({ ...prev, collegeEmail: undefined }));
                        }}
                        placeholder={isStudent ? 'aarav@college.edu' : 'm.miller@college.edu'}
                        className={`w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border outline-none text-sm ${
                          fieldErrors.collegeEmail ? 'border-error ring-1 ring-error/40' : 'border-outline-variant/40 focus:border-primary'
                        }`}
                      />
                      {fieldErrors.collegeEmail && (
                        <p className="mt-1 text-xs text-error flex items-center gap-1">
                          <span className="material-symbols-outlined text-[14px]">error</span>
                          <span>{fieldErrors.collegeEmail}</span>
                        </p>
                      )}
                    </div>
                    <div>
                      <label className="block text-xs text-on-surface-variant mb-1">Phone Number</label>
                      <input
                        type="tel"
                        required
                        value={regForm.phoneNumber}
                        onChange={(e) => {
                          setRegForm({ ...regForm, phoneNumber: e.target.value });
                          if (fieldErrors.phoneNumber) setFieldErrors((prev) => ({ ...prev, phoneNumber: undefined }));
                        }}
                        placeholder="+91 9876543210"
                        className={`w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border outline-none text-sm ${
                          fieldErrors.phoneNumber ? 'border-error ring-1 ring-error/40' : 'border-outline-variant/40 focus:border-primary'
                        }`}
                      />
                      {fieldErrors.phoneNumber && (
                        <p className="mt-1 text-xs text-error flex items-center gap-1">
                          <span className="material-symbols-outlined text-[14px]">error</span>
                          <span>{fieldErrors.phoneNumber}</span>
                        </p>
                      )}
                    </div>
                    <div>
                      <label className="block text-xs text-on-surface-variant mb-1">Password</label>
                      <input
                        type="password"
                        required
                        value={regForm.password}
                        onChange={(e) => setRegForm({ ...regForm, password: e.target.value })}
                        placeholder="••••••••"
                        className="w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border border-outline-variant/40 focus:border-primary outline-none text-sm"
                      />
                    </div>
                    <div>
                      <label className="block text-xs text-on-surface-variant mb-1">Confirm Password</label>
                      <input
                        type="password"
                        required
                        value={regForm.confirmPassword}
                        onChange={(e) => setRegForm({ ...regForm, confirmPassword: e.target.value })}
                        placeholder="••••••••"
                        className="w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border border-outline-variant/40 focus:border-primary outline-none text-sm"
                      />
                    </div>
                  </div>
                  <button
                    type="submit"
                    disabled={loading}
                    className="w-full py-3 rounded-xl bg-primary text-on-primary font-semibold text-sm hover:opacity-95 transition-all flex items-center justify-center gap-2 cursor-pointer"
                  >
                    <span className="material-symbols-outlined text-[18px]">qr_code_2</span>
                    {loading ? 'Saving & Generating MFA QR Code...' : 'Register & Save Account'}
                  </button>
                </form>
              ) : (
                <form onSubmit={handleLoginSubmit} className="space-y-4">
                  <div>
                    <label className="block text-xs text-on-surface-variant mb-1">
                      College Mail, {isStudent ? 'Roll Number' : 'Faculty ID'}, or Phone Number
                    </label>
                    <input
                      type="text"
                      required
                      value={loginForm.identifier}
                      onChange={(e) => setLoginForm({ ...loginForm, identifier: e.target.value })}
                      placeholder={isStudent ? '22CS1045 or aarav@college.edu' : 'FAC-312 or m.miller@college.edu'}
                      className="w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border border-outline-variant/40 focus:border-primary outline-none text-sm"
                    />
                  </div>
                  <div>
                    <label className="block text-xs text-on-surface-variant mb-1">Password</label>
                    <input
                      type="password"
                      required
                      value={loginForm.password}
                      onChange={(e) => setLoginForm({ ...loginForm, password: e.target.value })}
                      placeholder="••••••••"
                      className="w-full bg-surface-container-high text-on-surface px-3.5 py-2.5 rounded-xl border border-outline-variant/40 focus:border-primary outline-none text-sm"
                    />
                  </div>
                  <button
                    type="submit"
                    disabled={loading}
                    className="w-full py-3 rounded-xl bg-primary text-on-primary font-semibold text-sm hover:opacity-95 transition-all flex items-center justify-center gap-2 cursor-pointer"
                  >
                    <span className="material-symbols-outlined text-[18px]">lock_open</span>
                    {loading ? 'Verifying Credentials...' : 'Sign In & Verify MFA'}
                  </button>
                </form>
              )}
            </>
          )}

          {step === 'mfa' && mfaChallenge && (
            <form onSubmit={handleMfaVerify} className="space-y-5">
              {mfaChallenge.qrCodeDataUrl && showQrOnLogin && (
                <div className="bg-surface-container-low border border-outline-variant/40 rounded-2xl p-5 flex flex-col items-center text-center">
                  <p className="text-xs text-on-surface-variant mb-3">
                    Scan this QR code using <strong>Google Authenticator</strong>, <strong>Microsoft Authenticator</strong>, or any TOTP app:
                  </p>
                  <div className="bg-white p-3 rounded-xl shadow-md">
                    <img src={mfaChallenge.qrCodeDataUrl} alt="MFA Authenticator QR Code" className="w-48 h-48" />
                  </div>
                  <div className="mt-3 text-xs text-on-surface-variant">
                    Manual setup key: <code className="px-2 py-0.5 rounded bg-surface-container-high text-primary font-mono">{mfaChallenge.manualSecret}</code>
                  </div>
                </div>
              )}

              {!mfaChallenge.enrollmentRequired && mfaChallenge.qrCodeDataUrl && (
                <div className="text-right">
                  <button
                    type="button"
                    onClick={() => setShowQrOnLogin(!showQrOnLogin)}
                    className="text-xs text-primary hover:underline cursor-pointer"
                  >
                    {showQrOnLogin ? 'Hide Authenticator QR Code' : 'Need to re-scan Authenticator QR Code?'}
                  </button>
                </div>
              )}

              <div>
                <label className="block text-xs text-on-surface-variant mb-1.5">
                  Enter 6-Digit Authenticator MFA Code
                </label>
                <input
                  type="text"
                  inputMode="numeric"
                  maxLength={8}
                  required
                  autoFocus
                  value={mfaCode}
                  onChange={(e) => setMfaCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                  placeholder="000000"
                  className="w-full text-center tracking-[0.5em] text-2xl font-mono bg-surface-container-high text-on-surface px-4 py-3 rounded-xl border border-primary/50 focus:border-primary outline-none"
                />
              </div>

              <div className="flex gap-3">
                <button
                  type="button"
                  onClick={() => { setStep('form'); setMfaCode(''); setError(''); }}
                  className="px-4 py-3 rounded-xl bg-surface-container-high text-on-surface-variant hover:text-on-surface text-sm font-medium cursor-pointer"
                >
                  Back
                </button>
                <button
                  type="submit"
                  disabled={loading || mfaCode.length !== 6}
                  className="flex-1 py-3 rounded-xl bg-tertiary text-on-tertiary font-semibold text-sm hover:opacity-95 transition-all disabled:opacity-50 cursor-pointer"
                >
                  {loading ? 'Verifying Code...' : 'Verify MFA & Open Dashboard'}
                </button>
              </div>
            </form>
          )}
        </div>
      </main>
    </div>
  );
}
