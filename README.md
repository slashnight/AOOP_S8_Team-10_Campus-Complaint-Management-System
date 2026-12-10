# CampusResolve — Campus Complaint Management System

Full-stack **Java Spring Boot 3.4.5** + **React 18 (Vite + Tailwind CSS)** Campus Complaint Management System with multi-role authentication, TOTP Authenticator QR MFA, end-to-end encrypted staff vault login, hardware token admin clearance, AI-assisted complaint triage, and mandatory photo/video resolution proof verification.

For detailed system diagrams, sequence flows, database schema, and API specifications, see **[Architecture.md](./Architecture.md)**.

---

## Key Features

- **100% Java Spring Boot Backend (`backend/`)**: Spring MVC REST APIs, Spring Security 6 (Stateless JWT + RBAC), Spring Data JPA / Hibernate, ZXing QR generation, and multi-layer cryptography (`RSA-2048 OAEP`, `AES-256-GCM`, `BCrypt-12`).
- **Role-Isolated Portals & Dashboards (`frontend-react/` + `Frontend/`)**:
  1. **Students Portal (`/students` → `Frontend/Students/Students-Dashboard.html` & `Profile.html`)**
     - Self-registration with `Full Name`, `Roll Number`, `Branch`, `Department`, `College Mail`, `Phone Number`, and `Password`.
     - Generates a **Google / Microsoft Authenticator QR Code** (RFC 6238 TOTP MFA) and stores user data permanently in the database for future logins via Email, Roll Number, or Phone Number.
     - Submit complaints with optional photo/video attachments, auto-classify priority/category, open `Students/Profile.html` from the top-right profile icon, and receive live **Work Completed** notifications with playable photo/video proof from management.
  2. **Teachers Portal (`/teachers` → `Frontend/Teachers/Teachers-Dashboard.html` & `Profile.html`)**
     - Faculty registration & login with dedicated `CampusResolve-Teacher` TOTP QR MFA, persistent profile management (`Teachers/Profile.html`), classroom/lab issue reporting with media uploads, and real-time completion proof notifications.
  3. **Complaint Management Staff Portal (`/complaint` → `Frontend/Complaint/Complaint-Dashboard.html`)**
     - **Login Only** (self-registration disabled; accepts `ID No`, `Email`, and `Password` only).
     - **End-to-End Encrypted Credentials**: Zero plaintext credentials exist in the UI, source code, network payload, browser storage, or database — protected by **RSA-2048 OAEP (`SHA-256`)** in transit, **AES-256-GCM** at rest, and **salted BCrypt-12** password hashing.
     - Displays all live Student & Teacher complaints with clear `STUDENT • <Name>` / `TEACHER • <Name>` badges and sender details.
     - Enforces **Inspect Media First → Resolve & Note**: Staff must view the reporter's attached photos/videos first, and can only complete a ticket after entering diagnostic summary notes **and** uploading at least one completion photo or video proof. Completed tickets remain visible on the board with sender details.
  4. **Admin Sovereign Portal (`/admin` → `Frontend/Admin/Admin-Dashboard.html`)**
     - Locked behind a **Physical Hardware Token Pass** (upload `.token` keyfile or enter hardware serial + passkey) with campus-wide analytics, SLA tracking, audit snapshots, and CSV export.
- **Optional AI API Key Integration (`.env`)**:
  - Supports **Google Gemini** (`AIza...`) or **OpenAI** (`sk-...`) API keys in `.env` for live AI complaint classification and technician troubleshooting steps, with automatic offline fallback to the built-in Java triage engine when unset.

---

## AOOP Course Architecture Alignment (M1–M6 / CO1–CO6)

- **M1 (CO1) — Encapsulation & Illegal State Elimination**: `BaseUser`, `ComplaintCategory`, and `@Embeddable ResolutionRecord` enforce invariants at construction; `ResolvedState` prevents closed complaints from being edited or rolled back (`409 ILLEGAL_TICKET_STATE`).
- **M2 (CO2) — Abstract Classes, LSP & ISP**: Polymorphic `AbstractCampusUser` hierarchy (`StudentUser`, `TeacherUser`, `TechnicianUser`, `AdminUser`) + segregated role interfaces (`ComplaintSubmissionService`, `TechnicianDispatchService`, `AdminGovernanceService`, `ProfileManagementService`).
- **M3 (CO3) — SOLID, DI & GoF Patterns**:
  - **State Pattern**: `RegisteredState`, `AssignedState`, `InProgressState`, `ResolvedState` replacing procedural `if-else` status checks.
  - **Strategy Pattern**: Runtime-swappable `WorkloadBasedStrategy` & `CategoryMatchStrategy` (`POST /api/complaints/{code}/assign?strategy=workload|category`).
  - **Observer Pattern**: `StudentNotificationObserver`, `VaultSyncObserver`, and `AuditLogObserver` decoupled from ticket state transitions.
