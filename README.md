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
  Verifies Student & Teacher registration + TOTP QR MFA + persistent re-login, RSA-2048 OAEP & AES-256-GCM encrypted Complaint Staff authentication, mandatory completion photo/video proof enforcement, sender proof propagation, and Admin physical token verification.
