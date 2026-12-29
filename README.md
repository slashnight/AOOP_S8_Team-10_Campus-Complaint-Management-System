# CampusResolve — Campus Complaint Management System

**CampusResolve** is a full-stack **Java Spring Boot 3.4.5** + **React 18 (Vite + Tailwind CSS)** Campus Complaint Management System featuring role-isolated portals, RFC 6238 TOTP Authenticator QR 2FA, branch-isolated complaint routing, end-to-end RSA/AES encrypted staff vault authentication, hardware `.token` pass Sovereign Admin clearance, AI-assisted complaint triage, mandatory photo/video resolution proof, and active anti-reverse-engineering canary intrusion defense.

For complete system architecture diagrams, database schemas, REST API specifications, and a **file-by-file directory reference**, see **[Architecture.md](./Architecture.md)**.

---

## How CampusResolve Works (End-to-End Workflow)

```mermaid
flowchart LR
    subgraph Reporters["1. Student & Teacher Portals (/students, /teachers)"]
        Reg["Register with Unique Roll/ID, Branch, Email & Phone"]
        MFA["Scan TOTP QR in Google / Microsoft Authenticator"]
        Sub["Submit Complaint + Optional Issue Photo/Video"]
    end

    subgraph BranchEngine["2. Java Spring Boot Core (Port 8080)"]
        Uniq["Encrypted-DB Uniqueness & SecurityShieldFilter"]
        AI["AI Triage (Category, Priority, SLA & Steps)"]
        Route["Strict Branch Isolation Router (e.g. Hyderabad vs Vijayawada)"]
        Vault[("AES-Encrypted H2 DB + campusresolve-vault.enc")]
    end

    subgraph StaffPortal["3. Branch Complaint Staff (/complaint)"]
        SLogin["RSA-2048 OAEP Encrypted Branch Login"]
        Inspect["Inspect Reporter Media First"]
        Resolve["Submit Mandatory Notes + Completion Photo/Video Proof"]
    end

    subgraph AdminPortal["4. Admin Sovereign Monitor (/admin)"]
        HWT["Physical Hardware .token Pass Clearance"]
        Global["5s Live Monitor Across ALL Branches + Solutions + CSV Export"]
    end

    Reg --> Uniq --> MFA --> Sub
    Sub --> AI --> Route --> Vault
    SLogin --> Route
    Route -->|Matching Branch Only| Inspect --> Resolve --> Vault
    Resolve -->|Live Work Completed Proof + 1-Time Ack| Reporters
    HWT --> Global
    Vault --> Global
```

### Step-by-Step Portal Walkthrough

1. **Students Portal (`/students` → `Students-Dashboard.html` & `Students/Profile.html`)**
   - **Registration & Per-Role Uniqueness Protection**: Students register with `Full Name`, `Roll Number`, `Branch`, `Department`, `College Mail`, `Phone Number`, and `Password`. Before saving, the backend checks the **STUDENT** role database—if any `Full Name`, `Roll Number`, `College Mail`, or `Phone Number` is already used by another Student, the request is rejected (`409 CREDENTIAL_ALREADY_IN_USE`) and the exact conflicting input box highlights in red. (`STUDENT`, `TEACHER`, and `COMPLAINT_STAFF` databases are completely isolated from one another.)
   - **TOTP QR 2FA**: Issues a dedicated `CampusResolve-Student` QR code for Google or Microsoft Authenticator. Returning students can sign in anytime using `College Mail`, `Roll Number`, or `Phone Number` + `Password` + 6-digit TOTP code.
   - **Complaint Tracking, Filtering & CSV Export**: Submit issues with photo/video evidence, filter personal tickets (`All`, `In Progress`, `Pending`, `Resolved`), download a complete unfiltered CSV history, and view playable completion proof from Management.

2. **Teachers / Faculty Portal (`/teachers` → `Teachers-Dashboard.html` & `Teachers/Profile.html`)**
   - Isolated faculty registration & sign-in with its own `CampusResolve-Teacher` TOTP issuer and role-scoped browser session (`campusresolve_session_TEACHER`).
   - Supports typable `Room / Building` input, classroom/lab/AV category selection, clean conditional attachment staging, persistent filter chips/dropdowns, synced profile & dashboard notifications, and unfiltered CSV export.