- **M4 (CO4) — Graceful Failure Handling**: `GlobalExceptionHandler` (`@RestControllerAdvice`) returns structured `ApiErrorResponse` payloads and `ComplaintClassifierService` degrades gracefully on `ExternalNlpServiceException`.
- **M5 (CO5) — ORM Mapping & Atomic Transactions**: JPA `@ManyToOne` foreign key (`complaint_tickets.technician_id` → `user_accounts.id`), `@Transactional` atomic workflows, H2 `CIPHER=AES;FILE_LOCK=FS` + `AES-256-GCM` local vault (`backend/data/`, git-ignored), plus MySQL/PostgreSQL profiles.
- **M6 (CO6) — Security by Design & Layered Architecture**: Spring Security 6 JWT RBAC, TOTP QR MFA, RSA-2048 OAEP transport encryption, and clean Controller → Service → Domain → Persistence separation.

---

## Environment Setup (`.env`)

1. Copy `.envExample` to `.env` in the project root (if `.env` does not already exist):
   ```powershell
   Copy-Item .envExample .env
   ```
2. (Optional) Paste your Gemini or OpenAI API key in `.env`:
   ```ini
   AI_API_KEY=your_api_key_here
   AI_PROVIDER=auto
   AI_MODEL=gemini-2.5-flash
   ```
   > `.env` is protected by `.gitignore` and is never committed to Git. Spring Boot (`spring.config.import`) and Vite (`envDir: '..'`) load `.env` automatically.

---

## Quick Start

### Option A: One-Click Windows Launcher
```powershell
.\start-local.ps1
```
*(Or double-click `start-local.bat`)* — loads `.env`, starts the Java Spring Boot backend on `http://localhost:8080`, starts the Vite React frontend on `http://localhost:5173`, and opens your browser.

### Option B: Run Manually in Two Terminals

#### 1. Start Java Spring Boot Backend (`http://localhost:8080`)
```powershell
cd backend
.\mvnw.cmd spring-boot:run
```
*(Optional: switch from the default persistent H2 file database to MySQL or PostgreSQL with `-Dspring-boot.run.profiles=mysql` or `-Dspring-boot.run.profiles=postgres`.)*

#### 2. Start React + Vite Frontend (`http://localhost:5173`)
```powershell
npm install
npm run dev
```
*(Run from either the project root or `frontend-react/`.)*

---

## Adding Encrypted Users & Branch Credentials Manually (`vault:add-user`)

To add or update a **Complaint Management Staff** branch account, **Teacher**, or **Student** directly in the AES-encrypted database and `campusresolve-vault.enc` (works both while the server is running or stopped; **Admin credentials are strictly locked and cannot be created via this command**):

```powershell
npm run vault:add-user
```

Follow the interactive prompts — IDs/emails are encrypted with **AES-256-GCM** (`ENCv1:...`), passwords/passkeys are hashed with **salted BCrypt-12** (`$2a$12$...`), and zero plaintext secrets are written to source files.

To inspect stored credentials in the encrypted database (without exposing passwords, MFA secrets, or Admin hardware tokens):

```powershell
npm run vault:list-users       # All non-Admin credentials
npm run vault:student-users    # Students only
npm run vault:teacher-users    # Teachers / Faculty only
npm run vault:complaint-users  # Complaint Management Staff only (alias: vault:staff-users)
```

---

## Building & Running Automated Tests

- **Frontend Production Build**:
  ```powershell
  npm run build
  ```
- **Backend Integration & Security Test Suite (JUnit 5 + MockMvc)**:
  ```powershell
  cd backend
  .\mvnw.cmd test
  ```
  *(Or run the dedicated penetration & anti-reverse-engineering canary test suite directly from the root with `npm run security:test`.)*
  Verifies Student & Teacher registration + TOTP QR MFA + persistent re-login, RSA-2048 OAEP & AES-256-GCM encrypted Complaint Staff authentication, mandatory completion photo/video proof enforcement, sender proof propagation, Admin physical token verification, Canary Honeytoken decoy key trap blocking, JWT forgery/tampering defense, brute-force rate-limit lockout, and malicious upload rejection.
