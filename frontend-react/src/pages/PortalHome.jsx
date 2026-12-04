import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { apiRequest } from '../api';

const portals = [
  {
    title: 'Students Portal',
    subtitle: 'Register / Login with QR MFA',
    desc: 'Create an account with Roll Number, Branch, Department & College Mail, link Google or Microsoft Authenticator via QR code, and submit campus complaints.',
    to: '/students',
    icon: 'school',
    badge: 'MFA Protected',
    accent: 'border-primary/40 hover:border-primary',
    iconBg: 'bg-primary/15 text-primary',
  },
  {
    title: 'Teachers Portal',
    subtitle: 'Faculty Register / Login with QR MFA',
    desc: 'Faculty registration & sign-in with TOTP Authenticator QR verification to report classroom, lab, or AV equipment issues.',
    to: '/teachers',
    icon: 'co_present',
    badge: 'MFA Protected',
    accent: 'border-tertiary/40 hover:border-tertiary',
    iconBg: 'bg-tertiary/15 text-tertiary',
  },
  {
    title: 'Complaint Staff Portal',
    subtitle: 'Login Only (ID No, Email, Password)',
    desc: 'Authorized maintenance technicians & complaint dispatchers only. No self-registration. Manage assigned tickets, update statuses, and export logs.',
    to: '/complaint',
    icon: 'engineering',
    badge: 'Login Only',
    accent: 'border-amber-400/40 hover:border-amber-400',
    iconBg: 'bg-amber-400/15 text-amber-300',
  },
  {
    title: 'Admin Sovereign Portal',
    subtitle: 'Physical Token Pass Required',
    desc: 'Multi-campus executive operations, SLA monitoring, and audit governance. Requires a valid Physical Hardware Token Pass to unlock.',
    to: '/admin',
    icon: 'vpn_key',
    badge: 'Hardware Token',
    accent: 'border-error/40 hover:border-error',
    iconBg: 'bg-error/15 text-error',
  },
];

export default function PortalHome() {
  const [backendOnline, setBackendOnline] = useState(true);

  useEffect(() => {
    let active = true;
    const checkHealth = async () => {
      try {
        await apiRequest('/health', { method: 'GET' });
        if (active) setBackendOnline(true);
      } catch {
        if (active) setBackendOnline(false);
      }
    };
    checkHealth();
    const timer = setInterval(checkHealth, 5000);
    return () => { active = false; clearInterval(timer); };
  }, []);

  return (
    <div className="min-h-screen bg-surface flex flex-col">
      <header className="h-16 border-b border-outline-variant/30 bg-surface-container/70 backdrop-blur-xl px-6 flex items-center justify-between">
        <div className="flex items-center gap-3">
          <div className="w-9 h-9 rounded-xl bg-primary text-on-primary font-bold flex items-center justify-center">CR</div>
          <div>
            <div className="font-semibold text-lg text-on-surface leading-none">CampusResolve</div>
            <div className="text-[11px] text-on-surface-variant uppercase tracking-wider mt-0.5">Full-Stack Java Spring Boot + React</div>
          </div>
        </div>
        <div className="flex items-center gap-2 bg-surface-container-high px-3 py-1.5 rounded-xl text-xs">
          <span className={`w-2 h-2 rounded-full ${backendOnline ? 'bg-tertiary animate-pulse' : 'bg-amber-400 animate-ping'}`}></span>
          <span className="text-on-surface-variant uppercase tracking-wider">
            {backendOnline ? 'Java Backend Online • AES Vault Encrypted' : 'Connecting to Java Backend (Port 8080)...'}
          </span>
        </div>
      </header>

      <main className="flex-1 max-w-6xl w-full mx-auto px-6 py-12 flex flex-col justify-center">
        <div className="mb-10">
          <span className="px-3 py-1 rounded-full bg-primary/15 text-primary text-xs font-semibold uppercase tracking-wider">
            Campus Complaint Management System
          </span>
          <h1 className="text-3xl md:text-4xl font-semibold text-on-surface mt-4 tracking-tight">
            Select Your Access Portal
          </h1>
          <p className="text-on-surface-variant mt-2 max-w-2xl">
            Role-based access control powered by Java Spring Security, RFC 6238 TOTP MFA (Google &amp; Microsoft Authenticator), and Physical Token Pass verification.
          </p>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
          {portals.map((p) => (
            <Link
              key={p.to}
              to={p.to}
              className={`bg-surface-container rounded-2xl p-6 border ${p.accent} transition-all hover:bg-surface-container-high/60 shadow-lg flex flex-col justify-between gap-4 group`}
            >
              <div>
                <div className="flex items-center justify-between mb-4">
                  <div className={`w-12 h-12 rounded-xl ${p.iconBg} flex items-center justify-center`}>
                    <span className="material-symbols-outlined text-[26px]">{p.icon}</span>
                  </div>
                  <span className="px-2.5 py-1 rounded-lg bg-surface-container-high text-xs font-semibold text-on-surface-variant">
                    {p.badge}
                  </span>
                </div>
                <h2 className="text-xl font-semibold text-on-surface group-hover:text-primary transition-colors">{p.title}</h2>
                <div className="text-xs text-primary font-medium mt-0.5">{p.subtitle}</div>
                <p className="text-sm text-on-surface-variant mt-3 leading-relaxed">{p.desc}</p>
              </div>
              <div className="flex items-center gap-1.5 text-sm font-semibold text-primary pt-2">
                <span>Enter Portal</span>
                <span className="material-symbols-outlined text-[18px] group-hover:translate-x-1 transition-transform">arrow_forward</span>
              </div>
            </Link>
          ))}
        </div>
      </main>
    </div>
  );
}