3. **Branch-Isolated Complaint Management Staff Portal (`/complaint` → `Complaint-Dashboard.html`)**
   - **Login-Only Encrypted Branch Access**: Self-registration is disabled (`403 Forbidden`). Staff enter `ID No`, `Email`, `Branch` (e.g. `Hyderabad`, `Vijayawada`), and `Password`, which are encrypted in the browser via **RSA-2048 OAEP (`SHA-256`)** and verified in constant time against **AES-256-GCM** (`ENCv1:...`) + **BCrypt-12** (`$2a$12$...`) records bound to their assigned branch.
   - **Strict Branch Routing**: A Student or Teacher registered under `Hyderabad` routes complaints **exclusively** to `Hyderabad` Complaint Management Staff; `Vijayawada` Staff only see and manage `Vijayawada` tickets (`403 Forbidden` on any cross-branch update attempt).
   - **Inspect Media First → Mandatory Proof Resolution**: Staff inspect the reporter's attached photos/videos first, and can mark a ticket `RESOLVED` **only** after entering diagnostic summary notes **and** uploading at least one completion photo or video (`400 RESOLUTION_PROOF_REQUIRED`). Once resolved, tickets are immutable (`409 ILLEGAL_TICKET_STATE`) and trigger a persistent one-time **Work Completed** notification on the reporter's dashboard until acknowledged (`POST /api/complaints/{code}/acknowledge` or `Mark all as read`).

4. **Admin Sovereign Portal (`/admin` → `Admin-Dashboard.html`)**
   - Unlocked strictly via a **Physical Hardware Token Pass** (uploading a local git-ignored `.token` keyfile or entering an authorized hardware serial + passkey encrypted via RSA-2048 OAEP).
   - Provides a **global 5-second Live Monitor** across **all branches** (`Hyderabad`, `Vijayawada`, etc.) showing every complaint, branch badge, reporter details, management solution notes, playable proof media, `All` / `Not Done` / `Done` filters, per-row & global live refresh, compliance audit snapshots, and full system CSV export.

---

## Multi-Layer Security & Anti-Reverse-Engineering Defense

- **Zero Plaintext Secrets in Git**: `.gitignore` blocks `.env*`, `*.token`, `backend/data/`, `backend/uploads/`, `*.mv.db`, and `*.enc`. No plaintext staff or admin credentials exist anywhere in tracked source code.
- **Dual-Layer Encrypted Persistence**:
  - Primary local database uses H2 full-file AES encryption (`CIPHER=AES;FILE_LOCK=FS` in `backend/data/campusresolve_vault.mv.db`).
  - Sensitive columns (`description`, `reporterContact`, `attachmentsJson`, `resolutionNotes`, `resolutionProofJson`, `mfaSecret`, and Staff `ID`/`Email`) are encrypted at rest with **AES-256-GCM** (`ENCv1:...`) and mirrored atomically to `backend/data/campusresolve-vault.enc`.
  - Passwords and hardware passkeys use **salted BCrypt cost 12** (`$2a$12$...`).
- **Transport Encryption**: Sensitive login and user-provisioning payloads use **RSA-2048 OAEP (`SHA-256`)** and **Hybrid RSA-2048 OAEP + AES-256-GCM (`HYB1:...`)** envelopes.
- **Anti-Reverse-Engineering Canary Honeytokens & Intrusion Shield**:
  - Compiled frontend bundles embed a frozen, non-enumerable decoy keyring (`window.__CR_RUNTIME_KEYRING__`) containing realistic fake vault keys, bypass headers (`X-CR-Shadow-Key`), a fake Admin Bearer JWT, decoy hardware serials, and trap routes (`/api/auth/shadow-exchange`, `/api/internal/v1/vault-keys`).
  - Legitimate code never sends these values. Any scraper, reverse-engineering tool, or attacker replaying a decoy key/header/route is immediately detected by `SecurityShieldFilter`, logged (`[SECURITY-CANARY-ALERT]`), and blocked (`403 HONEYTOKEN_INTRUSION_BLOCKED`).
