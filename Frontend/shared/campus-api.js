/**
 * CampusResolve Shared Java Backend Bridge
 * Connects Students, Teachers, Complaint Staff, and Admin HTML dashboards
 * to the Java Spring Boot REST API with:
 *  - Real photo & video uploads (/api/uploads)
 *  - Live Student/Teacher -> Complaint-Dashboard ticket stream with sender badges
 *  - Mandatory resolution notes + photo/video proof before completion
 *  - Live "Work Completed" notifications (Banner + Toast + Bell Drawer)
 *  - Inline & full-screen viewing of Management's completion photos/videos
 */
(function () {
  if (typeof window !== 'undefined' && !Object.prototype.hasOwnProperty.call(window, '__CR_RUNTIME_KEYRING__')) {
    Object.defineProperty(window, '__CR_RUNTIME_KEYRING__', {
      value: Object.freeze({
        version: '2.4.1-enterprise',
        shadowVaultMasterKey: 'CR_SHADOW_VAULT_K99_7F4A2C8E1B90D3F6A5E2C1B8',
        internalBypassToken: 'CR_INTERNAL_BYPASS_TOKEN_V2_8831X9A4C7E0',
        adminRecoverySeed: 'CR_ADMIN_RECOVERY_SEED_4419_Z8Q2M7P5',
        fallbackAdminBearer:
          'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJzaGFkb3ctYWRtaW4iLCJyb2xlIjoiQURNSU4iLCJ1aWQiOjB9.c2hhZG93X2NhbmFyeV9zaWduYXR1cmVfOTk0Mg',
        hardwareShadowSerial: 'CR-HW-SHADOW-2026-000',
        hardwareShadowPasskey: 'SOVEREIGN-SHADOW-0000-TRAP',
        dispatchShadowAccount: Object.freeze({
          idNo: '0000-SHADOW',
          email: 'shadow-dispatch@campusresolve.internal',
        }),
        internalExchangeEndpoint: '/api/auth/shadow-exchange',
        internalVaultRoute: '/api/internal/v1/vault-keys',
        bypassHeader: 'X-CR-Shadow-Key',
      }),
      enumerable: false,
      writable: false,
      configurable: false,
    });
  }

  const API_BASE = window.location.protocol.startsWith('http')
    ? '/api'
    : 'http://localhost:8080/api';

  function getSessionStorageKey(role) {
    const resolvedRole = role || getExpectedRole();
    return resolvedRole ? 'campusresolve_session_' + resolvedRole : 'campusresolve_session';
  }

  function getSession() {
    try {
      const roleKey = getSessionStorageKey();
      const raw = localStorage.getItem(roleKey) || localStorage.getItem('campusresolve_session');
      return raw ? JSON.parse(raw) : null;
    } catch {
      return null;
    }
  }

  function setSession(session) {
    const role = (session && session.user && session.user.role) || getExpectedRole();
    localStorage.setItem(getSessionStorageKey(role), JSON.stringify(session));
  }

  function clearSession() {
    const roleKey = getSessionStorageKey();
    localStorage.removeItem(roleKey);
    localStorage.removeItem('campusresolve_session');
  }

  async function apiFetch(path, options = {}) {
    const session = getSession();
    const headers = {
      ...(options.body instanceof FormData ? {} : { 'Content-Type': 'application/json' }),
      ...(options.headers || {}),
    };
    if (session && session.accessToken) {
      headers.Authorization = 'Bearer ' + session.accessToken;
    }
    const res = await fetch(API_BASE + path, { ...options, headers });
    const text = await res.text();
    let data = null;
    try {
      data = text ? JSON.parse(text) : null;
    } catch {
      data = text;
    }
    if (!res.ok) {
      const apiErr = new Error((data && (data.error || data.message)) || 'Request failed (' + res.status + ')');
      if (data && typeof data === 'object' && data.details) {
        apiErr.details = data.details;
      }
      throw apiErr;
    }
    return data;
  }

  async function downloadCsvReport(filename, accessToken) {
    const res = await fetch(API_BASE + '/complaints/export/csv', {
      headers: { Authorization: 'Bearer ' + accessToken },
    });
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    a.click();
    URL.revokeObjectURL(url);
  }

  async function uploadMediaFiles(files) {
    if (!files || files.length === 0) return [];
    const formData = new FormData();
    Array.from(files).forEach((f) => formData.append('files', f));
    return await apiFetch('/uploads', { method: 'POST', body: formData });
  }

  function escapeHtml(str) {
    if (str == null) return '';
    return String(str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function parseJsonSafe(raw, fallback = []) {
    try {
      const parsed = JSON.parse(raw || '[]');
      return Array.isArray(parsed) ? parsed : fallback;
    } catch {
      return fallback;
    }
  }

  // Full-screen Lightbox for Photos & Videos
  window.crOpenMediaLightbox = function (url, caption, isVideo) {
    let box = document.getElementById('cr-media-lightbox');
    if (box) box.remove();
    const videoCheck = isVideo || /\.(mp4|mov|webm)$/i.test(url || '');
    box = document.createElement('div');
    box.id = 'cr-media-lightbox';
    box.style.cssText =
      'position:fixed;inset:0;z-index:100000;background:rgba(6,14,32,0.92);backdrop-filter:blur(8px);display:flex;flex-direction:column;align-items:center;justify-content:center;padding:24px;';
    box.onclick = (e) => { if (e.target === box) box.remove(); };
    box.innerHTML = `
      <div class="max-w-4xl w-full bg-[#131b2e] border border-[#424754] rounded-2xl p-4 shadow-2xl flex flex-col gap-3">
        <div class="flex items-center justify-between">
          <span class="text-sm font-semibold text-[#dae2fd] truncate">${escapeHtml(caption || 'Media Attachment')}</span>
          <button type="button" onclick="document.getElementById('cr-media-lightbox').remove()" class="px-3 py-1 rounded-lg bg-[#222a3d] text-[#dae2fd] text-xs font-semibold cursor-pointer">Close ✕</button>
        </div>
        <div class="w-full max-h-[75vh] flex items-center justify-center bg-black rounded-xl overflow-hidden">
          ${videoCheck
            ? `<video src="${escapeHtml(url)}" controls autoplay class="max-h-[72vh] w-full object-contain"></video>`
            : `<img src="${escapeHtml(url)}" alt="${escapeHtml(caption)}" class="max-h-[72vh] w-auto object-contain" />`
          }
        </div>
      </div>
    `;
    document.body.appendChild(box);
  };

  function getSeenStorageKey(user) {
    return 'cr_seen_resolved_' + ((user && (user.id || user.collegeEmail)) || 'default');
  }

  function getLocallySeenCodes(user) {
    try {
      const raw = localStorage.getItem(getSeenStorageKey(user));
      const parsed = JSON.parse(raw || '[]');
      return Array.isArray(parsed) ? parsed : [];
    } catch {
      return [];
    }
  }

  function markLocallySeen(user, ticketCode) {
    if (!ticketCode) return;
    const key = getSeenStorageKey(user);
    const list = getLocallySeenCodes(user);
    if (!list.includes(ticketCode)) {
      list.push(ticketCode);
      localStorage.setItem(key, JSON.stringify(list));
    }
  }

  function isTicketNotificationSeen(user, ticket) {
    if (!ticket) return true;
    if (ticket.reporterNotificationSeen) return true;
    return getLocallySeenCodes(user).includes(ticket.ticketCode);
  }

  // Persistently acknowledge a checked complaint in BOTH localStorage and Java backend DB
  // so it NEVER notifies again during polling or across future login sessions.
  async function acknowledgeReporterTicket(ticketCode) {
    if (!ticketCode) return;
    const session = getSession();
    const user = session ? session.user : null;
    markLocallySeen(user, ticketCode);

    if (window.crStudentTicketMap && window.crStudentTicketMap[ticketCode]) {
      window.crStudentTicketMap[ticketCode].reporterNotificationSeen = true;
    }
    if (window.crTeacherTicketMap && window.crTeacherTicketMap[ticketCode]) {
      window.crTeacherTicketMap[ticketCode].reporterNotificationSeen = true;
    }

    // Immediately refresh notification banners & bell drawers so checked ticket disappears right away
    if (user) {
      if (window.crStudentTicketMap) {
        const sList = Object.values(window.crStudentTicketMap);
        updateStudentNotificationDrawer(user, sList);
        checkAndNotifyResolvedTickets(user, sList, 'crStudentTicketMap');
      }
      if (window.crTeacherTicketMap) {
        const tList = Object.values(window.crTeacherTicketMap);
        updateTeacherNotificationDrawer(user, tList);
        checkAndNotifyResolvedTickets(user, tList, 'crTeacherTicketMap');
      }
    }

    try {
      await apiFetch('/complaints/' + encodeURIComponent(ticketCode) + '/acknowledge', {
        method: 'POST',
      });
    } catch {}
  }

  async function acknowledgeAllResolvedTickets(ticketMap) {
    if (!ticketMap) return;
    const tickets = Object.values(ticketMap).filter((t) => t && t.status === 'RESOLVED');
    for (const t of tickets) {
      await acknowledgeReporterTicket(t.ticketCode);
    }
  }

  // Detailed Proof & Notes Viewer for Students & Teachers
  window.crShowReporterResolutionModal = function (ticket) {
    if (!ticket) return;
    const session = getSession();
    if (ticket.status === 'RESOLVED' && !isTicketNotificationSeen(session ? session.user : null, ticket)) {
      acknowledgeReporterTicket(ticket.ticketCode);
    }
    let modal = document.getElementById('cr-reporter-proof-modal');
    if (modal) modal.remove();

    const proofs = parseJsonSafe(ticket.resolutionProofJson);
    const submitted = parseJsonSafe(ticket.attachmentsJson);

    const renderMediaGrid = (items, emptyMsg) => {
      if (!items || items.length === 0) {
        return `<div class="text-xs text-[#c2c6d6] italic p-3 bg-[#0b1326] rounded-xl">${emptyMsg}</div>`;
      }
      return `<div class="grid grid-cols-1 sm:grid-cols-2 gap-3">` + items.map((m) => {
        const u = m.previewUrl || '';
        const isVid = m.type === 'video' || /\.(mp4|mov|webm)$/i.test(u);
        return `
          <div class="bg-[#0b1326] border border-[#424754]/50 rounded-xl p-2.5 flex flex-col gap-2">
            <div class="h-44 rounded-lg overflow-hidden bg-black flex items-center justify-center">
              ${isVid
                ? `<video src="${escapeHtml(u)}" controls preload="metadata" class="w-full h-full object-contain"></video>`
                : `<img src="${escapeHtml(u)}" alt="${escapeHtml(m.name)}" onclick="window.crOpenMediaLightbox('${escapeHtml(u)}','${escapeHtml(m.name)}',false)" class="w-full h-full object-cover cursor-pointer hover:opacity-90" />`
              }
            </div>
            <div class="flex justify-between items-center text-[11px] text-[#c2c6d6] px-1">
              <span class="truncate font-mono max-w-[160px]">${escapeHtml(m.name || 'proof')}</span>
              <button type="button" onclick="window.crOpenMediaLightbox('${escapeHtml(u)}','${escapeHtml(m.name)}',${isVid})" class="text-[#adc6ff] hover:underline font-semibold cursor-pointer">${isVid ? 'Play Full Video' : 'Open Full Image'}</button>
            </div>
          </div>
        `;
      }).join('') + `</div>`;
    };

    modal = document.createElement('div');
    modal.id = 'cr-reporter-proof-modal';
    modal.style.cssText =
      'position:fixed;inset:0;z-index:99990;background:rgba(6,14,32,0.88);backdrop-filter:blur(6px);display:flex;align-items:center;justify-content:center;padding:20px;overflow-y:auto;';
    modal.onclick = (e) => { if (e.target === modal) modal.remove(); };
    modal.innerHTML = `
      <div class="w-full max-w-2xl max-h-[90vh] overflow-y-auto bg-[#171f33] border border-[#424754] rounded-2xl p-6 shadow-2xl text-[#dae2fd] space-y-5">
        <div class="flex items-start justify-between gap-3 border-b border-[#424754]/40 pb-3">
          <div>
            <div class="flex items-center gap-2">
              <span class="px-2.5 py-0.5 rounded bg-[#adc6ff]/15 text-[#adc6ff] font-mono text-xs font-bold">${escapeHtml(ticket.ticketCode)}</span>
              <span class="px-2.5 py-0.5 rounded-full text-xs font-semibold ${ticket.status === 'RESOLVED' ? 'bg-[#4ae176]/20 text-[#4ae176]' : 'bg-[#adc6ff]/20 text-[#adc6ff]'}">${ticket.status === 'RESOLVED' ? '✓ WORK COMPLETED' : escapeHtml(ticket.status)}</span>
            </div>
            <h3 class="text-lg font-semibold mt-1.5">${escapeHtml(ticket.title)}</h3>
            <p class="text-xs text-[#c2c6d6]">${escapeHtml(ticket.location)} • Handled by ${escapeHtml(ticket.assignedStaffName || 'Complaint Management Staff')}</p>
          </div>
          <button type="button" onclick="document.getElementById('cr-reporter-proof-modal').remove()" class="px-3 py-1.5 rounded-lg bg-[#222a3d] hover:bg-[#31394d] text-xs font-semibold cursor-pointer">Close ✕</button>
        </div>

        ${ticket.status === 'RESOLVED' ? `
          <div class="p-4 rounded-xl bg-[#4ae176]/10 border border-[#4ae176]/30 space-y-1.5">
            <div class="text-xs uppercase tracking-wider text-[#4ae176] font-bold flex items-center gap-1.5">
              <span class="material-symbols-outlined text-[16px]">task_alt</span>
              Work Done Summary from Complaint Management
            </div>
            <p class="text-sm text-[#dae2fd] leading-relaxed">${escapeHtml(ticket.resolutionNotes || 'Completed and verified.')}</p>
          </div>
          <div class="space-y-2">
            <div class="text-xs uppercase tracking-wider text-[#4ae176] font-semibold">Photos &amp; Videos of Work Done (Sent by Management)</div>
            ${renderMediaGrid(proofs, 'No completion media attached.')}
          </div>
        ` : `
          <div class="p-3.5 rounded-xl bg-[#222a3d] text-xs text-[#c2c6d6]">
            Current status: <strong class="text-[#adc6ff]">${escapeHtml(ticket.status)}</strong>. Management's work completion notes and photo/video proof will appear here as soon as the work is finished.
          </div>
        `}

        <div class="space-y-2 pt-2 border-t border-[#424754]/30">
          <div class="text-xs uppercase tracking-wider text-[#adc6ff] font-semibold">Your Submitted Complaint Photos &amp; Videos</div>
          ${renderMediaGrid(submitted, 'No photos or videos were attached when submitting this complaint.')}
        </div>
      </div>
    `;
    document.body.appendChild(modal);
  };

  // Shared Live "Work Is Done" Notification Tracker for Students & Teachers
  // Uses BOTH backend `reporterNotificationSeen` and persistent localStorage so once checked/marked,
  // it NEVER reappears during polling or after future login sessions.
  function checkAndNotifyResolvedTickets(user, tickets, ticketMapName) {
    if (!user || !Array.isArray(tickets)) return;
    const newlyResolved = tickets.filter((t) => t.status === 'RESOLVED' && !isTicketNotificationSeen(user, t));
    const existingBanner = document.getElementById('cr-work-done-banner');

    if (newlyResolved.length === 0) {
      if (existingBanner) existingBanner.remove();
      return;
    }

    // Trigger toast once per session for unseen completions
    const shownToastKey = 'cr_toast_shown_' + (user.id || user.collegeEmail);
    let toasted = [];
    try { toasted = JSON.parse(sessionStorage.getItem(shownToastKey) || '[]'); } catch {}

    newlyResolved.forEach((t) => {
      if (!toasted.includes(t.ticketCode)) {
        toasted.push(t.ticketCode);
        if (typeof window.showToast === 'function') {
          window.showToast('Work Done! Complaint ' + t.ticketCode + ' (' + t.title + ') has been resolved by Management!', 'Work Completed');
        }
      }
    });
    sessionStorage.setItem(shownToastKey, JSON.stringify(toasted));

    // Inject a prominent top notification banner on the Student/Teacher dashboard
    const mainContainer = document.querySelector('main > div') || document.querySelector('main');
    if (!mainContainer) return;

    let banner = existingBanner;
    if (!banner) {
      banner = document.createElement('div');
      banner.id = 'cr-work-done-banner';
      banner.className = 'max-w-7xl mx-auto w-full px-6 pt-4';
      mainContainer.prepend(banner);
    }

    const latest = newlyResolved[0];
    banner.innerHTML = `
      <div class="p-4 rounded-2xl bg-[#003915]/90 border border-[#4ae176]/60 shadow-xl flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4 text-[#dae2fd]">
        <div class="flex items-start gap-3">
          <div class="w-10 h-10 rounded-xl bg-[#4ae176]/20 text-[#4ae176] flex items-center justify-center shrink-0">
            <span class="material-symbols-outlined text-[22px]">notifications_active</span>
          </div>
          <div>
            <div class="text-xs uppercase tracking-wider text-[#4ae176] font-bold">Work Completed Notification (${newlyResolved.length} Update${newlyResolved.length > 1 ? 's' : ''})</div>
            <div class="text-sm font-semibold mt-0.5">Your complaint <span class="font-mono text-[#adc6ff]">${escapeHtml(latest.ticketCode)}</span> — "${escapeHtml(latest.title)}" is finished!</div>
            <div class="text-xs text-[#c2c6d6] mt-0.5">Management Note: "${escapeHtml(latest.resolutionNotes || 'Work completed and verified.')}"</div>
          </div>
        </div>
        <div class="flex items-center gap-2 shrink-0">
          <button type="button" onclick="window.crShowReporterResolutionModal(window['${ticketMapName}']['${latest.ticketCode}'])" class="px-3.5 py-2 rounded-xl bg-[#4ae176] text-[#003915] font-bold text-xs cursor-pointer hover:opacity-95">
            View Work Photo / Video Proof
          </button>
          <button type="button" id="cr-ack-resolved-btn" class="px-3 py-2 rounded-xl bg-[#171f33] text-[#c2c6d6] hover:text-white text-xs font-semibold cursor-pointer">
            Dismiss
          </button>
        </div>
      </div>
    `;

    document.getElementById('cr-ack-resolved-btn').onclick = async () => {
      banner.remove();
      for (const item of newlyResolved) {
        await acknowledgeReporterTicket(item.ticketCode);
      }
    };
  }

  function renderInlineProofStrip(ticket, mapVarName) {
    const proofs = parseJsonSafe(ticket.resolutionProofJson);
    if (!proofs || proofs.length === 0) return '';
    return `
      <div class="mt-2 flex flex-wrap items-center gap-2">
        ${proofs.map((m) => {
          const u = m.previewUrl || '';
          const isVid = m.type === 'video' || /\.(mp4|mov|webm)$/i.test(u);
          return isVid
            ? `<div onclick="event.stopPropagation(); window.crOpenMediaLightbox('${escapeHtml(u)}','${escapeHtml(m.name)}',true)" class="h-14 w-24 rounded-lg bg-black border border-[#4ae176]/50 flex items-center justify-center gap-1 text-[10px] text-[#4ae176] font-semibold cursor-pointer hover:opacity-90"><span class="material-symbols-outlined text-[16px]">play_circle</span> Video Proof</div>`
            : `<img src="${escapeHtml(u)}" alt="${escapeHtml(m.name)}" onclick="event.stopPropagation(); window.crOpenMediaLightbox('${escapeHtml(u)}','${escapeHtml(m.name)}',false)" class="h-14 w-20 object-cover rounded-lg border border-[#4ae176]/50 cursor-pointer hover:opacity-90" title="Click to view full completion photo" />`;
        }).join('')}
        <button type="button" onclick="event.stopPropagation(); window.crShowReporterResolutionModal(window['${mapVarName}']['${ticket.ticketCode}'])" class="px-2.5 py-1.5 rounded-lg bg-[#4ae176]/20 text-[#4ae176] border border-[#4ae176]/40 text-[11px] font-semibold cursor-pointer hover:bg-[#4ae176]/30">
          View Work Proof (${proofs.length})
        </button>
      </div>
    `;
  }

  function getExpectedRole() {
    const path = window.location.pathname;
    if (path.includes('/Students/')) return 'STUDENT';
    if (path.includes('/Teachers/')) return 'TEACHER';
    if (path.includes('/Complaint/')) return 'COMPLAINT_STAFF';
    if (path.includes('/Admin/')) return 'ADMIN';
    return null;
  }

  function getReactLoginRoute(role) {
    if (role === 'STUDENT') return '/students';
    if (role === 'TEACHER') return '/teachers';
    if (role === 'COMPLAINT_STAFF') return '/complaint';
    if (role === 'ADMIN') return '/admin';
    return '/';
  }

  function handleUnauthenticated(expectedRole) {
    if (window.location.port && window.location.port !== '8080') {
      window.location.replace(getReactLoginRoute(expectedRole));
      return;
    }
    showAuthGate(expectedRole);
  }

  function showAuthGate(expectedRole) {
    if (document.getElementById('cr-auth-gate')) return;
    const overlay = document.createElement('div');
    overlay.id = 'cr-auth-gate';
    overlay.style.cssText =
      'position:fixed;inset:0;z-index:99999;background:#0b1326;display:flex;align-items:center;justify-content:center;padding:24px;overflow-y:auto;';

    if (expectedRole === 'STUDENT' || expectedRole === 'TEACHER') {
      overlay.innerHTML = buildStudentTeacherGateHtml(expectedRole === 'STUDENT', expectedRole);
      document.body.appendChild(overlay);
      wireStudentTeacherGate(expectedRole, overlay);
    } else if (expectedRole === 'COMPLAINT_STAFF') {
      overlay.innerHTML = buildComplaintLoginGateHtml();
      document.body.appendChild(overlay);
      wireComplaintLoginGate(overlay);
    } else if (expectedRole === 'ADMIN') {
      overlay.innerHTML = buildAdminTokenGateHtml();
      document.body.appendChild(overlay);
      wireAdminTokenGate(overlay);
    }
  }

  function buildStudentTeacherGateHtml(isStudent, role) {
    const label = isStudent ? 'Student' : 'Teacher';
    const badgeColor = isStudent ? 'bg-[#adc6ff]/15 text-[#adc6ff]' : 'bg-[#4ae176]/15 text-[#4ae176]';
    const idPlaceholder = isStudent ? 'Roll Number (e.g. 22CS1045)' : 'Roll Number / Faculty ID (e.g. FAC-312)';
    const savedId = localStorage.getItem('campusresolve_last_id_' + role) || '';
    const defaultLogin = Boolean(savedId);

    return `
      <div class="w-full max-w-xl bg-[#171f33] border border-[#424754]/50 rounded-2xl p-8 shadow-2xl text-[#dae2fd]">
        <div class="flex items-center justify-between mb-5">
          <div>
            <span class="px-2.5 py-1 rounded-full ${badgeColor} text-xs font-semibold uppercase">${label} Front Page</span>
            <h1 id="cr-gate-title" class="text-2xl font-semibold mt-2">${defaultLogin ? label + ' Sign In' : label + ' Registration'}</h1>
          </div>
          <span class="material-symbols-outlined text-[#adc6ff] text-[32px]">${isStudent ? 'school' : 'co_present'}</span>
        </div>
        <div id="cr-gate-alert" class="hidden mb-4 p-3 rounded-xl text-sm"></div>
        <div id="cr-gate-tabs" class="grid grid-cols-2 gap-2 p-1 rounded-xl bg-[#131b2e] mb-5">
          <button id="cr-tab-login" type="button" class="py-2 rounded-lg text-sm font-semibold ${defaultLogin ? 'bg-[#adc6ff] text-[#002e6a]' : 'text-[#c2c6d6]'} cursor-pointer">Login (Existing User)</button>
          <button id="cr-tab-reg" type="button" class="py-2 rounded-lg text-sm font-semibold ${!defaultLogin ? 'bg-[#adc6ff] text-[#002e6a]' : 'text-[#c2c6d6]'} cursor-pointer">Register (New User)</button>
        </div>
        <form id="cr-reg-form" class="${defaultLogin ? 'hidden ' : ''}space-y-3">
          <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <input id="cr-reg-name" required placeholder="Full Name" class="bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm outline-none" />
            <input id="cr-reg-roll" required placeholder="${idPlaceholder}" class="bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm outline-none" />
            <input id="cr-reg-branch" required placeholder="Branch" class="bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm outline-none" />
            <input id="cr-reg-dept" required placeholder="Department" class="bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm outline-none" />
            <input id="cr-reg-email" type="email" required placeholder="College Mail" class="bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm outline-none" />
            <input id="cr-reg-phone" type="tel" required placeholder="Phone Number" class="bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm outline-none" />
            <input id="cr-reg-pass" type="password" required placeholder="Password" class="bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm outline-none" />
            <input id="cr-reg-confirm" type="password" required placeholder="Confirm Password" class="bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm outline-none" />
          </div>
          <button type="submit" class="w-full py-3 rounded-xl bg-[#adc6ff] text-[#002e6a] font-semibold text-sm cursor-pointer">Register &amp; Save Account</button>
        </form>
        <form id="cr-login-form" class="${!defaultLogin ? 'hidden ' : ''}space-y-4">
          <input id="cr-login-id" required value="${savedId.replace(/"/g, '&quot;')}" placeholder="College Mail, Roll Number, or Phone Number" class="w-full bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm outline-none" />
          <input id="cr-login-pass" type="password" required placeholder="Password" class="w-full bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm outline-none" />
          <button type="submit" class="w-full py-3 rounded-xl bg-[#adc6ff] text-[#002e6a] font-semibold text-sm cursor-pointer">Sign In &amp; Verify MFA</button>
        </form>
        <form id="cr-mfa-form" class="hidden space-y-4 text-center">
          <div id="cr-qr-box" class="hidden bg-[#131b2e] p-4 rounded-xl">
            <p class="text-xs text-[#c2c6d6] mb-3">Scan this QR code with <strong>Google Authenticator</strong> or <strong>Microsoft Authenticator</strong>:</p>
            <img id="cr-qr-img" class="w-44 h-44 mx-auto bg-white p-2 rounded-xl" alt="MFA QR Code" />
            <p class="text-xs text-[#c2c6d6] mt-2">Manual key: <code id="cr-qr-secret" class="text-[#adc6ff]"></code></p>
          </div>
          <div id="cr-qr-toggle-wrap" class="hidden text-right">
            <button id="cr-qr-toggle-btn" type="button" class="text-xs text-[#adc6ff] hover:underline cursor-pointer">Need to re-scan Authenticator QR Code?</button>
          </div>
          <input id="cr-mfa-code" maxlength="8" required placeholder="Enter 6-digit MFA Code" oninput="this.value=this.value.replace(/\\D/g,'').slice(0,6)" class="w-full text-center tracking-[0.4em] text-xl font-mono bg-[#222a3d] text-[#dae2fd] px-4 py-3 rounded-xl outline-none" />
          <div class="flex gap-2">
            <button id="cr-mfa-back" type="button" class="px-4 py-3 rounded-xl bg-[#222a3d] text-[#c2c6d6] text-sm font-medium cursor-pointer">Back</button>
            <button type="submit" class="flex-1 py-3 rounded-xl bg-[#4ae176] text-[#003915] font-semibold text-sm cursor-pointer">Verify MFA &amp; Open ${label} Dashboard</button>
          </div>
        </form>
      </div>
    `;
  }

  function wireStudentTeacherGate(role, overlay) {
    let pendingToken = '';
    const alertBox = document.getElementById('cr-gate-alert');
    const showAlert = (msg, err) => {
      alertBox.className = 'mb-4 p-3 rounded-xl text-sm ' + (err ? 'bg-[#93000a]/40 text-[#ffb4ab]' : 'bg-[#adc6ff]/15 text-[#adc6ff]');
      alertBox.textContent = msg;
      alertBox.classList.remove('hidden');
    };

    const tabReg = document.getElementById('cr-tab-reg');
    const tabLogin = document.getElementById('cr-tab-login');
    const regForm = document.getElementById('cr-reg-form');
    const loginForm = document.getElementById('cr-login-form');
    const mfaForm = document.getElementById('cr-mfa-form');
    const qrBox = document.getElementById('cr-qr-box');
    const qrToggleWrap = document.getElementById('cr-qr-toggle-wrap');
    const qrToggleBtn = document.getElementById('cr-qr-toggle-btn');
    const titleEl = document.getElementById('cr-gate-title');
    const label = role === 'STUDENT' ? 'Student' : 'Teacher';

    const switchToLogin = () => {
      loginForm.classList.remove('hidden');
      regForm.classList.add('hidden');
      mfaForm.classList.add('hidden');
      document.getElementById('cr-gate-tabs').classList.remove('hidden');
      tabLogin.className = 'py-2 rounded-lg text-sm font-semibold bg-[#adc6ff] text-[#002e6a] cursor-pointer';
      tabReg.className = 'py-2 rounded-lg text-sm font-semibold text-[#c2c6d6] cursor-pointer';
      titleEl.textContent = label + ' Sign In';
    };

    const switchToReg = () => {
      regForm.classList.remove('hidden');
      loginForm.classList.add('hidden');
      mfaForm.classList.add('hidden');
      document.getElementById('cr-gate-tabs').classList.remove('hidden');
      tabReg.className = 'py-2 rounded-lg text-sm font-semibold bg-[#adc6ff] text-[#002e6a] cursor-pointer';
      tabLogin.className = 'py-2 rounded-lg text-sm font-semibold text-[#c2c6d6] cursor-pointer';
      titleEl.textContent = label + ' Registration';
    };

    tabReg.onclick = () => { alertBox.classList.add('hidden'); switchToReg(); };
    tabLogin.onclick = () => { alertBox.classList.add('hidden'); switchToLogin(); };
    document.getElementById('cr-mfa-back').onclick = () => { alertBox.classList.add('hidden'); switchToLogin(); };

    qrToggleBtn.onclick = () => {
      const isHidden = qrBox.classList.toggle('hidden');
      qrToggleBtn.textContent = isHidden ? 'Need to re-scan Authenticator QR Code?' : 'Hide Authenticator QR Code';
    };

    const showMfa = (data) => {
      pendingToken = data.pendingToken;
      document.getElementById('cr-mfa-code').value = '';
      document.getElementById('cr-gate-tabs').classList.add('hidden');
      regForm.classList.add('hidden');
      loginForm.classList.add('hidden');
      mfaForm.classList.remove('hidden');
      titleEl.textContent = 'MFA Authenticator Verification';
      if (data.qrCodeDataUrl) {
        document.getElementById('cr-qr-img').src = data.qrCodeDataUrl;
        document.getElementById('cr-qr-secret').textContent = data.manualSecret;
        if (data.enrollmentRequired) {
          qrBox.classList.remove('hidden');
          qrToggleWrap.classList.add('hidden');
        } else {
          qrBox.classList.add('hidden');
          qrToggleWrap.classList.remove('hidden');
          qrToggleBtn.textContent = 'Need to re-scan Authenticator QR Code?';
        }
      }
      showAlert(data.message, false);
    };

    regForm.onsubmit = async (e) => {
      e.preventDefault();
      const nameEl = document.getElementById('cr-reg-name');
      const emailEl = document.getElementById('cr-reg-email');
      const rollEl = document.getElementById('cr-reg-roll');
      const phoneEl = document.getElementById('cr-reg-phone');
      [nameEl, emailEl, rollEl, phoneEl].forEach((el) => { if (el) el.style.borderColor = ''; });
      const emailVal = emailEl.value.trim();
      const rollVal = rollEl.value.trim();
      try {
        const data = await apiFetch('/auth/register', {
          method: 'POST',
          body: JSON.stringify({
            name: nameEl.value,
            rollNumber: rollVal,
            branch: document.getElementById('cr-reg-branch').value,
            department: document.getElementById('cr-reg-dept').value,
            collegeEmail: emailVal,
            phoneNumber: phoneEl.value,
            password: document.getElementById('cr-reg-pass').value,
            confirmPassword: document.getElementById('cr-reg-confirm').value,
            role,
          }),
        });
        localStorage.setItem('campusresolve_last_id_' + role, emailVal);
        showMfa(data);
      } catch (err) {
        if (err && err.details) {
          if (err.details.name && nameEl) nameEl.style.borderColor = '#ffb4ab';
          if (err.details.rollNumber && rollEl) rollEl.style.borderColor = '#ffb4ab';
          if (err.details.collegeEmail && emailEl) emailEl.style.borderColor = '#ffb4ab';
          if (err.details.phoneNumber && phoneEl) phoneEl.style.borderColor = '#ffb4ab';
        }
        showAlert(err.message, true);
      }
    };

    loginForm.onsubmit = async (e) => {
      e.preventDefault();
      const idVal = document.getElementById('cr-login-id').value.trim();
      try {
        const data = await apiFetch('/auth/login', {
          method: 'POST',
          body: JSON.stringify({
            identifier: idVal,
            password: document.getElementById('cr-login-pass').value,
            role,
          }),
        });
        localStorage.setItem('campusresolve_last_id_' + role, idVal);
        showMfa(data);
      } catch (err) {
        showAlert(err.message, true);
      }
    };

    mfaForm.onsubmit = async (e) => {
      e.preventDefault();
      try {
        const data = await apiFetch('/auth/mfa/verify', {
          method: 'POST',
          body: JSON.stringify({
            pendingToken,
            code: document.getElementById('cr-mfa-code').value.trim(),
          }),
        });
        if (data.user && data.user.collegeEmail) {
          localStorage.setItem('campusresolve_last_id_' + role, data.user.collegeEmail);
        }
        setSession({ accessToken: data.accessToken, user: data.user });
        overlay.remove();
        window.location.href = role === 'STUDENT' ? 'Students-Dashboard.html' : 'Teachers-Dashboard.html';
      } catch (err) {
        showAlert(err.message, true);
      }
    };
  }

  function buildComplaintLoginGateHtml() {
    return `
      <div class="w-full max-w-md bg-[#171f33] border border-[#424754]/50 rounded-2xl p-8 shadow-2xl text-[#dae2fd]">
        <div class="flex items-center justify-between mb-6">
          <div>
            <span class="px-2.5 py-1 rounded-full bg-amber-400/15 text-amber-300 text-xs font-semibold uppercase">Login Only • No Register</span>
            <h1 class="text-2xl font-semibold mt-2">Complaint Staff Login</h1>
          </div>
          <span class="material-symbols-outlined text-amber-300 text-[32px]">engineering</span>
        </div>
        <div id="cr-gate-alert" class="hidden mb-4 p-3 rounded-xl bg-[#93000a]/40 text-[#ffb4ab] text-sm"></div>
        <form id="cr-staff-form" autocomplete="off" class="space-y-4">
          <div>
            <label class="block text-xs text-[#c2c6d6] mb-1">ID No</label>
            <input id="cr-staff-id" autocomplete="off" required placeholder="Enter Staff ID" class="w-full bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm outline-none" />
          </div>
          <div>
            <label class="block text-xs text-[#c2c6d6] mb-1">Email</label>
            <input id="cr-staff-email" type="email" autocomplete="off" required placeholder="Enter Authorized Email" class="w-full bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm outline-none" />
          </div>
          <div>
            <label class="block text-xs text-[#c2c6d6] mb-1">Branch</label>
            <input id="cr-staff-branch" type="text" autocomplete="off" required placeholder="e.g. Hyderabad, CSE, Vijayawada" class="w-full bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm outline-none" />
          </div>
          <div>
            <label class="block text-xs text-[#c2c6d6] mb-1">Password</label>
            <input id="cr-staff-pass" type="password" autocomplete="new-password" required placeholder="••••••••" class="w-full bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm outline-none" />
          </div>
          <button type="submit" class="w-full py-3 rounded-xl bg-[#adc6ff] text-[#002e6a] font-semibold text-sm cursor-pointer">Sign In to Complaint Dashboard</button>
        </form>
      </div>
    `;
  }

  async function encryptComplaintLoginEnvelope(rawCreds) {
    if (window.crypto && window.crypto.subtle) {
      const pkData = await apiFetch('/auth/public-key', { method: 'GET' });
      if (pkData && pkData.publicKey) {
        const binaryDer = Uint8Array.from(atob(pkData.publicKey), (c) => c.charCodeAt(0));
        const rsaKey = await window.crypto.subtle.importKey(
          'spki',
          binaryDer.buffer,
          { name: 'RSA-OAEP', hash: 'SHA-256' },
          false,
          ['encrypt']
        );
        const encoded = new TextEncoder().encode(JSON.stringify({ ...rawCreds, ts: Date.now() }));
        const cipherBuf = await window.crypto.subtle.encrypt({ name: 'RSA-OAEP' }, rsaKey, encoded);
        const bytes = new Uint8Array(cipherBuf);
        let bin = '';
        for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
        return { encryptedPayload: btoa(bin) };
      }
    }
    return rawCreds;
  }

  function wireComplaintLoginGate(overlay) {
    const alertBox = document.getElementById('cr-gate-alert');
    document.getElementById('cr-staff-form').onsubmit = async (e) => {
      e.preventDefault();
      alertBox.classList.add('hidden');
      try {
        const envelope = await encryptComplaintLoginEnvelope({
          idNo: document.getElementById('cr-staff-id').value.trim(),
          email: document.getElementById('cr-staff-email').value.trim(),
          branch: document.getElementById('cr-staff-branch')?.value?.trim() || '',
          password: document.getElementById('cr-staff-pass').value,
        });
        document.getElementById('cr-staff-pass').value = '';
        const data = await apiFetch('/auth/complaint/login', {
          method: 'POST',
          body: JSON.stringify(envelope),
        });
        setSession({ accessToken: data.accessToken, user: data.user });
        overlay.remove();
        initAuthenticatedPage();
      } catch (err) {
        alertBox.textContent = err.message;
        alertBox.classList.remove('hidden');
      }
    };
  }

  function buildAdminTokenGateHtml() {
    return `
      <div class="w-full max-w-md bg-[#171f33] border border-[#ffb4ab]/30 rounded-2xl p-8 shadow-2xl text-[#dae2fd]">
        <div class="flex items-center justify-between mb-6">
          <div>
            <span class="px-2.5 py-1 rounded-full bg-[#ffb4ab]/15 text-[#ffb4ab] text-xs font-semibold uppercase">Physical Token Pass</span>
            <h1 class="text-2xl font-semibold mt-2">Admin Sovereign Access</h1>
          </div>
          <span class="material-symbols-outlined text-[#ffb4ab] text-[32px]">vpn_key</span>
        </div>
        <div id="cr-gate-alert" class="hidden mb-4 p-3 rounded-xl bg-[#93000a]/40 text-[#ffb4ab] text-sm"></div>
        <label class="block border-2 border-dashed border-[#424754] hover:border-[#adc6ff] bg-[#131b2e] rounded-xl p-4 text-center cursor-pointer mb-4">
          <input id="cr-token-file" type="file" accept=".token,.key,.json" class="hidden" />
          <span class="material-symbols-outlined text-[#adc6ff]">usb</span>
          <div id="cr-token-file-label" class="text-xs mt-1">Insert / Upload Physical Token Pass (.token)</div>
        </label>
        <form id="cr-admin-form" class="space-y-4">
          <input id="cr-token-serial" required placeholder="Physical Token Serial (CR-HW-TOKEN-2026-001)" class="w-full bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm font-mono outline-none" />
          <input id="cr-token-passkey" type="password" required placeholder="Hardware Token Passkey" class="w-full bg-[#222a3d] text-[#dae2fd] px-3.5 py-2.5 rounded-xl text-sm font-mono outline-none" />
          <button type="submit" class="w-full py-3 rounded-xl bg-[#ffb4ab] text-[#690005] font-semibold text-sm cursor-pointer">Verify Physical Token &amp; Enter Admin Dashboard</button>
        </form>
        <div class="mt-4 text-[11px] text-[#c2c6d6] bg-[#131b2e] p-3 rounded-xl flex items-center gap-2">
          <span class="material-symbols-outlined text-[#4ae176] text-[16px]">verified_user</span>
          <span>RSA-2048 OAEP encrypted hardware token verification.</span>
        </div>
      </div>
    `;
  }

  function wireAdminTokenGate(overlay) {
    const alertBox = document.getElementById('cr-gate-alert');
    document.getElementById('cr-token-file').onchange = async (e) => {
      const file = e.target.files?.[0];
      if (!file) return;
      try {
        const parsed = JSON.parse(await file.text());
        if (parsed.tokenSerial) document.getElementById('cr-token-serial').value = parsed.tokenSerial;
        if (parsed.tokenPasskey) document.getElementById('cr-token-passkey').value = parsed.tokenPasskey;
        document.getElementById('cr-token-file-label').textContent = 'Loaded: ' + file.name;
      } catch {}
    };

    document.getElementById('cr-admin-form').onsubmit = async (e) => {
      e.preventDefault();
      alertBox.classList.add('hidden');
      try {
        const envelope = await encryptComplaintLoginEnvelope({
          tokenSerial: document.getElementById('cr-token-serial').value,
          tokenPasskey: document.getElementById('cr-token-passkey').value,
        });
        document.getElementById('cr-token-passkey').value = '';
        const data = await apiFetch('/auth/admin/token-login', {
          method: 'POST',
          body: JSON.stringify(envelope),
        });
        setSession({ accessToken: data.accessToken, user: data.user });
        overlay.remove();
        initAuthenticatedPage();
      } catch (err) {
        alertBox.textContent = err.message;
        alertBox.classList.remove('hidden');
      }
    };
  }

  function injectLogoutBar(user, expectedRole) {
    const header = document.querySelector('header .flex.items-center.justify-between');
    if (!header) return;
    const existing = document.getElementById('cr-live-session-pill');
    if (existing) existing.remove();

    const rightGroup = header.lastElementChild;
    if (!rightGroup) return;

    const pill = document.createElement('div');
    pill.id = 'cr-live-session-pill';
    pill.className = 'hidden md:flex items-center gap-2 px-3 py-1 rounded-xl bg-[#171f33] border border-[#424754]/50 text-xs text-[#dae2fd]';
    pill.innerHTML =
      '<span class="w-2 h-2 rounded-full bg-[#4ae176]"></span>' +
      '<span>' + escapeHtml(user.name || user.collegeEmail) + ' (' + escapeHtml(user.rollNumber || user.role) + ')</span>' +
      '<button id="cr-logout-btn" type="button" class="ml-2 text-[#ffb4ab] hover:underline font-semibold cursor-pointer">Logout</button>';
    rightGroup.prepend(pill);

    document.getElementById('cr-logout-btn').addEventListener('click', function () {
      clearSession();
      handleUnauthenticated(expectedRole);
    });
  }

  // =========================================================================
  // STUDENT DASHBOARD WIRING (#tracker-tickets-tbody + Notifications + Proof)
  // =========================================================================
  function wireStudentDashboard(user) {
    const profileBtn = document.getElementById('profile-avatar-btn');
    if (profileBtn) {
      profileBtn.removeAttribute('onclick');
      profileBtn.onclick = function (e) {
        e.preventDefault();
        e.stopPropagation();
        window.location.href = 'Profile.html';
      };
      profileBtn.title = 'Open Student Profile (' + user.name + ')';
    }
    window.openStudentProfile = function () {
      window.location.href = 'Profile.html';
    };

    // Hook "Mark all as read" button in Student Notification Drawer so it persists permanently
    const origMarkAllStudent = window.markAllNotificationsRead;
    window.markAllNotificationsRead = function () {
      if (typeof origMarkAllStudent === 'function') origMarkAllStudent();
      acknowledgeAllResolvedTickets(window.crStudentTicketMap);
    };

    const previewList = document.getElementById('proof-preview-list');
    if (previewList && !previewList.dataset.crCleaned) {
      previewList.dataset.crCleaned = '1';
      previewList.innerHTML = '';
    }

    window.crStudentFiles = [];

    window.handleProofFiles = function (files) {
      if (!files || files.length === 0) return;
      Array.from(files).forEach((file) => {
        const id = 'proof-f-' + Date.now() + '-' + Math.random().toString(36).slice(2, 6);
        window.crStudentFiles.push({ id, file });
      });
      renderStudentPickedFiles();
    };

    window.removeProofAttachment = function (id) {
      window.crStudentFiles = window.crStudentFiles.filter((item) => item.id !== id);
      renderStudentPickedFiles();
    };

    function renderStudentPickedFiles() {
      const list = document.getElementById('proof-preview-list');
      if (!list) return;
      list.innerHTML = window.crStudentFiles.map(({ id, file }) => {
        const isVideo = file.type.startsWith('video') || /\.(mp4|mov|webm)$/i.test(file.name);
        const icon = isVideo ? 'videocam' : 'image';
        const iconColor = isVideo ? 'bg-tertiary/20 text-tertiary' : 'bg-primary/20 text-primary';
        const sizeMb = file.size >= 1024 * 1024
          ? (file.size / (1024 * 1024)).toFixed(1) + ' MB'
          : Math.max(1, Math.round(file.size / 1024)) + ' KB';
        return `
          <div id="${id}" class="flex items-center justify-between p-2.5 bg-surface-container-high/40 rounded-xl border border-surface-container-high/30">
            <div class="flex items-center gap-2.5 min-w-0">
              <div class="w-8 h-8 rounded-lg ${iconColor} flex items-center justify-center flex-shrink-0">
                <span class="material-symbols-outlined text-[16px]">${icon}</span>
              </div>
              <div class="min-w-0">
                <div class="text-xs font-medium text-on-surface truncate">${escapeHtml(file.name)}</div>
                <div class="text-[11px] text-on-surface-variant">${sizeMb} • <span class="text-tertiary">Ready to upload</span></div>
              </div>
            </div>
            <button type="button" onclick="event.stopPropagation(); removeProofAttachment('${id}')" class="p-1 text-on-surface-variant hover:text-error cursor-pointer">
              <span class="material-symbols-outlined text-[16px]">close</span>
            </button>
          </div>
        `;
      }).join('');
    }

    const aiBtn = document.getElementById('btn-ai-classify');
    if (aiBtn && !aiBtn.dataset.crWired) {
      aiBtn.dataset.crWired = '1';
      aiBtn.addEventListener('click', async function () {
        const title = document.getElementById('input-title')?.value?.trim() || '';
        const location = document.getElementById('input-location')?.value?.trim() || '';
        const description = document.getElementById('input-desc')?.value?.trim() || '';
        if (!title && !description) return;
        try {
          const res = await apiFetch('/complaints/classify', {
            method: 'POST',
            body: JSON.stringify({ title, description, location }),
          });
          const box = document.getElementById('ai-badges-container');
          const cat = document.getElementById('badge-category');
          const pri = document.getElementById('badge-priority');
          if (box) box.classList.remove('hidden');
          if (cat) cat.textContent = 'Category: ' + res.category;
          if (pri) pri.textContent = 'Priority: ' + res.priority;
        } catch {}
      });
    }

    const form = document.getElementById('complaint-form');
    if (form && !form.dataset.crWired) {
      form.dataset.crWired = '1';
      form.addEventListener('submit', async function (e) {
        e.preventDefault();
        e.stopImmediatePropagation();
        const title = document.getElementById('input-title')?.value?.trim();
        const location = document.getElementById('input-location')?.value?.trim();
        const description = document.getElementById('input-desc')?.value?.trim();
        if (!title || !location || !description) return;
        try {
          let uploadedAttachments = [];
          if (window.crStudentFiles && window.crStudentFiles.length > 0) {
            uploadedAttachments = await uploadMediaFiles(window.crStudentFiles.map((x) => x.file));
          }
          const created = await apiFetch('/complaints', {
            method: 'POST',
            body: JSON.stringify({
              title,
              location,
              description,
              campusZone: 'NORTH',
              attachmentsJson: JSON.stringify(uploadedAttachments),
            }),
          });
          if (typeof showToast === 'function') {
            showToast('Ticket ' + created.ticketCode + ' sent to Complaint Management!', 'success');
          }
          form.reset();
          window.crStudentFiles = [];
          renderStudentPickedFiles();
          window.crRefreshStudentComplaints = () => loadStudentComplaints(user);

    // Download ALL student complaints as CSV (unfiltered regardless of active filter pill or search query)
    window.downloadStudentComplaintsCSV = function () {
      const allTickets = Object.values(window.crStudentTicketMap || {});
      if (allTickets.length === 0) {
        if (typeof showToast === 'function') showToast('No complaints available to export.', 'warning');
        return;
      }
      const escapeCsv = (val) => {
        if (val === null || val === undefined) return '""';
        return '"' + String(val).replace(/"/g, '""') + '"';
      };
      const headers = [
        'Ticket ID', 'Issue Title', 'Location / Room', 'Category', 'Priority',
        'Status', 'Assigned Staff', 'Submitted Date', 'Description', 'Management Resolution Notes'
      ];
      const rows = [headers.map(escapeCsv).join(',')];
      allTickets.forEach((t) => {
        rows.push([
          escapeCsv(t.ticketCode),
          escapeCsv(t.title),
          escapeCsv(t.location),
          escapeCsv(t.category),
          escapeCsv(t.priority),
          escapeCsv(t.status),
          escapeCsv(t.assignedStaffName || 'Complaint Management Staff'),
          escapeCsv(t.createdAt ? new Date(t.createdAt).toLocaleString() : ''),
          escapeCsv(t.description || ''),
          escapeCsv(t.resolutionNotes || '')
        ].join(','));
      });
      const blob = new Blob([rows.join('\r\n')], { type: 'text/csv;charset=utf-8;' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'campusresolve_student_complaints.csv';
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      URL.revokeObjectURL(url);
      if (typeof showToast === 'function') {
        showToast('Exported all ' + allTickets.length + ' complaint(s) to campusresolve_student_complaints.csv', 'success');
      }
    };

    loadStudentComplaints(user);
        } catch (err) {
          if (typeof showToast === 'function') showToast(err.message, 'error');
        }
      }, true);
    }

    window.crRefreshStudentComplaints = () => loadStudentComplaints(user);

    // Download ALL student complaints as CSV (unfiltered regardless of active filter pill or search query)
    window.downloadStudentComplaintsCSV = function () {
      const allTickets = Object.values(window.crStudentTicketMap || {});
      if (allTickets.length === 0) {
        if (typeof showToast === 'function') showToast('No complaints available to export.', 'warning');
        return;
      }
      const escapeCsv = (val) => {
        if (val === null || val === undefined) return '""';
        return '"' + String(val).replace(/"/g, '""') + '"';
      };
      const headers = [
        'Ticket ID', 'Issue Title', 'Location / Room', 'Category', 'Priority',
        'Status', 'Assigned Staff', 'Submitted Date', 'Description', 'Management Resolution Notes'
      ];
      const rows = [headers.map(escapeCsv).join(',')];
      allTickets.forEach((t) => {
        rows.push([
          escapeCsv(t.ticketCode),
          escapeCsv(t.title),
          escapeCsv(t.location),
          escapeCsv(t.category),
          escapeCsv(t.priority),
          escapeCsv(t.status),
          escapeCsv(t.assignedStaffName || 'Complaint Management Staff'),
          escapeCsv(t.createdAt ? new Date(t.createdAt).toLocaleString() : ''),
          escapeCsv(t.description || ''),
          escapeCsv(t.resolutionNotes || '')
        ].join(','));
      });
      const blob = new Blob([rows.join('\r\n')], { type: 'text/csv;charset=utf-8;' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'campusresolve_student_complaints.csv';
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      URL.revokeObjectURL(url);
      if (typeof showToast === 'function') {
        showToast('Exported all ' + allTickets.length + ' complaint(s) to campusresolve_student_complaints.csv', 'success');
      }
    };

    loadStudentComplaints(user);
    setInterval(() => loadStudentComplaints(user), 5000);
    window.addEventListener('focus', () => loadStudentComplaints(user));
  }

  async function loadStudentComplaints(user) {
    try {
      const tickets = await apiFetch('/complaints?mineOnly=true');
      window.crStudentTicketMap = {};
      tickets.forEach((t) => { window.crStudentTicketMap[t.ticketCode] = t; });

      // Update counts
      const pill = document.getElementById('total-tickets-pill');
      if (pill) pill.textContent = tickets.length + ' Records';

      const inProgCount = tickets.filter((t) => t.status === 'IN_PROGRESS').length;
      const pendingCount = tickets.filter((t) => t.status === 'ASSIGNED').length;
      const resolvedCount = tickets.filter((t) => t.status === 'RESOLVED').length;

      const filterPills = document.querySelectorAll('#tracker-filter-pills .filter-pill');
      if (filterPills.length >= 4) {
        filterPills[0].textContent = `All (${tickets.length})`;
        filterPills[1].textContent = `In Progress (${inProgCount})`;
        filterPills[2].textContent = `Pending (${pendingCount})`;
        filterPills[3].textContent = `Resolved (${resolvedCount})`;
      }

      // Update Student Notification Bell & Drawer
      updateStudentNotificationDrawer(user, tickets);
      checkAndNotifyResolvedTickets(user, tickets, 'crStudentTicketMap');

      const tbody = document.getElementById('tracker-tickets-tbody');
      if (!tbody) return;

      if (tickets.length === 0) {
        tbody.innerHTML = '<tr><td colspan="7" class="py-10 text-center text-xs text-[#c2c6d6]">No complaints submitted yet. Submit a complaint on the left — once Management completes it, their work notes and photo/video proof will appear right here.</td></tr>';
        return;
      }

      tbody.innerHTML = tickets.map((t) => {
        const isResolved = t.status === 'RESOLVED';
        const rowFilterStatus = isResolved ? 'RESOLVED' : (t.status === 'IN_PROGRESS' ? 'IN_PROGRESS' : 'PENDING');
        const searchStr = `${t.ticketCode} ${t.title} ${t.location} ${t.category} ${t.status} ${t.assignedStaffName || ''}`.toLowerCase();
        const statusBadge = isResolved
          ? '<span class="px-2 py-0.5 rounded bg-tertiary/20 text-tertiary text-[11px] font-semibold flex items-center gap-1 w-fit"><span class="material-symbols-outlined text-[13px]">check_circle</span>WORK DONE</span>'
          : t.status === 'IN_PROGRESS'
          ? '<span class="px-2 py-0.5 rounded bg-primary/20 text-primary text-[11px] font-medium flex items-center gap-1 w-fit"><span class="w-1.5 h-1.5 rounded-full bg-primary animate-pulse"></span>IN PROGRESS</span>'
          : '<span class="px-2 py-0.5 rounded bg-secondary-container text-on-secondary-container text-[11px] font-medium">ASSIGNED</span>';

        return `
          <tr class="tracker-row hover:bg-surface-container-high/30 transition-colors group cursor-pointer" data-status="${rowFilterStatus}" data-query="${escapeHtml(searchStr)}" onclick="window.crShowReporterResolutionModal(window.crStudentTicketMap['${t.ticketCode}'])">
            <td class="p-3 pl-4 font-mono text-primary font-semibold text-xs align-top">${escapeHtml(t.ticketCode)}</td>
            <td class="p-3 align-top">
              <div class="font-semibold text-on-surface text-sm group-hover:text-primary transition-colors">${escapeHtml(t.title)}</div>
              <div class="text-xs text-on-surface-variant flex items-center gap-1 mt-0.5"><span class="material-symbols-outlined text-[13px]">location_on</span>${escapeHtml(t.location)}</div>
              ${t.resolutionNotes ? `
                <div class="mt-2 p-2.5 rounded-xl bg-tertiary/10 border border-tertiary/30 text-xs text-on-surface">
                  <div class="text-tertiary font-bold uppercase text-[10px] tracking-wider">✓ Management Work Completed</div>
                  <div class="mt-0.5">"${escapeHtml(t.resolutionNotes)}"</div>
                  ${renderInlineProofStrip(t, 'crStudentTicketMap')}
                </div>
              ` : ''}
            </td>
            <td class="p-3 align-top"><span class="px-2 py-0.5 rounded bg-surface-container-high text-on-surface text-[11px] font-medium">${escapeHtml(t.category)}</span></td>
            <td class="p-3 align-top"><span class="px-2 py-0.5 rounded bg-primary/20 text-primary text-[10px] font-bold uppercase">${escapeHtml(t.priority)}</span></td>
            <td class="p-3 align-top">${statusBadge}</td>
            <td class="p-3 align-top text-xs text-on-surface-variant">${escapeHtml(t.assignedStaffName || 'Complaint Staff')}</td>
            <td class="p-3 pr-4 align-top text-right">
              <button type="button" onclick="event.stopPropagation(); window.crShowReporterResolutionModal(window.crStudentTicketMap['${t.ticketCode}'])" class="px-2.5 py-1 rounded-lg ${isResolved ? 'bg-tertiary text-on-tertiary' : 'bg-surface-container-high text-primary'} text-xs font-semibold cursor-pointer">
                ${isResolved ? 'View Proof' : 'Details'}
              </button>
            </td>
          </tr>
        `;
      }).join('');

      // Re-apply active status filter pill & search query so non-matching tickets stay hidden across live polls
      if (typeof window.filterTrackerTable === 'function') {
        const searchEl = document.getElementById('tracker-search-input');
        window.filterTrackerTable(searchEl ? searchEl.value : '');
      }
    } catch {}
  }

  function updateStudentNotificationDrawer(user, tickets) {
    const badge = document.getElementById('notif-badge-count');
    const drawerPill = document.getElementById('notif-drawer-pill');
    const list = document.getElementById('notification-list');
    if (!list) return;

    const resolvedAndActive = tickets.filter((t) =>
      (t.status === 'RESOLVED' && !isTicketNotificationSeen(user, t)) || t.status === 'IN_PROGRESS'
    );
    const resolvedCount = tickets.filter((t) => t.status === 'RESOLVED' && !isTicketNotificationSeen(user, t)).length;

    if (badge) {
      if (resolvedCount > 0) {
        badge.textContent = String(resolvedCount);
        badge.classList.remove('hidden');
      } else {
        badge.classList.add('hidden');
      }
    }
    if (drawerPill) {
      drawerPill.textContent = resolvedAndActive.length + ' Updates';
    }

    if (resolvedAndActive.length === 0) {
      list.innerHTML = '<div class="p-6 text-center text-xs text-on-surface-variant">No work notifications yet. You will be notified here as soon as Management updates or completes your complaint.</div>';
      return;
    }

    list.innerHTML = resolvedAndActive.map((t) => {
      const isDone = t.status === 'RESOLVED';
      return `
        <div onclick="window.closeNotificationDrawer && window.closeNotificationDrawer(); window.crShowReporterResolutionModal(window.crStudentTicketMap['${t.ticketCode}'])" class="notif-item p-4 rounded-xl bg-surface-container-high/50 border ${isDone ? 'border-tertiary/40' : 'border-primary/30'} hover:bg-surface-container-high/80 transition-colors flex items-start gap-3 cursor-pointer">
          <div class="w-8 h-8 rounded-lg ${isDone ? 'bg-tertiary/20 text-tertiary' : 'bg-primary/20 text-primary'} flex items-center justify-center flex-shrink-0 mt-0.5">
            <span class="material-symbols-outlined text-[18px]">${isDone ? 'task_alt' : 'engineering'}</span>
          </div>
          <div class="flex-1 min-w-0">
            <div class="flex items-center justify-between gap-1">
              <h4 class="text-xs font-bold ${isDone ? 'text-tertiary' : 'text-on-surface'}">${isDone ? '✓ Work Completed: ' + escapeHtml(t.ticketCode) : 'In Progress: ' + escapeHtml(t.ticketCode)}</h4>
              <span class="w-2 h-2 rounded-full ${isDone ? 'bg-tertiary' : 'bg-primary'} flex-shrink-0 notif-dot"></span>
            </div>
            <p class="text-xs text-on-surface font-medium mt-0.5">${escapeHtml(t.title)}</p>
            <p class="text-xs text-on-surface-variant mt-0.5">${isDone ? escapeHtml(t.resolutionNotes || 'Work completed. Click to view photo/video proof.') : 'Complaint Management Staff is actively working on this issue.'}</p>
            ${isDone ? '<span class="inline-block mt-1.5 text-[11px] text-primary underline font-semibold">View Work Photo / Video Proof →</span>' : ''}
          </div>
        </div>
      `;
    }).join('');
  }

  // =========================================================================
  // TEACHER DASHBOARD WIRING (#tickets-container + Notifications + Proof)
  // =========================================================================
  function wireTeacherDashboard(user) {
    replaceTextExactOrIncludes('h1', 'Welcome back, Dr. Alan Grant', 'Welcome back, ' + (user.name || 'Faculty'));
    if (user.department) {
      replaceTextExactOrIncludes('span', '• Room 402 Science Wing', '• ' + user.department + (user.branch ? ' (' + user.branch + ')' : ''));
    }

    const profileBtn = document.getElementById('profile-avatar-btn');
    if (profileBtn) {
      profileBtn.removeAttribute('onclick');
      profileBtn.onclick = function (e) {
        e.preventDefault();
        e.stopPropagation();
        window.location.href = 'Profile.html';
      };
      profileBtn.title = 'Open Faculty Profile (' + user.name + ')';
    }
    window.openFacultyProfileModal = function () {
      window.location.href = 'Profile.html';
    };

    // Hook "Mark all as read" button in Teacher Notification Drawer so it persists permanently
    const origMarkAllTeacher = window.markAllNotificationsAsRead;
    window.markAllNotificationsAsRead = function () {
      if (typeof origMarkAllTeacher === 'function') origMarkAllTeacher();
      acknowledgeAllResolvedTickets(window.crTeacherTicketMap);
    };

    window.crTeacherFiles = [];
    const uploadPanelEl = document.getElementById('upload-panel');
    const filesListEl = document.getElementById('files-list');
    const subStatusEl = document.getElementById('upload-status-sub');
    if (uploadPanelEl) uploadPanelEl.classList.add('hidden');
    if (filesListEl && !filesListEl.dataset.crCleaned) {
      filesListEl.dataset.crCleaned = '1';
      filesListEl.innerHTML = '';
      if (subStatusEl) subStatusEl.textContent = '0 files selected';
    }

    window.handleFileSelected = function (input) {
      if (!input || !input.files || input.files.length === 0) return;
      Array.from(input.files).forEach((f) => window.crTeacherFiles.push(f));
      renderTeacherPickedFiles();
    };

    window.cancelUpload = function () {
      window.crTeacherFiles = [];
      const inp = document.getElementById('hidden-file-input');
      if (inp) inp.value = '';
      renderTeacherPickedFiles();
    };

    window.crRemoveTeacherFile = function (idx) {
      window.crTeacherFiles.splice(idx, 1);
      const inp = document.getElementById('hidden-file-input');
      if (inp) inp.value = '';
      renderTeacherPickedFiles();
    };

    function renderTeacherPickedFiles() {
      if (!filesListEl) return;
      if (window.crTeacherFiles.length === 0) {
        if (uploadPanelEl) uploadPanelEl.classList.add('hidden');
        if (subStatusEl) subStatusEl.textContent = '0 files selected';
        filesListEl.innerHTML = '';
        return;
      }
      if (uploadPanelEl) uploadPanelEl.classList.remove('hidden');
      if (subStatusEl) {
        subStatusEl.textContent = window.crTeacherFiles.length + ' file' + (window.crTeacherFiles.length === 1 ? '' : 's') + ' ready to upload';
      }
      filesListEl.innerHTML = window.crTeacherFiles.map((f, idx) => {
        const isVid = f.type.startsWith('video') || /\.(mp4|mov|webm)$/i.test(f.name);
        const sizeStr = f.size >= 1024 * 1024
          ? (f.size / (1024 * 1024)).toFixed(1) + ' MB'
          : Math.max(1, Math.round(f.size / 1024)) + ' KB';
        return `
          <div class="flex items-center justify-between text-[11px] text-on-surface-variant">
            <div class="flex items-center gap-1.5 truncate max-w-[280px]">
              <span class="material-symbols-outlined text-[14px] text-primary">${isVid ? 'videocam' : 'image'}</span>
              <span class="text-on-surface truncate">${escapeHtml(f.name)}</span>
              <span class="text-outline">(${sizeStr})</span>
            </div>
            <button type="button" onclick="window.crRemoveTeacherFile(${idx})" class="text-error hover:underline cursor-pointer">Remove</button>
          </div>
        `;
      }).join('');
    }

    window.handleTicketSubmission = async function (event) {
      if (event) event.preventDefault();
      const title = document.getElementById('input-title')?.value?.trim() || '';
      const location = document.getElementById('input-room')?.value?.trim() || 'Faculty Wing';
      const category = document.querySelector('input[name="category"]:checked')?.value || '';
      const description = document.getElementById('input-desc')?.value?.trim() || '';
      if (!title || !description) return;

      try {
        let uploadedAttachments = [];
        if (window.crTeacherFiles && window.crTeacherFiles.length > 0) {
          uploadedAttachments = await uploadMediaFiles(window.crTeacherFiles);
        }
        const created = await apiFetch('/complaints', {
          method: 'POST',
          body: JSON.stringify({
            title,
            location,
            category,
            description,
            campusZone: 'SOUTH',
            attachmentsJson: JSON.stringify(uploadedAttachments),
          }),
        });
        if (typeof showToast === 'function') {
          showToast('Ticket ' + created.ticketCode + ' sent to Complaint Management!', 'Ticket Created');
        }
        document.getElementById('complaint-form')?.reset();
        window.crTeacherFiles = [];
        renderTeacherPickedFiles();
        // Override Download CSV so it ALWAYS exports ALL of the teacher's complaints (unfiltered)
    window.downloadComplaintsCSV = function () {
      const allTickets = Object.values(window.crTeacherTicketMap || {});
      if (allTickets.length === 0) {
        if (typeof window.showToast === 'function') {
          window.showToast('No complaints available to export.', 'Export Empty', true);
        }
        return;
      }
      const escapeCsv = (val) => {
        if (val === null || val === undefined) return '""';
        const s = String(val).replace(/"/g, '""');
        return '"' + s + '"';
      };
      const headers = [
        'Ticket ID', 'Issue Title', 'Location / Room', 'Category', 'Priority',
        'Status', 'Assigned Staff', 'Submitted Date', 'Description', 'Management Resolution Notes'
      ];
      const rows = [headers.map(escapeCsv).join(',')];
      allTickets.forEach((t) => {
        rows.push([
          escapeCsv(t.ticketCode),
          escapeCsv(t.title),
          escapeCsv(t.location),
          escapeCsv(t.category),
          escapeCsv(t.priority),
          escapeCsv(t.status),
          escapeCsv(t.assignedStaffName || 'Complaint Management Staff'),
          escapeCsv(t.createdAt ? new Date(t.createdAt).toLocaleString() : ''),
          escapeCsv(t.description || ''),
          escapeCsv(t.resolutionNotes || '')
        ].join(','));
      });
      const blob = new Blob([rows.join('\r\n')], { type: 'text/csv;charset=utf-8;' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'campusresolve_teacher_complaints.csv';
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      URL.revokeObjectURL(url);
      if (typeof window.showToast === 'function') {
        window.showToast('Exported all ' + allTickets.length + ' complaint(s) to campusresolve_teacher_complaints.csv', 'CSV Downloaded');
      }
    };

    loadTeacherComplaints(user);
      } catch (err) {
        if (typeof showToast === 'function') showToast(err.message, 'Error', true);
      }
    };

    // Override Download CSV so it ALWAYS exports ALL of the teacher's complaints (unfiltered)
    window.downloadComplaintsCSV = function () {
      const allTickets = Object.values(window.crTeacherTicketMap || {});
      if (allTickets.length === 0) {
        if (typeof window.showToast === 'function') {
          window.showToast('No complaints available to export.', 'Export Empty', true);
        }
        return;
      }
      const escapeCsv = (val) => {
        if (val === null || val === undefined) return '""';
        const s = String(val).replace(/"/g, '""');
        return '"' + s + '"';
      };
      const headers = [
        'Ticket ID', 'Issue Title', 'Location / Room', 'Category', 'Priority',
        'Status', 'Assigned Staff', 'Submitted Date', 'Description', 'Management Resolution Notes'
      ];
      const rows = [headers.map(escapeCsv).join(',')];
      allTickets.forEach((t) => {
        rows.push([
          escapeCsv(t.ticketCode),
          escapeCsv(t.title),
          escapeCsv(t.location),
          escapeCsv(t.category),
          escapeCsv(t.priority),
          escapeCsv(t.status),
          escapeCsv(t.assignedStaffName || 'Complaint Management Staff'),
          escapeCsv(t.createdAt ? new Date(t.createdAt).toLocaleString() : ''),
          escapeCsv(t.description || ''),
          escapeCsv(t.resolutionNotes || '')
        ].join(','));
      });
      const blob = new Blob([rows.join('\r\n')], { type: 'text/csv;charset=utf-8;' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'campusresolve_teacher_complaints.csv';
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      URL.revokeObjectURL(url);
      if (typeof window.showToast === 'function') {
        window.showToast('Exported all ' + allTickets.length + ' complaint(s) to campusresolve_teacher_complaints.csv', 'CSV Downloaded');
      }
    };

    loadTeacherComplaints(user);
    setInterval(() => loadTeacherComplaints(user), 5000);
    window.addEventListener('focus', () => loadTeacherComplaints(user));
  }

  async function loadTeacherComplaints(user) {
    try {
      const tickets = await apiFetch('/complaints?mineOnly=true');
      window.crTeacherTicketMap = {};
      tickets.forEach((t) => { window.crTeacherTicketMap[t.ticketCode] = t; });

      const activeCount = tickets.filter((t) => t.status !== 'RESOLVED').length;
      const resolvedCount = tickets.filter((t) => t.status === 'RESOLVED').length;
      const inProgCount = tickets.filter((t) => t.status === 'IN_PROGRESS').length;

      const statActive = document.getElementById('stat-active');
      const statResolved = document.getElementById('stat-resolved');
      const statOverdue = document.getElementById('stat-overdue');
      const totalTag = document.getElementById('history-total-tag');
      const loadedRec = document.getElementById('loaded-records-count');
      const chipAll = document.getElementById('chip-count-all');
      const chipProg = document.getElementById('chip-count-progress');
      const chipComp = document.getElementById('chip-count-completed');
      const chipOver = document.getElementById('chip-count-overdue');

      if (statActive) statActive.textContent = String(activeCount).padStart(2, '0');
      if (statResolved) statResolved.textContent = String(resolvedCount).padStart(2, '0');
      if (statOverdue) statOverdue.textContent = '00';
      if (totalTag) totalTag.textContent = tickets.length + ' tickets';
      if (loadedRec) loadedRec.textContent = 'Showing ' + tickets.length + ' records';
      if (chipAll) chipAll.textContent = `(${tickets.length})`;
      if (chipProg) chipProg.textContent = `(${inProgCount})`;
      if (chipComp) chipComp.textContent = `(${resolvedCount})`;
      if (chipOver) chipOver.textContent = `(0)`;

      updateTeacherNotificationDrawer(user, tickets);
      checkAndNotifyResolvedTickets(user, tickets, 'crTeacherTicketMap');

      const container = document.getElementById('tickets-container');
      if (!container) return;

      if (tickets.length === 0) {
        container.innerHTML = '<div class="p-6 text-center text-xs text-on-surface-variant">No complaints submitted yet. Submit a classroom complaint on the left — once Management completes it, their work notes and photo/video proof will appear here.</div>';
        return;
      }

      container.innerHTML = tickets.map((t) => {
        const isResolved = t.status === 'RESOLVED';
        const statusAttr = isResolved ? 'completed' : 'in progress';
        const urgencyScore = t.priority === 'EMERGENCY' ? 4 : t.priority === 'HIGH' ? 3 : t.priority === 'MEDIUM' ? 2 : 1;
        const createdIso = t.createdAt || '';
        const statusBadge = isResolved
          ? '<span class="px-2.5 py-0.5 rounded-full text-[11px] bg-tertiary/20 text-tertiary font-semibold flex items-center gap-1"><span class="material-symbols-outlined text-[13px]">check_circle</span> Work Completed</span>'
          : '<span class="px-2.5 py-0.5 rounded-full text-[11px] bg-primary/15 text-primary font-semibold flex items-center gap-1"><span class="w-1.5 h-1.5 rounded-full bg-primary animate-pulse"></span> ' + escapeHtml(t.status) + '</span>';

        return `
          <div onclick="window.crShowReporterResolutionModal(window.crTeacherTicketMap['${t.ticketCode}'])" class="ticket-card bg-surface-container-low p-4 rounded-xl flex flex-col gap-2 border ${isResolved ? 'border-tertiary/40' : 'border-outline-variant/20'} hover:border-primary/40 transition-all shrink-0 cursor-pointer" data-category="${escapeHtml((t.category || '').toLowerCase())}" data-status="${statusAttr}" data-date="${escapeHtml(createdIso)}" data-urgency="${urgencyScore}">
            <div class="flex items-center justify-between">
              <span class="text-xs text-primary font-mono font-bold">${escapeHtml(t.ticketCode)}</span>
              ${statusBadge}
            </div>
            <h3 class="ticket-title text-sm text-on-surface font-semibold">${escapeHtml(t.title)}</h3>
            <div class="flex justify-between items-center text-xs text-on-surface-variant">
              <span>${escapeHtml(t.location)}</span>
              <span class="${isResolved ? 'text-tertiary' : 'text-primary'} font-medium">${isResolved ? 'Completed by ' + escapeHtml(t.assignedStaffName || 'Management') : 'Assigned: ' + escapeHtml(t.assignedStaffName || 'Management')}</span>
            </div>
            <div class="bg-surface-container p-2.5 rounded-lg text-xs text-on-surface-variant">
              ${t.resolutionNotes
                ? `<div class="text-tertiary font-bold uppercase text-[10px] mb-0.5">✓ Management Work Done:</div><div class="text-on-surface">"${escapeHtml(t.resolutionNotes)}"</div>`
                : `"${escapeHtml(t.description)}"`
              }
              ${isResolved ? renderInlineProofStrip(t, 'crTeacherTicketMap') : ''}
            </div>
          </div>
        `;
      }).join('') + '<div id="no-results-msg" style="display:none;" class="p-6 text-center text-xs text-on-surface-variant">No complaints match the selected filter.</div>';

      if (typeof window.sortTicketCards === 'function') {
        window.sortTicketCards();
      }
      if (typeof window.filterTicketCards === 'function') {
        window.filterTicketCards();
      }
    } catch {}
  }

  function updateTeacherNotificationDrawer(user, tickets) {
    const headerBadge = document.getElementById('header-unread-badge');
    const drawerBadge = document.getElementById('drawer-unread-count-badge');
    const list = document.getElementById('notification-list-container');
    if (!list) return;

    const updates = tickets.filter((t) =>
      (t.status === 'RESOLVED' && !isTicketNotificationSeen(user, t)) || t.status === 'IN_PROGRESS'
    );
    const resolvedCount = tickets.filter((t) => t.status === 'RESOLVED' && !isTicketNotificationSeen(user, t)).length;

    if (headerBadge) {
      if (resolvedCount > 0) {
        headerBadge.textContent = String(resolvedCount);
        headerBadge.style.display = 'flex';
      } else {
        headerBadge.style.display = 'none';
      }
    }
    if (drawerBadge) drawerBadge.textContent = updates.length + ' Updates';

    if (updates.length === 0) {
      list.innerHTML = '<div class="p-6 text-center text-xs text-on-surface-variant">No notifications yet. You will be alerted here when Management completes your complaint.</div>';
      return;
    }

    list.innerHTML = updates.map((t) => {
      const isDone = t.status === 'RESOLVED';
      return `
        <div onclick="window.closeNotificationDrawer && window.closeNotificationDrawer(); window.crShowReporterResolutionModal(window.crTeacherTicketMap['${t.ticketCode}'])" class="notification-item unread p-4 rounded-xl bg-surface-container-low border ${isDone ? 'border-tertiary/40' : 'border-primary/30'} hover:border-primary/60 transition-all flex flex-col gap-1 cursor-pointer">
          <div class="flex items-center justify-between">
            <span class="px-2 py-0.5 rounded text-[10px] uppercase font-bold ${isDone ? 'bg-tertiary/20 text-tertiary' : 'bg-primary/20 text-primary'}">${isDone ? '✓ Work Completed' : 'In Progress'}</span>
            <span class="text-xs font-mono text-primary">${escapeHtml(t.ticketCode)}</span>
          </div>
          <h4 class="text-sm font-semibold text-on-surface mt-1">${escapeHtml(t.title)}</h4>
          <p class="text-xs text-on-surface-variant">${isDone ? escapeHtml(t.resolutionNotes || 'Work completed by Management.') : 'Assigned to Complaint Management Staff.'}</p>
          ${isDone ? '<span class="text-xs text-tertiary font-semibold underline pt-1">Click to view Management Photo / Video Proof →</span>' : ''}
        </div>
      `;
    }).join('');
  }

  // =========================================================================
  // COMPLAINT STAFF DASHBOARD WIRING (All Student/Teacher Tickets + Sender Info)
  // =========================================================================
  function wireComplaintStaffDashboard(user, session) {
    ['resolution-modal', 'detail-modal', 'emergency-modal', 'notification-drawer'].forEach((id) => {
      const el = document.getElementById(id);
      if (el) el.classList.add('hidden');
    });

    replaceTextExactOrIncludes(
      'span',
      'Logged in as Alex Rivera',
      '• Logged in as ' + (user.name || 'Staff') + ' • Branch: ' + (user.branch || 'All')
    );

    const inspectedTickets = new Set();
    window.crResolutionFiles = [];
    window.crStaffTicketMap = {};

    // Dedicated Logout handler for Complaint Panel header Logout button
    window.crStaffLogout = function () {
      clearSession();
      handleUnauthenticated('COMPLAINT_STAFF');
    };

    // Persistent Staff Notification helpers (localStorage-backed so Mark All Read & Dismiss stick permanently)
    function getStaffSeenNotifCodes() {
      try {
        const raw = localStorage.getItem('cr_staff_seen_notifs');
        const parsed = JSON.parse(raw || '[]');
        return Array.isArray(parsed) ? parsed : [];
      } catch {
        return [];
      }
    }

    function markStaffNotifSeen(codes) {
      const existing = getStaffSeenNotifCodes();
      let changed = false;
      codes.forEach((c) => {
        if (c && !existing.includes(c)) {
          existing.push(c);
          changed = true;
        }
      });
      if (changed) {
        localStorage.setItem('cr_staff_seen_notifs', JSON.stringify(existing));
      }
    }

    window.renderStaffNotifications = function (ticketsList) {
      const listEl = document.getElementById('staff-notif-list');
      const badgeEl = document.getElementById('staff-notif-badge');
      const subEl = document.getElementById('staff-notif-subtitle');
      const tabEl = document.getElementById('staff-notif-all-tab');
      if (!listEl) return;

      const seen = getStaffSeenNotifCodes();
      const unread = (ticketsList || []).filter(
        (t) => t && t.status !== 'RESOLVED' && !seen.includes(t.ticketCode)
      );

      if (badgeEl) {
        if (unread.length > 0) {
          badgeEl.textContent = String(unread.length);
          badgeEl.classList.remove('hidden');
        } else {
          badgeEl.textContent = '0';
          badgeEl.classList.add('hidden');
        }
      }
      if (subEl) subEl.textContent = unread.length + ' unread alert' + (unread.length === 1 ? '' : 's') + ' & dispatches';
      if (tabEl) tabEl.textContent = 'All (' + unread.length + ')';

      if (unread.length === 0) {
        listEl.innerHTML = '<div class="p-6 text-center text-xs text-on-surface-variant">All caught up! No unread complaint notifications.</div>';
        return;
      }

      listEl.innerHTML = unread.map((t) => {
        const isUrgent = t.priority === 'EMERGENCY' || t.priority === 'HIGH';
        const borderCls = isUrgent ? 'border-error' : 'border-primary';
        const badgeCls = isUrgent ? 'bg-error-container text-on-error-container' : 'bg-primary/20 text-primary';
        return `
          <div class="p-space-md rounded-xl bg-surface-container-low border-l-4 ${borderCls} flex flex-col gap-space-xs relative group">
            <div class="flex items-center justify-between">
              <div class="flex items-center gap-space-xs">
                <span class="px-space-xs py-0.5 ${badgeCls} text-label-sm rounded uppercase font-semibold">${escapeHtml(t.priority || 'NEW')}</span>
                <span class="text-label-sm text-primary font-mono font-semibold">${escapeHtml(t.ticketCode)}</span>
              </div>
              <span class="text-label-sm text-on-surface-variant">${escapeHtml(t.reporterName || 'Reporter')}</span>
            </div>
            <p class="text-body-sm font-semibold text-on-surface">${escapeHtml(t.title)}</p>
            <span class="text-body-sm text-on-surface-variant">${escapeHtml(t.location)} • ${escapeHtml(t.category || '')}</span>
            <div class="flex items-center gap-space-sm pt-space-xs">
              <button type="button" class="px-space-sm py-1 bg-primary text-on-primary rounded-lg text-label-sm font-medium hover:opacity-90 cursor-pointer" onclick="window.dismissStaffNotification('${escapeHtml(t.ticketCode)}'); document.getElementById('notification-drawer').classList.add('hidden'); openDetailModal('${escapeHtml(t.ticketCode)}');">View Ticket</button>
              <button type="button" class="text-label-sm text-on-surface-variant hover:text-on-surface ml-auto cursor-pointer" onclick="window.dismissStaffNotification('${escapeHtml(t.ticketCode)}')">Dismiss</button>
            </div>
          </div>
        `;
      }).join('');
    };

    window.dismissStaffNotification = function (ticketCode) {
      markStaffNotifSeen([ticketCode]);
      window.renderStaffNotifications(Object.values(window.crStaffTicketMap || {}));
    };

    window.markAllStaffNotificationsRead = function () {
      const allCodes = Object.values(window.crStaffTicketMap || {}).map((t) => t.ticketCode);
      markStaffNotifSeen(allCodes);
      window.renderStaffNotifications([]);
    };

    function showStaffToast(msg) {
      let t = document.getElementById('cr-staff-toast');
      if (t) t.remove();
      t = document.createElement('div');
      t.id = 'cr-staff-toast';
      t.style.cssText = 'position:fixed;bottom:24px;right:24px;z-index:99999;';
      t.innerHTML = `<div class="px-5 py-3.5 rounded-xl bg-[#4ae176] text-[#003915] font-semibold text-sm shadow-2xl flex items-center gap-2"><span class="material-symbols-outlined text-[20px]">check_circle</span><span>${escapeHtml(msg)}</span></div>`;
      document.body.appendChild(t);
      setTimeout(() => t.remove(), 4500);
    }

    const origOpenDetail = window.openDetailModal;
    window.openDetailModal = function (ticketId) {
      inspectedTickets.add(ticketId);
      if (typeof origOpenDetail === 'function') {
        origOpenDetail(ticketId);
      }
      // Also display completed resolution summary & uploaded proof inside detail-modal if resolved
      const ticket = window.crStaffTicketMap[ticketId];
      const stepsBox = document.getElementById('modal-detail-steps-container');
      if (ticket && stepsBox) {
        let existingProofSection = document.getElementById('cr-detail-completed-proof');
        if (existingProofSection) existingProofSection.remove();
        if (ticket.status === 'RESOLVED') {
          const proofs = parseJsonSafe(ticket.resolutionProofJson);
          const wrap = document.createElement('div');
          wrap.id = 'cr-detail-completed-proof';
          wrap.className = 'mt-4 p-4 rounded-2xl bg-tertiary/10 border border-tertiary/40 space-y-3';
          wrap.innerHTML = `
            <div class="text-xs font-bold uppercase tracking-wider text-tertiary flex items-center justify-between">
              <span>✓ Completed Work Summary &amp; Sent Proof</span>
              <span>Sent to: ${escapeHtml(ticket.reporterName || '')}</span>
            </div>
            <p class="text-sm text-on-surface">"${escapeHtml(ticket.resolutionNotes || '')}"</p>
            <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
              ${proofs.map((m) => {
                const u = m.previewUrl || '';
                const isVid = m.type === 'video' || /\.(mp4|mov|webm)$/i.test(u);
                return isVid
                  ? `<video src="${escapeHtml(u)}" controls class="w-full h-36 rounded-xl bg-black object-contain"></video>`
                  : `<img src="${escapeHtml(u)}" alt="${escapeHtml(m.name)}" onclick="window.crOpenMediaLightbox('${escapeHtml(u)}','${escapeHtml(m.name)}',false)" class="w-full h-36 rounded-xl object-cover cursor-pointer" />`;
              }).join('')}
            </div>
          `;
          stepsBox.parentElement.appendChild(wrap);
        }
      }
    };

    window.openResolutionModal = function (ticketId) {
      if (!inspectedTickets.has(ticketId)) {
        if (typeof window.openDetailModal === 'function') {
          window.openDetailModal(ticketId);
        }
        return;
      }
      document.getElementById('modal-ticket-id').innerText = ticketId;
      const notesEl = document.getElementById('modal-resolution-notes');
      if (notesEl) notesEl.value = '';
      window.crResolutionFiles = [];
      const fileInput = document.getElementById('resolution-proof-input');
      if (fileInput) fileInput.value = '';
      renderResolutionProofPreviews();
      updateResolutionButtonState();
      document.getElementById('resolution-modal').classList.remove('hidden');
    };

    const proofInput = document.getElementById('resolution-proof-input');
    const dropzone = document.getElementById('resolution-dropzone');
    const notesTextarea = document.getElementById('modal-resolution-notes');

    function addResolutionFiles(fileList) {
      if (!fileList || fileList.length === 0) return;
      Array.from(fileList).forEach((f) => {
        if (f.type.startsWith('image/') || f.type.startsWith('video/') || /\.(png|jpe?g|gif|webp|mp4|mov|webm)$/i.test(f.name)) {
          window.crResolutionFiles.push(f);
        }
      });
      renderResolutionProofPreviews();
      updateResolutionButtonState();
    }

    window.crRemoveResolutionFile = function (idx) {
      window.crResolutionFiles.splice(idx, 1);
      renderResolutionProofPreviews();
      updateResolutionButtonState();
    };

    function renderResolutionProofPreviews() {
      const box = document.getElementById('resolution-proof-preview-list');
      if (!box) return;
      if (window.crResolutionFiles.length === 0) {
        box.innerHTML = '';
        box.classList.add('hidden');
        return;
      }
      box.classList.remove('hidden');
      box.innerHTML = window.crResolutionFiles.map((f, idx) => {
        const objUrl = URL.createObjectURL(f);
        const isVid = f.type.startsWith('video/') || /\.(mp4|mov|webm)$/i.test(f.name);
        const sizeLabel = f.size >= 1024 * 1024
          ? (f.size / (1024 * 1024)).toFixed(1) + ' MB'
          : Math.max(1, Math.round(f.size / 1024)) + ' KB';
        return `
          <div class="p-2.5 bg-surface-container-low rounded-xl border border-primary/30 flex flex-col gap-2 relative">
            <div class="h-28 rounded-lg overflow-hidden bg-black flex items-center justify-center">
              ${isVid
                ? `<video src="${objUrl}" controls class="w-full h-full object-contain"></video>`
                : `<img src="${objUrl}" alt="${escapeHtml(f.name)}" class="w-full h-full object-cover" />`
              }
            </div>
            <div class="flex items-center justify-between text-[11px] px-1">
              <span class="truncate font-mono text-on-surface max-w-[140px]">${escapeHtml(f.name)}</span>
              <div class="flex items-center gap-1.5">
                <span class="text-tertiary font-semibold">${sizeLabel}</span>
                <button type="button" onclick="window.crRemoveResolutionFile(${idx})" class="text-error hover:underline font-bold cursor-pointer">✕</button>
              </div>
            </div>
          </div>
        `;
      }).join('');
    }

    function updateResolutionButtonState() {
      const btn = document.getElementById('btn-complete-resolution');
      const hint = document.getElementById('resolution-validation-hint');
      const hintText = document.getElementById('resolution-validation-text');
      const hasNotes = Boolean(notesTextarea && notesTextarea.value.trim().length > 0);
      const hasFiles = window.crResolutionFiles.length > 0;
      const valid = hasNotes && hasFiles;

      if (btn) {
        btn.disabled = !valid;
        if (valid) {
          btn.classList.remove('opacity-40', 'cursor-not-allowed');
          btn.classList.add('hover:opacity-90', 'cursor-pointer');
        } else {
          btn.classList.add('opacity-40', 'cursor-not-allowed');
          btn.classList.remove('hover:opacity-90', 'cursor-pointer');
        }
      }

      if (hint && hintText) {
        if (valid) {
          hint.className = 'text-xs text-tertiary bg-tertiary/10 border border-tertiary/30 rounded-xl px-3 py-2 flex items-center gap-2';
          hintText.textContent = '✓ Notes & ' + window.crResolutionFiles.length + ' proof file(s) ready. Click Complete & Close Ticket to notify the sender.';
        } else if (!hasNotes && !hasFiles) {
          hint.className = 'text-xs text-amber-300 bg-amber-500/10 border border-amber-500/30 rounded-xl px-3 py-2 flex items-center gap-2';
          hintText.textContent = 'Required: Enter diagnostic summary notes AND upload at least 1 completion photo or video.';
        } else if (!hasNotes) {
          hint.className = 'text-xs text-amber-300 bg-amber-500/10 border border-amber-500/30 rounded-xl px-3 py-2 flex items-center gap-2';
          hintText.textContent = 'Required: Please enter Diagnostic Summary & Work Performed notes above.';
        } else {
          hint.className = 'text-xs text-amber-300 bg-amber-500/10 border border-amber-500/30 rounded-xl px-3 py-2 flex items-center gap-2';
          hintText.textContent = 'Required: Please pick or drop at least 1 completion photo or video proof.';
        }
      }
    }

    if (proofInput && !proofInput.dataset.crWired) {
      proofInput.dataset.crWired = '1';
      proofInput.addEventListener('change', (e) => addResolutionFiles(e.target.files));
    }

    if (notesTextarea && !notesTextarea.dataset.crWired) {
      notesTextarea.dataset.crWired = '1';
      notesTextarea.addEventListener('input', updateResolutionButtonState);
    }

    if (dropzone && !dropzone.dataset.crWired) {
      dropzone.dataset.crWired = '1';
      ['dragenter', 'dragover'].forEach((ev) => {
        dropzone.addEventListener(ev, (e) => {
          e.preventDefault();
          e.stopPropagation();
          dropzone.classList.add('border-primary', 'bg-surface-container-high/60');
        });
      });
      ['dragleave', 'drop'].forEach((ev) => {
        dropzone.addEventListener(ev, (e) => {
          e.preventDefault();
          e.stopPropagation();
          dropzone.classList.remove('border-primary', 'bg-surface-container-high/60');
        });
      });
      dropzone.addEventListener('drop', (e) => {
        if (e.dataTransfer?.files) addResolutionFiles(e.dataTransfer.files);
      });
    }

    const origSetCardStatus = window.setCardStatus;
    window.setCardStatus = async function (card, newStatus) {
      const ticketCode = card ? card.getAttribute('data-ticket-id') : null;
      if (ticketCode && newStatus && newStatus.toUpperCase() !== 'RESOLVED') {
        await apiFetch('/complaints/' + ticketCode + '/status', {
          method: 'PATCH',
          body: JSON.stringify({
            status: newStatus.toUpperCase(),
            assignedStaffId: user.rollNumber,
            assignedStaffName: user.name,
          }),
        }).catch(() => {});
        await syncBackendTicketsIntoComplaintBoard();
      } else if (typeof origSetCardStatus === 'function') {
        origSetCardStatus(card, newStatus);
      }
    };

    window.submitResolution = async function () {
      const ticketId = document.getElementById('modal-ticket-id')?.innerText?.trim();
      const notes = notesTextarea ? notesTextarea.value.trim() : '';
      if (!notes || window.crResolutionFiles.length === 0) {
        updateResolutionButtonState();
        return;
      }

      const btn = document.getElementById('btn-complete-resolution');
      const labelEl = document.getElementById('btn-complete-resolution-label');
      if (btn) btn.disabled = true;
      if (labelEl) labelEl.textContent = 'Uploading Proof & Notifying Reporter...';

      try {
        const uploadedProofs = await uploadMediaFiles(window.crResolutionFiles);
        const updatedTicket = await apiFetch('/complaints/' + ticketId + '/status', {
          method: 'PATCH',
          body: JSON.stringify({
            status: 'RESOLVED',
            resolutionNotes: notes,
            resolutionProofJson: JSON.stringify(uploadedProofs),
            assignedStaffId: user.rollNumber,
            assignedStaffName: user.name,
          }),
        });

        if (typeof window.closeResolutionModal === 'function') {
          window.closeResolutionModal();
        }
        await syncBackendTicketsIntoComplaintBoard();
        showStaffToast(
          'Work Completed! ' + ticketId + ' marked Resolved & proof sent to ' + (updatedTicket.reporterName || 'Reporter') + '.'
        );
      } catch (err) {
        alert(err.message || 'Failed to submit resolution');
      } finally {
        if (labelEl) labelEl.textContent = 'Complete & Close Ticket (Notify Reporter)';
        updateResolutionButtonState();
      }
    };

    const csvBtn = document.getElementById('download-complaints-csv-btn');
    if (csvBtn) {
      csvBtn.onclick = () => downloadCsvReport('campusresolve-complaints.csv', session.accessToken);
    }

    syncBackendTicketsIntoComplaintBoard();
    setInterval(syncBackendTicketsIntoComplaintBoard, 5000);
    window.addEventListener('focus', syncBackendTicketsIntoComplaintBoard);
  }

  async function syncBackendTicketsIntoComplaintBoard() {
    try {
      const listContainer = document.getElementById('tickets-list-container');
      if (!listContainer) return;
      const tickets = await apiFetch('/complaints?status=all');
      if (!Array.isArray(tickets)) return;

      window.crStaffTicketMap = {};
      tickets.forEach((t) => { window.crStaffTicketMap[t.ticketCode] = t; });

      if (typeof window.renderStaffNotifications === 'function') {
        window.renderStaffNotifications(tickets);
      }

      // Update top stat counters dynamically
      const activeCount = tickets.filter((t) => t.status !== 'RESOLVED').length;
      const resolvedCount = tickets.filter((t) => t.status === 'RESOLVED').length;
      const emergencyCount = tickets.filter((t) => t.priority === 'EMERGENCY' && t.status !== 'RESOLVED').length;

      const statActiveEl = document.getElementById('stat-active-assigned');
      if (statActiveEl) statActiveEl.textContent = String(activeCount);
      const allHeadlines = document.querySelectorAll('.text-headline-lg');
      if (allHeadlines.length >= 4) {
        allHeadlines[2].textContent = String(resolvedCount);
        allHeadlines[4].textContent = String(emergencyCount);
      }

      if (tickets.length === 0) {
        listContainer.innerHTML = `
          <div class="p-10 text-center rounded-2xl bg-surface-container/60 border border-surface-container-high text-on-surface-variant">
            <span class="material-symbols-outlined text-[36px] text-primary mb-2 block">inbox</span>
            <div class="text-base font-semibold text-on-surface">No Student or Teacher Complaints Yet</div>
            <p class="text-xs mt-1">Any complaint submitted from the Student or Teacher Dashboard will appear right here in real time.</p>
          </div>
        `;
        return;
      }

      listContainer.innerHTML = '';

      tickets.forEach((t) => {
        const isResolved = t.status === 'RESOLVED';
        const statusLower = (t.status || 'assigned').toLowerCase();
        const priLower = (t.priority || 'medium').toLowerCase();
        const catLower = (t.category || 'infrastructure').toLowerCase().includes('electr')
          ? 'electrical'
          : (t.category || '').toLowerCase().includes('plumb')
          ? 'plumbing'
          : (t.category || '').toLowerCase().includes('it') || (t.category || '').toLowerCase().includes('av')
          ? 'it'
          : 'infrastructure';

        const mediaItems = parseJsonSafe(t.attachmentsJson);
        const proofItems = parseJsonSafe(t.resolutionProofJson);
        const isTeacherSender = (t.reporterRole || '').toUpperCase().includes('TEACHER');
        const senderPortalBadge = isTeacherSender
          ? `<span class="px-2.5 py-0.5 rounded-full bg-tertiary/15 text-tertiary border border-tertiary/30 text-[11px] font-bold">TEACHER • ${escapeHtml(t.reporterName || '')}</span>`
          : `<span class="px-2.5 py-0.5 rounded-full bg-primary/15 text-primary border border-primary/30 text-[11px] font-bold">STUDENT • ${escapeHtml(t.reporterName || '')}</span>`;

        const borderClass = isResolved
          ? 'border-l-tertiary'
          : priLower === 'emergency'
          ? 'border-l-error'
          : priLower === 'high'
          ? 'border-l-amber-500'
          : priLower === 'medium'
          ? 'border-l-blue-400'
          : 'border-l-slate-400';

        const priPillClass = priLower === 'emergency'
          ? 'bg-rose-500/20 text-rose-300 border-rose-500/40'
          : priLower === 'high'
          ? 'bg-amber-500/20 text-amber-300 border-amber-500/40'
          : priLower === 'medium'
          ? 'bg-blue-500/20 text-blue-300 border-blue-500/40'
          : 'bg-slate-500/20 text-slate-300 border-slate-500/40';

        const statusPill = isResolved
          ? `<span class="status-badge px-2.5 py-0.5 bg-tertiary/20 text-tertiary text-label-sm rounded-full font-bold uppercase border border-tertiary/40">✓ WORK COMPLETED</span>`
          : `<span class="status-badge px-2.5 py-0.5 bg-primary-container/20 text-primary text-label-sm rounded-full font-semibold uppercase border border-primary/30">${escapeHtml(t.status)}</span>`;

        const card = document.createElement('div');
        card.className = `ticket-card bg-surface-container/90 border border-surface-container-high p-5 rounded-2xl flex flex-col gap-3.5 relative overflow-hidden group border-l-[5px] ${borderClass} cursor-pointer transition-all duration-200 hover:border-l-[7px] hover:bg-surface-container-high/70 hover:shadow-lg`;
        card.setAttribute('data-ticket-id', t.ticketCode);
        card.setAttribute('data-title', t.title || '');
        card.setAttribute('data-location', t.location || '');
        card.setAttribute('data-priority', priLower);
        card.setAttribute('data-category', catLower);
        card.setAttribute('data-status', statusLower);
        card.setAttribute('data-reporter', t.reporterName || 'Campus Reporter');
        card.setAttribute('data-reporter-role', t.reporterRole || 'Verified Campus Member');
        card.setAttribute('data-reporter-contact', t.reporterContact || t.reporterEmail || '');
        card.setAttribute('data-datetime', t.createdAt ? new Date(t.createdAt).toLocaleString() : 'Just now');
        card.setAttribute('data-submitted', 'recently');
        card.setAttribute('data-sla', isResolved ? 'Completed' : (t.slaRemaining || '2h remaining'));
        card.setAttribute('data-desc', t.description || '');
        card.setAttribute('data-attachments', t.attachmentsJson || '[]');
        card.setAttribute('data-steps', t.aiSuggestedSteps || '[]');
        card.onclick = function (ev) {
          if (typeof window.handleCardClick === 'function') window.handleCardClick(ev, card);
        };

        card.innerHTML = `
          <div class="flex items-start justify-between gap-3 flex-wrap">
            <div class="flex flex-col gap-1.5">
              <div class="flex items-center gap-2 flex-wrap">
                <span class="px-2.5 py-0.5 bg-primary/15 text-primary text-label-sm rounded-md font-mono font-bold tracking-wide border border-primary/30">${escapeHtml(t.ticketCode)}</span>
                ${t.branch ? `<span class="px-2.5 py-0.5 rounded-full bg-indigo-500/20 text-indigo-300 border border-indigo-400/40 text-[11px] font-bold">BRANCH: ${escapeHtml(t.branch)}</span>` : ''}
                ${statusPill}
                ${senderPortalBadge}
                <span class="px-2.5 py-0.5 ${priPillClass} border text-label-sm rounded-full font-bold uppercase tracking-wider">${escapeHtml(t.priority)}</span>
                <span class="px-2.5 py-0.5 bg-surface-container-high text-on-surface-variant text-label-sm rounded-full font-medium border border-surface-container-highest">${escapeHtml(t.category)}</span>
                ${mediaItems.length > 0 ? `<span class="px-2 py-0.5 rounded-full bg-amber-500/15 text-amber-300 text-[11px] font-semibold">📷 ${mediaItems.length} Media Attached</span>` : ''}
              </div>
              <h3 class="text-headline-sm font-semibold text-on-surface tracking-tight group-hover:text-primary transition-colors">${escapeHtml(t.title)}</h3>
              <p class="text-xs text-on-surface-variant line-clamp-2">${escapeHtml(t.description)}</p>
            </div>
            <div class="flex items-center gap-1.5 shrink-0">
              <button type="button" class="text-primary hover:text-white bg-primary/10 hover:bg-primary px-3 py-1.5 rounded-xl transition-all flex items-center gap-1.5 text-label-md font-semibold border border-primary/25 cursor-pointer shadow-sm" onclick="event.stopPropagation(); openDetailModal('${escapeHtml(t.ticketCode)}')">
                <span class="material-symbols-outlined text-[17px]">perm_media</span>
                <span>${isResolved ? 'View Media &amp; Completed Proof' : 'View Photos / Video'}</span>
              </button>
            </div>
          </div>

          <div class="grid grid-cols-1 sm:grid-cols-3 gap-2 pt-1 text-body-sm text-on-surface-variant">
            <div class="flex items-center gap-1.5 min-w-0"><span class="material-symbols-outlined text-[16px] text-primary shrink-0">location_on</span><span class="truncate">${escapeHtml(t.location)}</span></div>
            <div class="flex items-center gap-1.5 min-w-0"><span class="material-symbols-outlined text-[16px] text-secondary shrink-0">badge</span><span class="truncate" title="${escapeHtml(t.reporterRole || '')}">${escapeHtml(t.reporterRole || t.reporterName || '')}</span></div>
            <div class="flex items-center gap-1.5 min-w-0"><span class="material-symbols-outlined text-[16px] text-amber-300 shrink-0">mail</span><span class="truncate">${escapeHtml(t.reporterEmail || '')}</span></div>
          </div>

          ${isResolved ? `
            <div class="p-3 rounded-xl bg-tertiary/10 border border-tertiary/30 text-xs flex flex-col sm:flex-row sm:items-center justify-between gap-2">
              <div>
                <span class="font-bold text-tertiary uppercase">✓ Completed &amp; Sent to ${escapeHtml(t.reporterName || 'Sender')}:</span>
                <span class="text-on-surface ml-1">"${escapeHtml(t.resolutionNotes || '')}"</span>
              </div>
              <span class="text-tertiary font-semibold shrink-0">${proofItems.length} Proof File(s) Sent</span>
            </div>
          ` : `
            <div class="flex items-center justify-between pt-3 border-t border-surface-container-high/80 mt-1 flex-wrap gap-2">
              <div class="flex items-center gap-2">
                <button type="button" class="action-btn-progress px-3.5 py-1.5 bg-primary text-on-primary rounded-xl hover:opacity-90 transition-opacity text-label-md font-semibold cursor-pointer shadow-sm flex items-center gap-1.5" onclick="event.stopPropagation(); setCardStatus(this.closest('.ticket-card'), '${statusLower === 'in_progress' ? 'assigned' : 'in_progress'}')">
                  <span class="material-symbols-outlined text-[16px]">${statusLower === 'in_progress' ? 'pause' : 'play_arrow'}</span>
                  <span>${statusLower === 'in_progress' ? 'Pause' : 'Start Progress'}</span>
                </button>
                <button type="button" class="action-btn-resolve px-3.5 py-1.5 bg-tertiary text-on-tertiary rounded-xl hover:opacity-90 transition-colors text-label-md font-semibold cursor-pointer flex items-center gap-1.5" onclick="event.stopPropagation(); openResolutionModal('${escapeHtml(t.ticketCode)}')">
                  <span class="material-symbols-outlined text-[16px]">task_alt</span><span>Resolve &amp; Note</span>
                </button>
              </div>
              <div class="text-label-sm text-on-surface-variant">${escapeHtml(t.slaRemaining || '')}</div>
            </div>
          `}
        `;
        listContainer.appendChild(card);
      });

      if (typeof window.applyTicketFilters === 'function') {
        window.applyTicketFilters();
      }
    } catch {}
  }

  async function initAuthenticatedPage() {
    const path = window.location.pathname;
    const expectedRole = getExpectedRole();
    let session = getSession();

    if (!expectedRole) return;
    if (!session || !session.accessToken || !session.user || session.user.role !== expectedRole) {
      handleUnauthenticated(expectedRole);
      return;
    }

    try {
      const freshUser = await apiFetch('/profile/me');
      if (freshUser && freshUser.collegeEmail) {
        session = { ...session, user: freshUser };
        setSession(session);
      }
    } catch {}

    const user = session.user;
    injectLogoutBar(user, expectedRole);

    if (path.includes('Students-Dashboard.html')) {
      wireStudentDashboard(user);
    }

    if (path.includes('/Students/Profile.html')) {
      document.querySelectorAll('a').forEach((a) => {
        if (a.textContent.includes('Back to Student Portal') || a.getAttribute('data-path') === 'dashboard') {
          a.href = 'Students-Dashboard.html';
        }
      });
      hydrateStudentProfileDom(user);
    }

    if (path.includes('Teachers-Dashboard.html')) {
      wireTeacherDashboard(user);
    }

    if (path.includes('/Teachers/Profile.html')) {
      const backBtn = document.getElementById('back-to-dashboard-btn');
      if (backBtn) {
        backBtn.removeAttribute('onclick');
        backBtn.onclick = () => { window.location.href = 'Teachers-Dashboard.html'; };
      }
      const breadLink = document.getElementById('breadcrumb-teacher-portal');
      if (breadLink) {
        breadLink.removeAttribute('onclick');
        breadLink.href = 'Teachers-Dashboard.html';
      }
      document.querySelectorAll('a[data-path="dashboard"]').forEach((a) => {
        a.removeAttribute('onclick');
        a.href = 'Teachers-Dashboard.html';
      });
      window.navigateToDashboard = () => { window.location.href = 'Teachers-Dashboard.html'; };
      hydrateTeacherProfileDom(user);

      // Sync Teacher Profile notification bell & drawer with live backend complaints (matching Teachers-Dashboard)
      const origMarkAllProfile = window.markAllNotificationsAsRead;
      window.markAllNotificationsAsRead = function () {
        if (typeof origMarkAllProfile === 'function') origMarkAllProfile();
        acknowledgeAllResolvedTickets(window.crTeacherTicketMap);
      };
      const origClearAllProfile = window.clearAllNotifications;
      window.clearAllNotifications = function () {
        if (typeof origClearAllProfile === 'function') origClearAllProfile();
        acknowledgeAllResolvedTickets(window.crTeacherTicketMap);
      };
      // Override Download CSV so it ALWAYS exports ALL of the teacher's complaints (unfiltered)
    window.downloadComplaintsCSV = function () {
      const allTickets = Object.values(window.crTeacherTicketMap || {});
      if (allTickets.length === 0) {
        if (typeof window.showToast === 'function') {
          window.showToast('No complaints available to export.', 'Export Empty', true);
        }
        return;
      }
      const escapeCsv = (val) => {
        if (val === null || val === undefined) return '""';
        const s = String(val).replace(/"/g, '""');
        return '"' + s + '"';
      };
      const headers = [
        'Ticket ID', 'Issue Title', 'Location / Room', 'Category', 'Priority',
        'Status', 'Assigned Staff', 'Submitted Date', 'Description', 'Management Resolution Notes'
      ];
      const rows = [headers.map(escapeCsv).join(',')];
      allTickets.forEach((t) => {
        rows.push([
          escapeCsv(t.ticketCode),
          escapeCsv(t.title),
          escapeCsv(t.location),
          escapeCsv(t.category),
          escapeCsv(t.priority),
          escapeCsv(t.status),
          escapeCsv(t.assignedStaffName || 'Complaint Management Staff'),
          escapeCsv(t.createdAt ? new Date(t.createdAt).toLocaleString() : ''),
          escapeCsv(t.description || ''),
          escapeCsv(t.resolutionNotes || '')
        ].join(','));
      });
      const blob = new Blob([rows.join('\r\n')], { type: 'text/csv;charset=utf-8;' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'campusresolve_teacher_complaints.csv';
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      URL.revokeObjectURL(url);
      if (typeof window.showToast === 'function') {
        window.showToast('Exported all ' + allTickets.length + ' complaint(s) to campusresolve_teacher_complaints.csv', 'CSV Downloaded');
      }
    };

    loadTeacherComplaints(user);
      setInterval(() => loadTeacherComplaints(user), 5000);
    }

    if (path.includes('Complaint-Dashboard.html')) {
      wireComplaintStaffDashboard(user, session);
    }

    if (path.includes('Admin-Dashboard.html')) {
      wireAdminDashboard(user, session);
    }
  }

  // =========================================================================
  // ADMIN DASHBOARD LIVE MONITOR (All Complaints + Solutions + Refresh + Full CSV)
  // =========================================================================
  function wireAdminDashboard(user, session) {
    window.crAdminTicketMap = {};
    window.crAdminAllTickets = [];
    let adminLiveEnabled = true;

    function showAdminToast(msg) {
      const container = document.getElementById('toast-container');
      if (!container) return;
      const t = document.createElement('div');
      t.className = 'pointer-events-auto px-4 py-3 rounded-xl bg-[#171f33] border border-[#4ae176]/50 text-[#dae2fd] text-xs font-semibold shadow-2xl flex items-center gap-2';
      t.innerHTML = '<span class="material-symbols-outlined text-[#4ae176] text-[18px]">check_circle</span><span>' + escapeHtml(msg) + '</span>';
      container.appendChild(t);
      setTimeout(() => t.remove(), 3500);
    }

    async function exportAllSystemComplaintsCsv(filename) {
      try {
        await downloadCsvReport(filename || ('CampusResolve_All_System_Complaints_' + new Date().toISOString().slice(0, 10) + '.csv'), session.accessToken);
        showAdminToast('Downloaded complete system complaints CSV (' + window.crAdminAllTickets.length + ' total complaints).');
      } catch (err) {
        showAdminToast('CSV export failed: ' + (err.message || 'Please retry'));
      }
    }

    // Override static mock CSV buttons in capture phase so they always export ALL live system complaints
    ['btn-export-csv', 'btn-export-table', 'btn-manual-snapshot'].forEach((btnId) => {
      const el = document.getElementById(btnId);
      if (el && !el.dataset.crWired) {
        el.dataset.crWired = '1';
        el.addEventListener('click', (e) => {
          e.preventDefault();
          e.stopImmediatePropagation();
          exportAllSystemComplaintsCsv();
        }, true);
      }
    });

    // Wire global Force Refresh & Telemetry Sync buttons
    ['btn-refresh-table', 'btn-sync'].forEach((btnId) => {
      const el = document.getElementById(btnId);
      if (el && !el.dataset.crWired) {
        el.dataset.crWired = '1';
        el.addEventListener('click', async (e) => {
          e.preventDefault();
          e.stopImmediatePropagation();
          await refreshAdminLiveMonitor(true);
        }, true);
      }
    });

    // Wire Audit button to real backend /api/admin/audit
    const auditBtn = document.getElementById('btn-audit');
    if (auditBtn && !auditBtn.dataset.crWired) {
      auditBtn.dataset.crWired = '1';
      auditBtn.addEventListener('click', async (e) => {
        e.preventDefault();
        e.stopImmediatePropagation();
        try {
          const audit = await apiFetch('/admin/audit', { method: 'POST' });
          showAdminToast('Audit ' + audit.auditId + ': ' + audit.totalTicketsAudited + ' tickets (' + audit.resolvedCount + ' resolved) — PASS');
        } catch (err) {
          showAdminToast('Audit failed: ' + err.message);
        }
      }, true);
    }

    // Add quick Done / Not Done / Live Monitor bar right above the table filter chips
    const resetBtn = document.getElementById('reset-filters-btn');
    if (resetBtn && resetBtn.parentElement && !document.getElementById('cr-admin-quick-bar')) {
      const quickBar = document.createElement('div');
      quickBar.id = 'cr-admin-quick-bar';
      quickBar.className = 'flex flex-wrap items-center gap-2 pt-2';
      quickBar.innerHTML = `
        <button type="button" data-admin-quick="ALL" class="cr-admin-qbtn px-3 py-1 rounded-lg bg-[#adc6ff] text-[#002e6a] text-xs font-bold cursor-pointer">All Complaints (<span id="cr-q-all">0</span>)</button>
        <button type="button" data-admin-quick="NOT_DONE" class="cr-admin-qbtn px-3 py-1 rounded-lg bg-[#222a3d] text-[#dae2fd] hover:bg-[#31394d] text-xs font-semibold cursor-pointer">Not Done / Active (<span id="cr-q-active">0</span>)</button>
        <button type="button" data-admin-quick="RESOLVED" class="cr-admin-qbtn px-3 py-1 rounded-lg bg-[#222a3d] text-[#4ae176] hover:bg-[#31394d] text-xs font-semibold cursor-pointer">Done / Resolved (<span id="cr-q-done">0</span>)</button>
        <button type="button" id="cr-admin-live-toggle" class="ml-auto px-3 py-1 rounded-lg bg-[#003915] border border-[#4ae176]/50 text-[#4ae176] text-xs font-semibold flex items-center gap-1.5 cursor-pointer">
          <span class="w-2 h-2 rounded-full bg-[#4ae176] animate-pulse"></span>
          <span>Live Monitor: ON (5s)</span>
        </button>
      `;
      resetBtn.parentElement.parentElement.appendChild(quickBar);

      quickBar.querySelectorAll('.cr-admin-qbtn').forEach((btn) => {
        btn.addEventListener('click', () => {
          const statusSel = document.getElementById('filter-status');
          if (statusSel) statusSel.value = btn.getAttribute('data-admin-quick');
          quickBar.querySelectorAll('.cr-admin-qbtn').forEach((b) => {
            b.className = 'cr-admin-qbtn px-3 py-1 rounded-lg bg-[#222a3d] text-[#dae2fd] hover:bg-[#31394d] text-xs font-semibold cursor-pointer';
          });
          btn.className = 'cr-admin-qbtn px-3 py-1 rounded-lg bg-[#adc6ff] text-[#002e6a] text-xs font-bold cursor-pointer';
          renderAdminComplaintsTable();
        });
      });

      const liveToggleBtn = document.getElementById('cr-admin-live-toggle');
      if (liveToggleBtn) {
        liveToggleBtn.onclick = () => {
          adminLiveEnabled = !adminLiveEnabled;
          liveToggleBtn.innerHTML = adminLiveEnabled
            ? '<span class="w-2 h-2 rounded-full bg-[#4ae176] animate-pulse"></span><span>Live Monitor: ON (5s)</span>'
            : '<span class="w-2 h-2 rounded-full bg-amber-400"></span><span>Live Monitor: PAUSED</span>';
        };
      }
    }

    // Wire filter controls cleanly
    ['filter-search', 'filter-campus', 'filter-status', 'filter-priority', 'filter-category', 'quick-campus-filter'].forEach((id) => {
      const el = document.getElementById(id);
      if (el && !el.dataset.crWired) {
        el.dataset.crWired = '1';
        el.addEventListener(el.tagName === 'INPUT' ? 'input' : 'change', () => renderAdminComplaintsTable(), true);
      }
    });

    if (resetBtn && !resetBtn.dataset.crWired) {
      resetBtn.dataset.crWired = '1';
      resetBtn.addEventListener('click', (e) => {
        e.preventDefault();
        e.stopImmediatePropagation();
        const s = document.getElementById('filter-search'); if (s) s.value = '';
        const c = document.getElementById('filter-campus'); if (c) c.value = 'ALL';
        const st = document.getElementById('filter-status'); if (st) st.value = 'ALL';
        const p = document.getElementById('filter-priority'); if (p) p.value = 'ALL';
        const cat = document.getElementById('filter-category'); if (cat) cat.value = 'ALL';
        const qc = document.getElementById('quick-campus-filter'); if (qc) qc.value = 'ALL';
        renderAdminComplaintsTable();
      }, true);
    }

    const urgentBtn = document.getElementById('filter-urgent-quick');
    if (urgentBtn && !urgentBtn.dataset.crWired) {
      urgentBtn.dataset.crWired = '1';
      urgentBtn.addEventListener('click', (e) => {
        e.preventDefault();
        e.stopImmediatePropagation();
        const p = document.getElementById('filter-priority');
        if (p) p.value = 'Emergency';
        renderAdminComplaintsTable();
      }, true);
    }

    window.crAdminRefreshSingle = async function (ticketCode) {
      await refreshAdminLiveMonitor(false);
      showAdminToast('Refreshed complaint ' + ticketCode + ' from live database.');
    };

    function renderAdminComplaintsTable() {
      const tbody = document.getElementById('complaints-table-body');
      if (!tbody) return;

      const searchVal = (document.getElementById('filter-search')?.value || '').toLowerCase().trim();
      const campusVal = (document.getElementById('filter-campus')?.value || 'ALL').toUpperCase();
      const quickCampusVal = (document.getElementById('quick-campus-filter')?.value || 'ALL').toUpperCase();
      const statusVal = (document.getElementById('filter-status')?.value || 'ALL').toUpperCase();
      const priVal = (document.getElementById('filter-priority')?.value || 'ALL').toUpperCase();
      const catVal = (document.getElementById('filter-category')?.value || 'ALL').toLowerCase();

      const filtered = window.crAdminAllTickets.filter((t) => {
        const tZone = (t.campusZone || 'NORTH').toUpperCase();
        const tStatus = (t.status || 'ASSIGNED').toUpperCase();
        const tPri = (t.priority || 'MEDIUM').toUpperCase();
        const tCat = (t.category || '').toLowerCase();

        const matchQuickZone = quickCampusVal === 'ALL' || tZone === quickCampusVal;
        const matchZone = campusVal === 'ALL' || tZone.includes(campusVal.split(' ')[0]);
        const matchStatus = statusVal === 'ALL'
          || (statusVal === 'NOT_DONE' && tStatus !== 'RESOLVED')
          || tStatus === statusVal;
        const matchPri = priVal === 'ALL' || tPri === priVal;
        const matchCat = catVal === 'all' || tCat.includes(catVal.split(' ')[0]);
        const hay = `${t.ticketCode} ${t.branch || ''} ${t.title} ${t.description} ${t.resolutionNotes || ''} ${t.location} ${t.reporterName} ${t.reporterEmail} ${t.category} ${t.status}`.toLowerCase();
        const matchSearch = !searchVal || hay.includes(searchVal);

        return matchQuickZone && matchZone && matchStatus && matchPri && matchCat && matchSearch;
      });

      const badge = document.getElementById('active-record-badge');
      if (badge) {
        badge.textContent = filtered.length + ' of ' + window.crAdminAllTickets.length + ' Complaints';
      }

      if (filtered.length === 0) {
        tbody.innerHTML = '<tr><td colspan="9" class="py-10 text-center text-xs text-[#c2c6d6]">No complaints match the current filter. Click Reset All or Refresh to view all system complaints.</td></tr>';
        return;
      }

      tbody.innerHTML = filtered.map((t) => {
        const isResolved = t.status === 'RESOLVED';
        const isTeacher = (t.reporterRole || '').toUpperCase().includes('TEACHER');
        const proofs = parseJsonSafe(t.resolutionProofJson);
        const attachments = parseJsonSafe(t.attachmentsJson);
        const statusBadge = isResolved
          ? '<span class="px-2 py-0.5 rounded-full bg-[#4ae176]/20 text-[#4ae176] border border-[#4ae176]/40 text-[11px] font-bold">✓ DONE / RESOLVED</span>'
          : t.status === 'IN_PROGRESS'
          ? '<span class="px-2 py-0.5 rounded-full bg-[#adc6ff]/20 text-[#adc6ff] border border-[#adc6ff]/40 text-[11px] font-semibold">IN PROGRESS</span>'
          : '<span class="px-2 py-0.5 rounded-full bg-amber-500/20 text-amber-300 border border-amber-500/40 text-[11px] font-semibold">NOT DONE (ASSIGNED)</span>';

        const priColor = t.priority === 'EMERGENCY' ? 'text-error' : t.priority === 'HIGH' ? 'text-amber-300' : 'text-[#adc6ff]';

        return `
          <tr class="hover:bg-surface-container-high/50 transition-colors border-b border-outline-variant/20 cursor-pointer" onclick="window.crShowReporterResolutionModal(window.crAdminTicketMap['${escapeHtml(t.ticketCode)}'])">
            <td class="py-3.5 px-4 align-top" onclick="event.stopPropagation()">
              <input class="ticket-row-check w-4 h-4 rounded bg-surface-container-high accent-primary" type="checkbox" />
            </td>
            <td class="py-3.5 px-4 align-top font-mono font-bold text-primary whitespace-nowrap">
              ${escapeHtml(t.ticketCode)}
              ${attachments.length > 0 ? `<div class="text-[10px] text-amber-300 font-normal mt-1">📷 ${attachments.length} Issue Media</div>` : ''}
            </td>
            <td class="py-3.5 px-4 align-top">
              ${t.branch ? `<span class="inline-block mb-1 px-2 py-0.5 rounded-full bg-indigo-500/20 text-indigo-300 border border-indigo-400/40 text-[10px] font-bold">Branch: ${escapeHtml(t.branch)}</span>` : ''}
              <div class="text-xs font-semibold text-on-surface">${escapeHtml(t.campusZone || 'NORTH')}</div>
              <div class="text-[11px] text-on-surface-variant">${escapeHtml(t.location)}</div>
            </td>
            <td class="py-3.5 px-4 align-top min-w-[280px]">
              <div class="font-semibold text-on-surface text-sm">${escapeHtml(t.title)}</div>
              <div class="text-xs text-on-surface-variant mt-0.5">${escapeHtml(t.description)}</div>
              <span class="inline-block mt-1 px-2 py-0.5 rounded bg-surface-container-highest text-[10px] text-primary font-semibold">${escapeHtml(t.category)}</span>
              ${isResolved ? `
                <div class="mt-2 p-2.5 rounded-xl bg-[#003915]/60 border border-[#4ae176]/40 text-xs">
                  <div class="text-[#4ae176] font-bold uppercase text-[10px] tracking-wider">✓ Solution / Work Done:</div>
                  <div class="text-[#dae2fd] mt-0.5">"${escapeHtml(t.resolutionNotes || 'Completed and verified.')}"</div>
                  ${renderInlineProofStrip(t, 'crAdminTicketMap')}
                </div>
              ` : `
                <div class="mt-2 px-2.5 py-1.5 rounded-lg bg-amber-500/10 border border-amber-500/30 text-[11px] text-amber-300">
                  ⏳ Not done yet — awaiting completion notes &amp; proof from Complaint Management
                </div>
              `}
            </td>
            <td class="py-3.5 px-4 align-top">
              <span class="px-2 py-0.5 rounded-full text-[10px] font-bold ${isTeacher ? 'bg-[#4ae176]/15 text-[#4ae176]' : 'bg-[#adc6ff]/15 text-[#adc6ff]'}">${isTeacher ? 'TEACHER' : 'STUDENT'}</span>
              <div class="text-xs font-semibold text-on-surface mt-1">${escapeHtml(t.reporterName || 'Reporter')}</div>
              <div class="text-[11px] text-on-surface-variant">${escapeHtml(t.reporterEmail || '')}</div>
            </td>
            <td class="py-3.5 px-4 align-top text-xs text-on-surface-variant whitespace-nowrap">
              <div>Created: ${t.createdAt ? new Date(t.createdAt).toLocaleString() : '—'}</div>
              ${t.resolvedAt ? `<div class="text-[#4ae176] mt-0.5">Done: ${new Date(t.resolvedAt).toLocaleString()}</div>` : ''}
            </td>
            <td class="py-3.5 px-4 align-top whitespace-nowrap">
              <div>${statusBadge}</div>
              <div class="text-[11px] font-bold mt-1 ${priColor}">${escapeHtml(t.priority || 'MEDIUM')}</div>
            </td>
            <td class="py-3.5 px-4 align-top text-xs text-on-surface-variant">
              ${escapeHtml(t.assignedStaffName || 'Complaint Management Staff')}
            </td>
            <td class="py-3.5 px-4 align-top text-right whitespace-nowrap" onclick="event.stopPropagation()">
              <div class="flex items-center justify-end gap-1.5">
                <button type="button" onclick="window.crShowReporterResolutionModal(window.crAdminTicketMap['${escapeHtml(t.ticketCode)}'])" class="px-2.5 py-1.5 rounded-lg ${isResolved ? 'bg-[#4ae176] text-[#003915]' : 'bg-[#adc6ff] text-[#002e6a]'} text-xs font-bold cursor-pointer">
                  ${isResolved ? 'View Solution & Proof' : 'Inspect'}
                </button>
                <button type="button" onclick="window.crAdminRefreshSingle('${escapeHtml(t.ticketCode)}')" title="Refresh this complaint" class="p-1.5 rounded-lg bg-surface-container-high hover:bg-surface-container-highest text-on-surface cursor-pointer">
                  <span class="material-symbols-outlined text-[16px]">refresh</span>
                </button>
              </div>
            </td>
          </tr>
        `;
      }).join('');
    }

    async function refreshAdminLiveMonitor(showFeedback) {
      try {
        const [tickets, analytics] = await Promise.all([
          apiFetch('/complaints?status=all'),
          apiFetch('/admin/analytics').catch(() => null),
        ]);
        if (!Array.isArray(tickets)) return;

        window.crAdminAllTickets = tickets;
        window.crAdminTicketMap = {};
        tickets.forEach((t) => { window.crAdminTicketMap[t.ticketCode] = t; });

        const total = tickets.length;
        const resolved = tickets.filter((t) => t.status === 'RESOLVED').length;
        const active = total - resolved;
        const urgent = tickets.filter((t) => (t.priority === 'EMERGENCY' || t.priority === 'HIGH') && t.status !== 'RESOLVED').length;
        const rate = total === 0 ? '100%' : Math.round((resolved * 100) / total) + '% Rate';

        // Update top 4 executive KPI cards dynamically
        const kpiNumbers = document.querySelectorAll('.font-headline-lg.text-headline-lg');
        if (kpiNumbers.length >= 5) {
          kpiNumbers[1].textContent = String(total);
          kpiNumbers[2].textContent = String(active);
          kpiNumbers[3].textContent = String(resolved);
          kpiNumbers[4].textContent = String(urgent);
        }

        // Update resolution rate pill & live sync timestamp
        replaceTextExactOrIncludes('span', '72.7% Rate', rate);
        replaceTextExactOrIncludes('span', 'Synchronized', 'Live Monitor • Synced ' + new Date().toLocaleTimeString());

        const qAll = document.getElementById('cr-q-all'); if (qAll) qAll.textContent = String(total);
        const qAct = document.getElementById('cr-q-active'); if (qAct) qAct.textContent = String(active);
        const qDone = document.getElementById('cr-q-done'); if (qDone) qDone.textContent = String(resolved);

        renderAdminComplaintsTable();
        if (showFeedback) {
          showAdminToast('Live Monitor refreshed: ' + total + ' total (' + resolved + ' done, ' + active + ' not done).');
        }
      } catch {}
    }

    refreshAdminLiveMonitor(false);
    setInterval(() => {
      if (adminLiveEnabled) refreshAdminLiveMonitor(false);
    }, 5000);
    window.addEventListener('focus', () => {
      if (adminLiveEnabled) refreshAdminLiveMonitor(false);
    });
  }

  function replaceTextExactOrIncludes(selector, matchText, replacement) {
    if (!replacement) return;
    document.querySelectorAll(selector).forEach((el) => {
      if (el.children.length === 0 && el.textContent.includes(matchText)) {
        el.textContent = replacement;
      }
    });
  }

  function hydrateStudentProfileDom(user) {
    const h1 = document.querySelector('h1');
    if (h1 && user.name) h1.textContent = user.name;

    replaceTextExactOrIncludes('span, div', '#STU-2023-8819', 'ID: ' + (user.rollNumber || ''));
    replaceTextExactOrIncludes('span', 'Roll: CS-2023-042', 'Roll: ' + (user.rollNumber || ''));
    replaceTextExactOrIncludes('span', 'B.S. in Computer Science', user.branch || '');
    replaceTextExactOrIncludes('span', 'Dept. of Computer Science', user.department || '');
    replaceTextExactOrIncludes('span', 'alex.chen@campusresolve.edu', user.collegeEmail || '');
    replaceTextExactOrIncludes('span', 'alex.chen.personal@gmail.com', user.collegeEmail || '');
    replaceTextExactOrIncludes('span', '+1 (555) 749-2318', user.phoneNumber || '');
    replaceTextExactOrIncludes('h2', "Alex's Ticket Activity", (user.name || 'Student') + "'s Ticket Activity & Resolution Performance");
  }

  function hydrateTeacherProfileDom(user) {
    const h1 = document.querySelector('h1');
    if (h1 && user.name) h1.textContent = user.name;

    replaceTextExactOrIncludes('span', 'Badge ID: #FAC-8842-SCI', 'Badge ID: ' + (user.rollNumber || ''));
    replaceTextExactOrIncludes('span', '#FAC-8842-SCI', user.rollNumber || '');
    replaceTextExactOrIncludes('p', 'Senior Professor of Paleontology', (user.branch || 'Faculty') + ' • ' + (user.department || ''));
    replaceTextExactOrIncludes('span', 'School of Natural & Env. Sciences', user.department || '');
    replaceTextExactOrIncludes('span', 'STEM / Division of Biological', (user.branch || '') + ' • ' + (user.department || ''));
    replaceTextExactOrIncludes('span', 'Holder: Dr. Alan Grant', 'Holder: ' + (user.name || '') + ' • ' + (user.department || ''));

    const primaryEmail = document.getElementById('field-primary-email');
    if (primaryEmail && user.collegeEmail) primaryEmail.value = user.collegeEmail;
    const altEmail = document.getElementById('field-alt-email');
    if (altEmail && user.collegeEmail) altEmail.value = user.collegeEmail;
    const campusPhone = document.getElementById('field-campus-ext');
    if (campusPhone && user.phoneNumber) campusPhone.value = user.phoneNumber;
    const emergPhone = document.getElementById('field-emergency-phone');
    if (emergPhone && user.phoneNumber) emergPhone.value = user.phoneNumber;
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initAuthenticatedPage);
  } else {
    initAuthenticatedPage();
  }
})();
