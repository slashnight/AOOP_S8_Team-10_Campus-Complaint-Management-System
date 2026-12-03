# CampusResolve — Campus Complaint Management System

Full-stack **Java Spring Boot** + **React.js** application with **zero Python** anywhere in the stack.

## Technology Stack
- **Frontend**: React.js 18 + Vite + Tailwind CSS (`frontend-react/`), plus role-specific front pages in `Frontend/{Students,Teachers,Complaint,Admin}/index.html`.
- **Backend**: Java 21/25 with Spring Boot 3.4.5, Spring MVC / REST APIs (`backend/`).
- **Persistence**: Spring Data JPA / Hibernate (zero-config H2 file DB by default; MySQL & PostgreSQL profiles included in `application-mysql.properties` and `application-postgres.properties`).
- **Security**: Spring Security 6, Stateless JWT, BCrypt, Role-Based Access Control (`STUDENT`, `TEACHER`, `COMPLAINT_STAFF`, `ADMIN`), RFC 6238 TOTP MFA with ZXing QR Code generation, and Admin Physical Token Pass verification.

## Role Portals & Authentication Flows

1. **Students (`/students` & `Frontend/Students/index.html`)**
   - Registration with: `Name`, `Roll Number`, `Branch`, `Department`, `College Mail`, `Phone Number`, `Password`, `Confirm Password`.
   - On submit, generates a TOTP secret and **QR Code** compatible with **Google Authenticator**, **Microsoft Authenticator**, and other TOTP apps.
   - Verifies the 6-digit MFA code before opening the Student Profile & Complaint Dashboard.

2. **Teachers (`/teachers` & `Frontend/Teachers/index.html`)**
   - Same Registration & Login + QR Code MFA verification flow before opening the Teacher Profile & Complaint Dashboard.

3. **Complaint Staff / Technicians (`/complaint` & `Frontend/Complaint/Complaint-Dashboard.html`)**
   - **Login ONLY** (no registration page or endpoint).
   - Accepts **only** `ID No`, `Email`, and `Password`.
   - Credentials are encrypted in transit via **RSA-2048 OAEP (`SHA-256`)** and stored at rest using **AES-256-GCM** + **salted BCrypt-12** password hashing (never displayed or stored in plaintext).

4. **Admin Sovereign Portal (`/admin` & `Frontend/Admin/index.html`)**
   - **Physical Token Pass** required (upload `.token` file or enter Physical Token Serial + Passkey).
   - Seeded Physical Token: Serial `CR-HW-TOKEN-2026-001`, Passkey `SOVEREIGN-KEY-9942-X9A7`.

## Running the Project

### 1. Start Java Spring Boot Backend (Port 8080)
```powershell
cd backend
.\mvnw.cmd spring-boot:run
```
To use MySQL or PostgreSQL instead of embedded H2:
```powershell
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=mysql
# or
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=postgres
```

### 2. Start React Frontend (Port 5173)
```powershell
cd frontend-react
npm install
npm run dev
```
Open `http://localhost:5173` in your browser.