- **Active Web Hardening & Multi-Layer Rate Limiting**:
  - **Registration spam limit**: `REGISTER_REQUESTS_PER_MINUTE=10` (`429 RATE_LIMIT_EXCEEDED` + `Retry-After`)
  - **Login / MFA request burst limit**: `AUTH_REQUESTS_PER_MINUTE=25` (`429 RATE_LIMIT_EXCEEDED` + `Retry-After`)
  - **Simultaneous / concurrent flood guard**: `MAX_CONCURRENT_AUTH_PER_IP=4` (`429 RATE_LIMIT_CONCURRENT` + `Retry-After: 2`)
  - **Failed-attempt lockout**: `MAX_FAILED_AUTH_ATTEMPTS=8`, `MAX_ADMIN_FAILED_ATTEMPTS=5`, `LOCKOUT_SECONDS=300` (`429 RATE_LIMIT_LOCKED` + `Retry-After`)
  - **Upload & CSV hardening**: Strict image/video extension whitelist + magic-byte/script prefix rejection (`400 UNSAFE_UPLOAD_REJECTED`), full 128-bit UUID upload prefixes, fail-closed branch isolation on CSV export & `/assign`, CSV formula injection neutralization (`CWE-1236`), double-decoded path traversal & null-byte blocking, global `X-Frame-Options: DENY`, and `CSP` / `nosniff` / `Permissions-Policy` / `no-store` headers.

---

## Prerequisites & Setup

- **Java**: JDK 21+ (tested on JDK 21 & JDK 25; Maven Wrapper `mvnw.cmd` is included)
- **Node.js**: v18+ with `npm`

### 1. Configure `.env`
If `.env` does not already exist in the project root, copy `.envExample`:
```powershell
Copy-Item .envExample .env
```
*(Optional)* Add a Google Gemini or OpenAI API key in `.env` (`AI_API_KEY=...`) for live LLM complaint triage; when left blank, CampusResolve automatically uses its built-in pure-Java triage classifier.

### 2. Install Frontend Packages (First Time Only)
```powershell
npm run install:all
```

### 3. Start the Full Stack (Backend Port `8080` + Frontend Port `5173`)

- **Option A — Unified Single-Terminal Runner (Recommended)**:
  ```powershell
  npm run dev
  ```
  Starts both the Java Spring Boot backend (`http://localhost:8080`) and React + Vite frontend (`http://localhost:5173`) together, and cleanly terminates child JVM/Node processes on `Ctrl + C`.

- **Option B — Windows Multi-Window Launcher**:
  ```powershell
  .\start-local.ps1
  ```
  *(Or double-click `start-local.bat`)* — opens dedicated backend and frontend windows, waits for `/api/health`, and launches `http://localhost:5173` in your browser.

- **Option C — Optional MySQL or PostgreSQL Profile**:
  ```powershell
  cd backend
  .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=mysql"
  ```
  *(Or `postgres`, using `MYSQL_*` / `POSTGRES_*` variables in `.env`.)*

---

## Docker & Cloud Deployment (Docker Compose / Vercel / VPS)

### Option 1 — Full-Stack Docker Compose (Recommended for Self-Hosting / VPS)
1. Ensure `.env` exists in the project root with **strong random production values** for `JWT_SECRET`, `APP_CRYPTO_MASTER_SECRET`, and `DB_PASSWORD` (see `.envExample`).
2. Start the entire stack (multi-stage Java Spring Boot backend + Nginx React frontend):
   ```powershell
   docker compose up --build -d
   ```
   - **Frontend**: `http://localhost:3000` (Nginx proxies `/api` and `/uploads` to the internal backend container)
   - **Backend API**: `http://localhost:8080/api/health`
   - **Persistent Encrypted Volumes**: `campusresolve_vault_data` (`/app/data`) and `campusresolve_uploads_data` (`/app/uploads`)
   - **Optional PostgreSQL**: `docker compose --profile postgres up --build -d`
   > `.dockerignore` ensures `.env`, `*.token`, `backend/data/`, and `backend/uploads/` are **never** baked into Docker images.

### Option 2 — Frontend on Vercel + Dockerized Backend (Render / Railway / Fly.io / Cloud Run)
1. **Deploy the Backend** using `backend/Dockerfile` with your production environment variables (`JWT_SECRET`, `APP_CRYPTO_MASTER_SECRET`, `DB_URL`, `DB_PASSWORD`, `CORS_ALLOWED_ORIGINS=https://your-app.vercel.app`, and optional `ADMIN_ALLOWED_IPS`).
2. **Deploy the Frontend to Vercel** (repo root already includes `vercel.json` and `frontend-react/vercel.json` with SPA rewrites and security headers).
3. Add rewrites in `vercel.json` pointing `/api/:path*` and `/uploads/:path*` to your deployed backend URL (e.g. `https://your-backend.example.com/api/:path*`).

### Admin Portal Hardening Checklist
- **Shorter Admin Session TTL**: Sovereign Admin JWTs expire in **2 hours** (`JWT_ADMIN_EXPIRATION_MS=7200000`) instead of 24 hours.
- **Stricter Brute-Force Lockout**: `/api/auth/admin/token-login` locks out after `MAX_ADMIN_FAILED_ATTEMPTS=5` failed attempts per IP.
- **Anti-Clickjacking**: `/api/admin/**` and `/admin` emit `X-Frame-Options: DENY`.
- **Optional IP Allowlist**: Set `ADMIN_ALLOWED_IPS=203.0.113.10,10.0.0.5` in production to restrict Admin login & dashboard APIs exclusively to trusted IPs.
- **Live Key & Encryption Health**: Admin-only `GET /api/admin/security-status` verifies `AES-256-GCM`, `RSA-2048 OAEP`, `HYB1`, JWT bit strength, default-secret warnings, and blocked intrusion counts without exposing any keys.

---

## Encrypted Vault CLI & NPM Command Reference

Run all commands below from the project root (`d:\Campus- Complaint- Management-System`). Vault commands work **both** while `npm run dev` is running (`LIVE SERVER` via Hybrid RSA-2048 OAEP) and while stopped (`OFFLINE DIRECT VAULT` via headless Java).

| Command | Description |
| :--- | :--- |
| `npm run dev` | Starts Java Spring Boot backend (`:8080`) + React Vite frontend (`:5173`) |
| `npm run build` | Builds optimized production React bundle into `frontend-react/dist/` |
| `npm run vault:add-user` | Interactively adds an encrypted `COMPLAINT_STAFF`, `TEACHER`, or `STUDENT` account (checks encrypted DB for duplicate ID/Email/Phone; **Admin creation is strictly locked/forbidden**) |
| `npm run vault:list-users` | Displays total & per-role credential counts and summary table across all non-Admin roles (never exposes passwords, MFA secrets, or Admin tokens) |
| `npm run vault:student-users` | Lists **Student** (`STUDENT`) count and credentials only |
| `npm run vault:teacher-users` | Lists **Teacher / Faculty** (`TEACHER`) count and credentials only |
| `npm run vault:complaint-users` | Lists **Complaint Management Staff** (`COMPLAINT_STAFF`) count and branch assignments only *(alias: `npm run vault:staff-users`)* |
| `npm run security:test` | Runs the automated penetration, canary honeytoken, JWT forgery, brute-force lockout, and upload hardening test suite |

To run **all 14** functional + security backend tests together:
```powershell
cd backend
.\mvnw.cmd test
```

---

## AOOP Course Architecture Summary (M1–M6 / CO1–CO6)

- **M1 (CO1) — Encapsulation & Eliminating Illegal States**: `BaseUser`, `ComplaintCategory`, `@Embeddable ResolutionRecord` (mandatory notes + proof media invariant), and `ResolvedState` (`409 ILLEGAL_TICKET_STATE` on edit/rollback).
- **M2 (CO2) — Abstract Hierarchy, LSP & ISP**: Polymorphic `AbstractCampusUser` (`StudentUser`, `TeacherUser`, `TechnicianUser`, `AdminUser`) + segregated service contracts (`ComplaintSubmissionService`, `TechnicianDispatchService`, `AdminGovernanceService`, `ProfileManagementService`, `ComplaintClassifier`).
- **M3 (CO3) — SOLID, DI & GoF Patterns**: **State Pattern** (`TicketState` implementations), **Strategy Pattern** (`WorkloadBasedStrategy`, `CategoryMatchStrategy`, `TechnicianAssignmentRouter`), and **Observer Pattern** (`StudentNotificationObserver`, `VaultSyncObserver`, `AuditLogObserver`).
- **M4 (CO4) — Failure as a First-Class Concern**: `GlobalExceptionHandler` (`@RestControllerAdvice`) returning structured `ApiErrorResponse` payloads (`DuplicateCredentialException`, `IllegalTicketStateException`, `ResolutionProofMissingException`, `ResourceNotFoundException`) + graceful NLP fallback on `ExternalNlpServiceException`.
- **M5 (CO5) — Relational ORM & Atomic Transactions**: JPA `@ManyToOne` foreign key (`complaint_tickets.technician_id` → `user_accounts.id`), `@Transactional` workflows, H2 `CIPHER=AES` + `AES-256-GCM` vault sync, and MySQL/PostgreSQL profiles.
- **M6 (CO6) — Security by Design & Layered Architecture**: Spring Security 6 stateless JWT RBAC, `SecurityShieldFilter` canary intrusion & rate-limit defense, RFC 6238 TOTP MFA, Hybrid RSA-2048 OAEP transport encryption, and clean `Controller → Service → Domain → Repository` separation.
