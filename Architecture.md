# CampusResolve — Complete System Architecture & File Reference

**CampusResolve** is a full-stack **Campus Complaint Management System** built on a **100% Java Spring Boot 3.4.5** layered domain backend, a **React 18 + Vite + Tailwind CSS** authentication gateway, role-dedicated operational HTML dashboards bridged to live REST APIs, a dual-layer **AES-256-GCM + H2 `CIPHER=AES`** encrypted persistence vault, strict **branch-isolated complaint routing**, and active **anti-reverse-engineering canary honeytoken defense**.

---

## 1. High-Level System Architecture

```mermaid
flowchart TD
    subgraph Client["Client & CLI Layer"]
        direction TB
        subgraph ReactGateway["React 18 + Vite Auth Gateway (frontend-react/ - Port 5173)"]
            PH["PortalHome.jsx (/)"]
            STA["StudentTeacherAuth.jsx (/students, /teachers)"]
            CL["ComplaintLogin.jsx (/complaint - Branch + RSA-2048 OAEP)"]
            ATL["AdminTokenLogin.jsx (/admin - Hardware .token Pass)"]
            DK["decoyKeyring.js (__CR_RUNTIME_KEYRING__ Canary Bait)"]
        end

        subgraph RoleDashboards["Role-Dedicated HTML Dashboards & Profiles (Frontend/)"]
            SD["Students/Students-Dashboard.html"]
            SP["Students/Profile.html"]
            TD["Teachers/Teachers-Dashboard.html"]
            TP["Teachers/Profile.html"]
            CD["Complaint/Complaint-Dashboard.html (Branch Queue)"]
            AD["Admin/Admin-Dashboard.html (All-Branches Live Monitor)"]
        end

        Bridge["Frontend/shared/campus-api.js (REST Bridge, Filters, Lightbox, Proof & Ack Sync)"]
        CLI["Vault & Dev CLI (scripts/start-all.mjs, vault-add-user.mjs, vault-list-users.mjs)"]
    end

    subgraph Backend["Java Spring Boot 3.4.5 Backend (backend/ - Port 8080)"]
        direction TB
        subgraph Security["Security Shield, RBAC & Cryptography (security/)"]
            SSF["SecurityShieldFilter + CanaryDecoyRegistry (Honeytokens, Headers, Rate Limit)"]
            JAF["JwtAuthenticationFilter + JwtService (HMAC-SHA256 + Branch Claims)"]
            SC["SecurityConfig (Stateless Spring Security 6 + BCrypt-12)"]
            CCS["CredentialCryptoService (Hybrid RSA-2048 OAEP + AES-256-GCM)"]
            EDV["EncryptedDataVaultService + AesGcmAttributeConverter"]
        end

        subgraph Controllers["Thin REST Controllers (controller/)"]
            AC["AuthController (/api/auth/*)"]
            CC["ComplaintController (/api/complaints/*)"]
            UC["UploadController (/api/uploads - Media Whitelist)"]
            PC["ProfileController (/api/profile/me)"]
            ADC["AdminController (/api/admin/*)"]
            HC["HealthController (/api/health)"]
        end

        subgraph Services["Application Services & Validators (service/)"]
            CUV["CredentialUniquenessValidator (Encrypted-DB Global Non-Admin Uniqueness)"]
            CWS["ComplaintWorkflowService (Branch Isolation + Atomic @Transactional)"]
            CCSvc["ComplaintClassifierService (Gemini/OpenAI API + Local Java Triage)"]
            AGS["AdminGovernanceServiceImpl (Analytics, Audit & Non-Admin Vault Provisioning)"]
            PS["ProfileServiceImpl"]
            TMS["TotpMfaService (RFC 6238 TOTP + ZXing QR)"]
            VCLI["VaultUserCli (Headless Offline Vault Entry Point)"]
        end

        subgraph Domain["AOOP Domain Engine (domain/)"]
            State["State Pattern (Registered, Assigned, InProgress, Resolved)"]
            Strat["Strategy Pattern (WorkloadBased, CategoryMatch, Router)"]
            Obs["Observer Pattern (StudentNotification, VaultSync, AuditLog)"]
            Users["LSP User Hierarchy (Student, Teacher, Technician, Admin)"]
        end

        subgraph Persistence["Spring Data JPA Repositories (repository/)"]
            UAR["UserAccountRepository"]
            CTR["ComplaintTicketRepository"]
            ATR["AdminPhysicalTokenRepository"]
        end
    end

    subgraph Storage["Encrypted Storage & External Services"]
        Env[".env (Git-Ignored Keys & Encrypted Staff Seeds)"]
        H2[("backend/data/campusresolve_vault.mv.db (H2 CIPHER=AES;FILE_LOCK=FS)")]
        VaultFile[("backend/data/campusresolve-vault.enc (AES-256-GCM Snapshot)")]
        Uploads[("backend/uploads/ (Validated Image & Video Evidence)")]
        LLM["Optional Gemini / OpenAI REST API"]
    end

    PH --> STA & CL & ATL
    STA -->|JWT + Role Session| SD & TD
    SD <--> SP
    TD <--> TP
    CL -->|Branch-Bound JWT| CD
    ATL -->|Sovereign JWT| AD
    RoleDashboards <--> Bridge

    ReactGateway & Bridge -->|HTTPS / HTTP + RSA-OAEP| SSF
    CLI -->|Live Hybrid RSA-OAEP or Offline Direct JVM| SSF & VCLI
    SSF --> JAF --> SC --> Controllers

    AC --> CUV & CCS & TMS & UAR & ATR & EDV
    CC --> CWS
    CWS --> CCSvc & State & Strat & Obs & CTR & UAR & EDV
    UC --> Uploads
    PC --> PS --> CUV & UAR & EDV
    ADC --> AGS --> CUV & CCS & CTR & UAR & ATR & EDV
    VCLI --> AGS

    CCSvc -.->|Optional AI_API_KEY| LLM
    Env --> Backend
    UAR & CTR & ATR --> H2
    EDV --> VaultFile
```

---

## 2. Authentication, Uniqueness, Branch Isolation & Security Flows

### 2.1 Per-Role Credential Uniqueness + TOTP QR MFA (`STUDENT` & `TEACHER`)

- **Strict Per-Role Encrypted-Database Uniqueness**: Whenever a user registers on `/students` or `/teachers`, updates their profile name/phone (`/api/profile/me`), or is provisioned via `npm run vault:add-user`, `CredentialUniquenessValidator` inspects **only accounts sharing the same role** (`STUDENT ↔ STUDENT`, `TEACHER ↔ TEACHER`, or `COMPLAINT_STAFF ↔ COMPLAINT_STAFF`). If `Full Name` (case-insensitive, collapsed spaces), `Roll Number / Faculty ID / Staff ID No`, `College Mail / Email`, or `Phone Number` matches another user in that same role, `DuplicateCredentialException` aborts the transaction with `409 CREDENTIAL_ALREADY_IN_USE` and field-specific conflict details (`details.name`, `details.rollNumber`, `details.collegeEmail`, `details.phoneNumber`), highlighting the exact conflicting input box(es) in red on the UI. Cross-role databases remain completely independent so Student, Teacher, and Staff credentials do not collide.
- **Role-Isolated TOTP Issuers & Sessions**: Students receive `CampusResolve-Student` QR codes (`campusresolve_session_STUDENT`); Teachers receive `CampusResolve-Teacher` QR codes (`campusresolve_session_TEACHER`). TOTP verification uses constant-time `MessageDigest.isEqual` with a `±2 min` (`±4` steps) clock-drift window.

```mermaid
sequenceDiagram
    autonumber
    actor User as Student / Teacher
    participant UI as StudentTeacherAuth.jsx
    participant Shield as SecurityShieldFilter
    participant Auth as AuthController
    participant Uniq as CredentialUniquenessValidator
    participant TOTP as TotpMfaService
    participant DB as Encrypted H2 + Vault

    User->>UI: Submit Registration (Name, Roll/ID, Branch, Dept, Email, Phone, Password)
    UI->>Shield: POST /api/auth/register
    Shield->>Shield: Check rate limit (10/min), concurrency (4), canary keys
    Shield->>Auth: Allowed
    Auth->>Uniq: validateForRole(role, name, roll, email, phone, null)
    Uniq->>DB: Read & decrypt accounts of SAME role only
    alt Duplicate Name, Roll/ID, College Mail, or Phone in same role
        Uniq-->>UI: 409 CREDENTIAL_ALREADY_IN_USE + details{field: "... already in use in the <ROLE> portal."}
        UI->>User: Highlight exact conflicting input field(s) in red
    else All credentials unique within role
        Auth->>TOTP: generateSecret() + buildOtpAuthUri() + generateQrCodeDataUrl()
        Auth->>DB: Save UserAccount (BCrypt-12 passwordHash, AES-GCM mfaSecret) + sync vault
        Auth-->>UI: pendingToken + QR Code Data URL
        User->>UI: Scan QR in Authenticator & enter 6-digit code
        UI->>Auth: POST /api/auth/mfa/verify
        Auth->>DB: Set mfaEnabled=true + issue JWT with branch claim
        Auth-->>UI: JWT accessToken + UserSummary
    end
```

### 2.2 Branch-Bound Encrypted Complaint Staff Vault Login (`COMPLAINT_STAFF`)

- **Login Only**: Self-registration for `COMPLAINT_STAFF` is rejected (`403 Forbidden`).
- **Cryptographic Pipeline**:
  1. Browser fetches `/api/auth/public-key` (`RSA-2048 SPKI`) and encrypts `{ idNo, email, branch, password, ts }` using Web Crypto `RSA-OAEP` (`SHA-256`).
  2. `AuthController` decrypts the payload, rejects any Canary decoy values (`403 HONEYTOKEN_INTRUSION_BLOCKED`), verifies timestamp freshness (`<= 10 min`), decrypts `ENCv1:...` Staff ID & Email in memory, compares in constant time (`MessageDigest.isEqual`), verifies the BCrypt-12 password hash, and validates that the requested `branch` matches the account's assigned branch (e.g. `Hyderabad` vs `Vijayawada`).
  3. Issues a branch-scoped JWT (`role=COMPLAINT_STAFF`, `branch=<AssignedBranch>`) while masking `rollNumber` (`STAFF-ENCRYPTED`) and `collegeEmail` (`encrypted@campusresolve.local`) in client responses.

### 2.3 Anti-Reverse-Engineering Canary Honeytoken & Intrusion Shield

```mermaid
flowchart LR
    Scraper["Reverse-Engineering Tool / Attacker"] -->|Extracts __CR_RUNTIME_KEYRING__ from JS bundle| TrapReq["Sends Fake Bearer / X-CR-Shadow-Key / Decoy Serial / /.env"]
    TrapReq --> Filter["SecurityShieldFilter + CanaryDecoyRegistry"]
    Filter -->|Logs SECURITY-CANARY-ALERT| Block["HTTP 403 HONEYTOKEN_INTRUSION_BLOCKED"]

    Brute["Credential-Stuffing Bot"] -->|>=8 Failed Logins| Filter
    Filter -->|Per-IP Sliding Window| Lock["HTTP 429 RATE_LIMIT_LOCKED"]

    Normal["Legitimate Browser / Vault CLI"] -->|Never touches decoy keys| Filter
    Filter -->|Adds CSP, nosniff, no-store| App["Normal Application Controllers"]
```

---

## 3. Branch-Isolated Complaint Lifecycle & Mandatory Proof Workflow

```mermaid
sequenceDiagram
    autonumber
    actor Reporter as Student / Teacher (Branch: Hyderabad)
    participant RepUI as Student / Teacher Dashboard
    participant API as ComplaintWorkflowService
    participant HydStaff as Hyderabad Complaint Staff
    participant VijStaff as Vijayawada Complaint Staff
    participant AdminUI as Admin Live Monitor (All Branches)

    Reporter->>RepUI: Upload issue photo/video + submit complaint
    RepUI->>API: POST /api/uploads -> POST /api/complaints
    API->>API: Stamp ticket.branch = reporter.branch ("Hyderabad") + AI Triage + Strategy Assign
    API-->>RepUI: Ticket TICK-XXXX (status=ASSIGNED, branch=Hyderabad)

    VijStaff->>API: GET /api/complaints?status=all (JWT branch=Vijayawada)
    API-->>VijStaff: Filtered out (0 Hyderabad tickets visible; PATCH returns 403)

    HydStaff->>API: GET /api/complaints?status=all (JWT branch=Hyderabad)
    API-->>HydStaff: Returns TICK-XXXX with BRANCH: Hyderabad badge & media
    HydStaff->>API: Inspect media -> upload completion proof -> PATCH /status (RESOLVED + notes + proofJson)
    API->>API: ResolutionRecord invariant check + State transition + Observer publish

    AdminUI->>API: 5s Live Poll GET /api/complaints?status=all (JWT role=ADMIN)
    API-->>AdminUI: Returns ALL branches (Hyderabad + Vijayawada + solutions + proof media)

    RepUI->>API: Poll GET /api/complaints?mineOnly=true
    API-->>RepUI: RESOLVED + notes + playable proof (reporterNotificationSeen=false)
    Reporter->>RepUI: View proof / Click "Mark all as read"
    RepUI->>API: POST /api/complaints/{code}/acknowledge
    API-->>RepUI: reporterNotificationSeen=true (persisted permanently)
```

### Ticket State Machine (`TicketState`)

```mermaid
stateDiagram-v2
    [*] --> REGISTERED: Ticket instantiated
    REGISTERED --> ASSIGNED: Auto-routed via Workload / Category Strategy
    ASSIGNED --> IN_PROGRESS: Branch Staff starts work
    IN_PROGRESS --> ASSIGNED: Branch Staff pauses / reassigns
    ASSIGNED --> RESOLVED: Verified ResolutionRecord (Notes + Photo/Video Proof)
    IN_PROGRESS --> RESOLVED: Verified ResolutionRecord (Notes + Photo/Video Proof)
    RESOLVED --> RESOLVED: Any edit/rollback throws 409 ILLEGAL_TICKET_STATE
```

---

## 4. Database Entity-Relationship Diagram

```mermaid
erDiagram
    USER_ACCOUNTS ||--o{ COMPLAINT_TICKETS : "submits (reporter_id)"
    USER_ACCOUNTS ||--o{ COMPLAINT_TICKETS : "assigned to (technician_id FK)"

    USER_ACCOUNTS {
        BIGINT id PK
        VARCHAR name
        VARCHAR roll_number "Unique across non-Admin (ENCv1 AES-256-GCM for Staff)"
        VARCHAR branch "Assigned Campus Branch (e.g. Hyderabad, Vijayawada)"
        VARCHAR department
        VARCHAR college_email "Unique across non-Admin (ENCv1 AES-256-GCM for Staff)"
        VARCHAR phone_number "Unique across non-Admin"
        VARCHAR password_hash "BCrypt-12 Salted Hash"
        VARCHAR role "STUDENT | TEACHER | COMPLAINT_STAFF | ADMIN"
        VARCHAR mfa_secret "ENCv1 AES-256-GCM Encrypted Base32 TOTP Secret"
        BOOLEAN mfa_enabled
        BOOLEAN active
        TIMESTAMP created_at
    }

    COMPLAINT_TICKETS {
        BIGINT id PK
        VARCHAR ticket_code "Unique (e.g. TICK-8741)"
        VARCHAR title
        VARCHAR location
        VARCHAR campus_zone "NORTH | SOUTH | EAST | DOWNTOWN"
        VARCHAR branch "Reporter Branch for Strict Staff Isolation"
        VARCHAR description "ENCv1 AES-256-GCM Encrypted"
        VARCHAR category "Electrical | Plumbing | IT & AV | HVAC | Infrastructure | Safety & Security"
        VARCHAR priority "EMERGENCY | HIGH | MEDIUM | LOW"
        VARCHAR status "REGISTERED | ASSIGNED | IN_PROGRESS | RESOLVED"
        BIGINT reporter_id
        VARCHAR reporter_name
        VARCHAR reporter_email
        VARCHAR reporter_role
        VARCHAR reporter_contact "ENCv1 AES-256-GCM Encrypted"
        BIGINT technician_id FK "References user_accounts(id)"
        VARCHAR assigned_staff_id
        VARCHAR assigned_staff_name
        VARCHAR resolution_notes "Embedded ResolutionRecord (ENCv1 AES-256-GCM)"
        VARCHAR resolution_proof_json "Embedded ResolutionRecord (ENCv1 AES-256-GCM)"
        TIMESTAMP resolved_at "Embedded ResolutionRecord"
        VARCHAR attachments_json "ENCv1 AES-256-GCM Encrypted Media Array"
        VARCHAR ai_suggested_steps
        VARCHAR sla_remaining
        BOOLEAN reporter_notification_seen
        TIMESTAMP reporter_seen_at
        TIMESTAMP created_at
        TIMESTAMP updated_at
    }

    ADMIN_PHYSICAL_TOKENS {
        BIGINT id PK
        VARCHAR token_serial "Unique Hardware Token Serial"
        VARCHAR token_pass_hash "BCrypt-12 Salted Passkey Hash"
        VARCHAR assigned_admin_name
        VARCHAR assigned_admin_email
        VARCHAR hardware_label
        BOOLEAN active
        TIMESTAMP last_used_at
    }
```

---

## 5. Complete REST API Specification

| Method | Endpoint | Authorization | Purpose |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/health` | Public | Returns service health status, Java runtime version, and timestamp |
| `GET` | `/api/auth/public-key` | Public | Exposes ephemeral/runtime RSA-2048 SPKI public key (`RSA-OAEP-256`) |
| `POST` | `/api/auth/register` | Public (`STUDENT`, `TEACHER`) | Validates global non-Admin uniqueness, stores user, returns TOTP QR MFA challenge |
| `POST` | `/api/auth/login` | Public (`STUDENT`, `TEACHER`) | Authenticates by Email, Roll No, or Phone + Password and issues MFA challenge |
| `POST` | `/api/auth/mfa/verify` | Public (`MFA_PENDING` token) | Verifies 6-digit RFC 6238 code and issues branch-scoped `ACCESS` JWT |
| `POST` | `/api/auth/complaint/login` | Public (`COMPLAINT_STAFF`) | Decrypts RSA-OAEP payload, validates branch binding & AES-GCM/BCrypt vault credentials |
| `POST` | `/api/auth/admin/token-login` | Public (`ADMIN`) | Decrypts RSA-OAEP hardware token payload, verifies BCrypt-12 passkey, issues Admin JWT |
| `GET` | `/api/profile/me` | Authenticated | Returns current user's `UserSummary` (masked for `COMPLAINT_STAFF`) |
| `PUT` | `/api/profile/me` | Authenticated | Updates name, branch, department, and globally unique phone number |
| `POST` | `/api/uploads` | Authenticated | Validates safe image/video extension whitelist and stores files under `/uploads/*` |
| `POST` | `/api/complaints/classify` | Authenticated | Previews AI complaint category, priority, SLA, and diagnostic steps |
| `GET` | `/api/complaints` | Authenticated | Lists reporter's own tickets (`STUDENT`/`TEACHER`), branch-filtered queue (`COMPLAINT_STAFF`), or all-branches monitor (`ADMIN`) |
| `POST` | `/api/complaints` | Authenticated | Submits complaint, stamps reporter's `branch`, classifies, auto-assigns technician, fires observers |
| `GET` | `/api/complaints/notifications` | Authenticated | Lists unacknowledged resolved-ticket notifications for the logged-in reporter |
| `POST` | `/api/complaints/{ticketCode}/acknowledge` | Authenticated (Reporter) | Permanently marks a resolved complaint notification as seen (`reporterNotificationSeen=true`) |
| `GET` | `/api/complaints/strategies` | Authenticated | Lists registered Strategy Pattern keys (`category`, `workload`) |
| `POST` | `/api/complaints/{ticketCode}/assign` | `COMPLAINT_STAFF`, `ADMIN` | Re-routes technician assignment at runtime using `?strategy=workload\|category` |
| `PATCH` | `/api/complaints/{ticketCode}/status` | `COMPLAINT_STAFF` (same branch), `ADMIN` | Transitions state via `TicketState`; requires notes + media proof for `RESOLVED` |
| `GET` | `/api/complaints/export/csv` | `COMPLAINT_STAFF`, `ADMIN` | Exports full CSV report including `Branch`, `CampusZone`, `ResolutionNotes`, and timestamps |
| `GET` | `/api/admin/analytics` | `ADMIN` | Returns system-wide KPIs, resolution rate, category counts, zone breakdown, and recent tickets |
| `POST` | `/api/admin/audit` | `ADMIN` | Generates a timestamped compliance verification snapshot |
| `GET` | `/api/admin/users` | `ADMIN` | Returns non-Admin credential counts & decrypted summary table for `vault:list-users` |
| `POST` | `/api/admin/users` | `ADMIN` | Provisions encrypted `COMPLAINT_STAFF`, `TEACHER`, or `STUDENT` via Hybrid RSA-OAEP (`ADMIN` creation strictly blocked `403`) |
| `GET` | `/api/admin/security-status` | `ADMIN` | Live cryptographic self-test report (`AES-256-GCM`, `RSA-2048 OAEP`, `HYB1`), JWT bit strength, default-secret warning flags, active rate-limit config, and blocked intrusion count (zero key material exposed) |

---

## 6. AOOP Engineering Mapping & Class Diagram (M1–M6 / CO1–CO6)

```mermaid
classDiagram
    class BaseUser {
        <<MappedSuperclass>>
        -Long id
        -String name
        -String rollNumber
        -String collegeEmail
        -String phoneNumber
        -String passwordHash
    }
    class UserAccount {
        -String branch
        -String department
        -Role role
        -String mfaSecret
        +toDomainUser() AbstractCampusUser
    }
    BaseUser <|-- UserAccount

    class AbstractCampusUser {
        <<abstract>>
        +getDashboardRoute()* String
        +canSelfRegister()* boolean
        +canResolveComplaints()* boolean
        +canViewAllCampusComplaints()* boolean
    }
    AbstractCampusUser <|-- StudentUser
    AbstractCampusUser <|-- TeacherUser
    AbstractCampusUser <|-- TechnicianUser
    AbstractCampusUser <|-- AdminUser

    class TicketState {
        <<interface>>
        +statusName() String
        +assign(ticket, tech)
        +startProgress(ticket, tech)
        +resolve(ticket, resolution, tech)
    }
    TicketState <|.. RegisteredState
    TicketState <|.. AssignedState
    TicketState <|.. InProgressState
    TicketState <|.. ResolvedState

    class AssignmentStrategy {
        <<interface>>
        +strategyKey() String
        +selectTechnician(ticket, techs, workload)
    }
    AssignmentStrategy <|.. WorkloadBasedStrategy
    AssignmentStrategy <|.. CategoryMatchStrategy

    class TicketLifecycleObserver {
        <<interface>>
        +onTicketEvent(event)
    }
    TicketLifecycleObserver <|.. StudentNotificationObserver
    TicketLifecycleObserver <|.. VaultSyncObserver
    TicketLifecycleObserver <|.. AuditLogObserver
```

---

## 7. Complete Repository Directory Tree

```text
Campus-Complaint-Management-System/
├── .env                                    # [Git-Ignored] Local environment secrets, AES/JWT keys & encrypted staff ciphertexts
├── .envExample                             # Safe template documenting all environment variables
├── .gitignore                              # Git security rules blocking .env*, *.token, backend/data/, backend/uploads/, target/, dist/
├── .dockerignore                           # Excludes .env*, *.token, backend/data/, uploads/, target/, dist/ from Docker builds
├── docker-compose.yml                      # Full-stack Compose orchestration (backend + frontend + optional postgres profile)
├── vercel.json                             # Root Vercel Vite build config, SPA/dashboard rewrites & security headers
├── admin-physical-pass.token               # [Git-Ignored] Local physical hardware token pass JSON for Admin login & live CLI auth
├── package.json                            # Root npm command runner (dev, build, vault:add-user, vault:*-users, security:test)
├── start-local.ps1                         # Windows PowerShell launcher starting Backend + Frontend in separate consoles
├── start-local.bat                         # Double-clickable Windows batch wrapper invoking start-local.ps1
├── README.md                               # Operational walkthrough, setup guide, security summary & CLI command reference
├── Architecture.md                         # Complete system architecture diagrams, API reference & file-by-file documentation
│
├── scripts/                                # Node.js Automation & Encrypted Vault CLI Scripts
│   ├── start-all.mjs                       # Unified single-terminal dev runner with Windows taskkill tree cleanup
│   ├── vault-add-user.mjs                  # Interactive CLI to add encrypted non-Admin users (Live Hybrid RSA-OAEP + Offline JVM)
│   └── vault-list-users.mjs                # Role-filtered CLI to inspect encrypted DB credential counts & accounts
│
├── Frontend/                               # Role-Dedicated Operational HTML Dashboards & Shared Live API Bridge
│   ├── Admin/
│   │   └── Admin-Dashboard.html            # Sovereign Admin executive portal, 5s all-branches live monitor & CSV export UI
│   ├── Complaint/
│   │   └── Complaint-Dashboard.html        # Branch-isolated Complaint Staff dispatch board, media inspector & proof resolution modal
│   ├── Students/
│   │   ├── Students-Dashboard.html         # Student complaint submission, attachment uploader, filter pills & proof viewer
│   │   └── Profile.html                    # Student profile editor, ticket activity metrics & synced notification drawer
│   ├── Teachers/
│   │   ├── Teachers-Dashboard.html         # Faculty classroom/lab complaint submission, typable room input, filters & CSV export
│   │   └── Profile.html                    # Faculty profile editor, department metadata & synced live notifications
│   └── shared/
│       └── campus-api.js                   # Universal client bridge connecting all 6 HTML pages to Spring Boot REST APIs + canary bait
│
├── frontend-react/                         # React 18 + Vite + Tailwind CSS Authentication Gateway
│   ├── index.html                          # Vite HTML shell loading Inter & Material Symbols fonts
│   ├── package.json                        # React 18, React Router 6, Tailwind CSS 3 & Vite 6 dependencies
│   ├── package-lock.json                   # Deterministic npm dependency lockfile for frontend-react
│   ├── vite.config.js                      # Loads root .env, mounts ../Frontend as publicDir, proxies /api & /uploads to :8080
│   ├── Dockerfile                          # Multi-stage Node 20 build + Nginx Alpine runtime serving React & Frontend/ dashboards
│   ├── nginx.conf                          # SPA fallback, /api & /uploads reverse proxy, 120M uploads & security headers
│   ├── vercel.json                         # Subdirectory Vercel Vite config with SPA rewrites & /admin DENY frame headers
│   ├── tailwind.config.js                  # Material-3 dark surface color tokens & typography theme
│   ├── postcss.config.js                   # Tailwind CSS + Autoprefixer PostCSS pipeline
│   └── src/
│       ├── main.jsx                        # React root mount & decoyKeyring bootstrap import
│       ├── App.jsx                         # Client router mapping /, /students, /teachers, /complaint, /admin & HTML redirects
│       ├── index.css                       # Tailwind base layers & custom dark scrollbar styles
│       ├── api.js                          # Fetch wrapper with Web Crypto RSA-2048 OAEP encryption, retries & field error details
│       ├── decoyKeyring.js                 # Frozen anti-reverse-engineering canary honeytoken manifest (__CR_RUNTIME_KEYRING__)
│       └── pages/
│           ├── PortalHome.jsx              # Landing portal selector with live 5s Java backend health indicator
│           ├── StudentTeacherAuth.jsx      # Student & Teacher registration/login, inline duplicate field highlighting & QR MFA UI
│           ├── ComplaintLogin.jsx          # Login-only Complaint Staff portal with Branch input & RSA-2048 OAEP encryption
│           └── AdminTokenLogin.jsx         # Sovereign Admin hardware .token file uploader & passkey verification UI
│
└── backend/                                # 100% Java Spring Boot 3.4.5 Backend
    ├── Dockerfile                          # Multi-stage JDK 21 build -> non-root JRE 21 Alpine runtime with /app/data & /app/uploads volumes
    ├── pom.xml                             # Maven build config (Spring Web, Data JPA, Security, Validation, H2/MySQL/PG, JJWT, ZXing)
    ├── mvnw.cmd                            # Windows Maven Wrapper script (runs Maven 3.9.9 without global install)
    ├── .mvn/wrapper/
    │   ├── maven-wrapper.jar               # Maven Wrapper bootstrapper binary
    │   └── maven-wrapper.properties        # Pins Apache Maven 3.9.9 distribution URL
    ├── data/                               # [Git-Ignored] Encrypted Local Persistence Store
    │   ├── campusresolve_vault.mv.db       # H2 full-file AES-encrypted database (CIPHER=AES;FILE_LOCK=FS)
    │   └── campusresolve-vault.enc         # AES-256-GCM authenticated encrypted JSON snapshot mirror
    ├── uploads/                            # [Git-Ignored] Validated user complaint & resolution proof image/video files
    └── src/
        ├── main/
        │   ├── java/com/campusresolve/
        │   │   ├── CampusResolveApplication.java
        │   │   ├── cli/
        │   │   │   └── VaultUserCli.java
        │   │   ├── config/
        │   │   │   ├── DataInitializer.java
        │   │   │   └── StaticFrontendConfig.java
        │   │   ├── controller/
        │   │   │   ├── AdminController.java
        │   │   │   ├── AuthController.java
        │   │   │   ├── ComplaintController.java
        │   │   │   ├── HealthController.java
        │   │   │   ├── ProfileController.java
        │   │   │   └── UploadController.java
        │   │   ├── domain/
        │   │   │   ├── model/
        │   │   │   │   ├── ComplaintCategory.java
        │   │   │   │   └── ResolutionRecord.java
        │   │   │   ├── observer/
        │   │   │   │   ├── AuditLogObserver.java
        │   │   │   │   ├── StudentNotificationObserver.java
        │   │   │   │   ├── TicketLifecycleEvent.java
        │   │   │   │   ├── TicketLifecycleObserver.java
        │   │   │   │   └── VaultSyncObserver.java
        │   │   │   ├── state/
        │   │   │   │   ├── AssignedState.java
        │   │   │   │   ├── InProgressState.java
        │   │   │   │   ├── RegisteredState.java
        │   │   │   │   ├── ResolvedState.java
        │   │   │   │   ├── TicketState.java
        │   │   │   │   └── TicketStateFactory.java
        │   │   │   ├── strategy/
        │   │   │   │   ├── AssignmentStrategy.java
        │   │   │   │   ├── CategoryMatchStrategy.java
        │   │   │   │   ├── TechnicianAssignmentRouter.java
        │   │   │   │   └── WorkloadBasedStrategy.java
        │   │   │   └── user/
        │   │   │       ├── AbstractCampusUser.java
        │   │   │       ├── AdminUser.java
        │   │   │       ├── CampusUserFactory.java
        │   │   │       ├── StudentUser.java
        │   │   │       ├── TeacherUser.java
        │   │   │       └── TechnicianUser.java
        │   │   ├── dto/
        │   │   │   └── AuthDtos.java
        │   │   ├── entity/
        │   │   │   ├── AdminPhysicalToken.java
        │   │   │   ├── BaseUser.java
        │   │   │   ├── ComplaintTicket.java
        │   │   │   ├── Role.java
        │   │   │   └── UserAccount.java
        │   │   ├── exception/
        │   │   │   ├── ApiErrorResponse.java
        │   │   │   ├── DuplicateCredentialException.java
        │   │   │   ├── ExternalNlpServiceException.java
        │   │   │   ├── GlobalExceptionHandler.java
        │   │   │   ├── IllegalTicketStateException.java
        │   │   │   ├── ResolutionProofMissingException.java
        │   │   │   └── ResourceNotFoundException.java
        │   │   ├── repository/
        │   │   │   ├── AdminPhysicalTokenRepository.java
        │   │   │   ├── ComplaintTicketRepository.java
        │   │   │   └── UserAccountRepository.java
        │   │   ├── security/
        │   │   │   ├── AesGcmAttributeConverter.java
        │   │   │   ├── CanaryDecoyRegistry.java
        │   │   │   ├── CredentialCryptoService.java
        │   │   │   ├── EncryptedDataVaultService.java
        │   │   │   ├── JwtAuthenticationFilter.java
        │   │   │   ├── JwtService.java
        │   │   │   ├── SecurityConfig.java
        │   │   │   └── SecurityShieldFilter.java
        │   │   └── service/
        │   │       ├── contracts/
        │   │       │   ├── AdminGovernanceService.java
        │   │       │   ├── ComplaintClassifier.java
        │   │       │   ├── ComplaintSubmissionService.java
        │   │       │   ├── ProfileManagementService.java
        │   │       │   └── TechnicianDispatchService.java
        │   │       ├── AdminGovernanceServiceImpl.java
        │   │       ├── ComplaintClassifierService.java
        │   │       ├── ComplaintWorkflowService.java
        │   │       ├── CredentialUniquenessValidator.java
        │   │       ├── ProfileServiceImpl.java
        │   │       └── TotpMfaService.java
        │   └── resources/
        │       ├── application.properties
        │       ├── application-mysql.properties
        │       └── application-postgres.properties
        └── test/java/com/campusresolve/
            ├── CampusResolveIntegrationTest.java
            └── SecurityHardeningIntegrationTest.java
```

---

## 8. File-by-File Location & Purpose Reference

Every file in the repository is cataloged below by subsystem, showing its exact relative path and architectural responsibility.

### 8.1 Root Configuration, Launchers & Documentation

| File Location | Purpose |
| :--- | :--- |
| `.env` *(git-ignored)* | Local runtime configuration holding optional Gemini/OpenAI API keys, JWT signing secret, `APP_CRYPTO_MASTER_SECRET`, AES-256-GCM encrypted Staff ciphertexts (`Hyderabad` & `Vijayawada`), BCrypt-12 password/token hashes, and H2 `CIPHER=AES` credentials. |
| `.envExample` | Safe, placeholder-only environment template tracked in Git so new developers can initialize `.env` without exposing secrets. |
| `.gitignore` | Prevents sensitive files (`.env*`, `*.token`, `*.pem`, `*.key`, `backend/data/`, `backend/uploads/`, `*.mv.db`, `*.enc`) and build artifacts (`node_modules/`, `target/`, `dist/`) from ever being committed. |
| `admin-physical-pass.token` *(git-ignored)* | Local JSON hardware keyfile uploaded on `/admin` (or read by `vault-add-user.mjs` / `vault-list-users.mjs` in live server mode) to authenticate Sovereign Admin sessions. |
| `package.json` | Root workspace command manifest defining `dev`, `start`, `install:all`, `frontend`, `backend`, `build`, `vault:add-user`, `vault:list-users`, `vault:student-users`, `vault:teacher-users`, `vault:complaint-users`, `vault:staff-users`, and `security:test`. |
| `start-local.ps1` | Windows PowerShell multi-window launcher that parses `.env`, starts Spring Boot (`:8080`) and Vite (`:5173`), polls `/api/health`, and opens the browser. |
| `start-local.bat` | Double-clickable Windows Batch entry point delegating to `start-local.ps1` with execution-policy bypass. |
| `README.md` | Top-level operational guide covering end-to-end portal workflows, security layers, setup steps, and CLI usage. |
| `Architecture.md` | This comprehensive architecture specification, Mermaid diagrams, ER model, REST reference, and file catalog. |

---

### 8.2 Automation & Encrypted Vault CLI Scripts (`scripts/`)

| File Location | Purpose |
| :--- | :--- |
| `scripts/start-all.mjs` | Single-terminal cross-platform Node.js launcher that loads `.env`, checks if port `8080` is already listening, spawns `mvnw.cmd spring-boot:run` and Vite `npm run dev`, and kills full Windows process trees (`taskkill /F /T /PID`) on `SIGINT`/`SIGTERM`. |
| `scripts/vault-add-user.mjs` | Interactive masked-password CLI (`npm run vault:add-user`) to add encrypted `COMPLAINT_STAFF`, `TEACHER`, or `STUDENT` accounts. Uses Hybrid RSA-2048 OAEP + AES-256-GCM (`HYB1:...`) against `POST /api/admin/users` when the server is running, or invokes `VaultUserCli` directly via `java -cp` when offline. Strictly blocks `ADMIN` creation. |
| `scripts/vault-list-users.mjs` | Read-only encrypted-database inspector powering `vault:list-users`, `vault:student-users`, `vault:teacher-users`, and `vault:complaint-users`. Displays role counts and non-Admin account tables without exposing password hashes, MFA secrets, or Admin hardware tokens. |

---

### 8.3 React 18 + Vite Authentication Gateway (`frontend-react/`)

| File Location | Purpose |
| :--- | :--- |
| `frontend-react/index.html` | Main SPA HTML shell loading Google `Inter` typography and `Material Symbols Outlined` icons. |
| `frontend-react/package.json` | Frontend package manifest declaring `react`, `react-dom`, `react-router-dom`, `vite`, `@vitejs/plugin-react`, `tailwindcss`, `postcss`, and `autoprefixer`. |
| `frontend-react/package-lock.json` | Lockfile pinning exact dependency versions for reproducible frontend builds. |
| `frontend-react/vite.config.js` | Vite configuration that reads `.env` from the parent root (`envDir: '..'`), serves `../Frontend` static HTML dashboards (`publicDir: '../Frontend'`), and proxies `/api` and `/uploads` to `http://localhost:8080`. |
| `frontend-react/tailwind.config.js` | Custom Tailwind theme defining Material-3 dark surface tokens (`surface`, `primary`, `tertiary`, `error`, `outline-variant`) and `Inter` sans font stack. |
| `frontend-react/postcss.config.js` | PostCSS plugin configuration wiring Tailwind CSS and Autoprefixer. |
| `frontend-react/src/main.jsx` | React application bootstrapper that loads `decoyKeyring.js` and mounts `<App />` into `#root`. |
| `frontend-react/src/App.jsx` | Client-side router mapping `/` (`PortalHome`), `/students` & `/teachers` (`StudentTeacherAuth`), `/complaint` (`ComplaintLogin`), `/admin` (`AdminTokenLogin`), and redirecting `/<role>/dashboard` & `/<role>/profile` routes to their operational HTML pages. |
| `frontend-react/src/index.css` | Global CSS importing Tailwind layers, dark `#0b1326` canvas defaults, and `.custom-scrollbar` rules. |
| `frontend-react/src/api.js` | HTTP client helper providing role-isolated `localStorage` session persistence (`campusresolve_session_<ROLE>`), Web Crypto `RSA-2048 OAEP (SHA-256)` payload encryption (`encryptSensitivePayload`), transient 502–504 retry backoff, and structured `errorCode`/`details` propagation. |
| `frontend-react/src/decoyKeyring.js` | Anti-reverse-engineering canary honeytoken module registering a non-enumerable frozen `window.__CR_RUNTIME_KEYRING__` object in the compiled JS bundle so automated secret scrapers hit backend intrusion traps (`403 HONEYTOKEN_INTRUSION_BLOCKED`). |
| `frontend-react/src/pages/PortalHome.jsx` | Main gateway landing page displaying the four role portals and polling `/api/health` every 5 seconds to show live Java backend & AES vault status. |
| `frontend-react/src/pages/StudentTeacherAuth.jsx` | Unified Student & Teacher credentials page supporting login and registration, red inline field-level `"already in use"` highlighting (`rollNumber`, `collegeEmail`, `phoneNumber`), ZXing TOTP QR rendering, and 6-digit Authenticator verification. |
| `frontend-react/src/pages/ComplaintLogin.jsx` | Login-only Complaint Management Staff portal collecting `ID No`, `Email`, `Branch`, and `Password`, encrypting them via RSA-2048 OAEP before calling `/api/auth/complaint/login`. |
| `frontend-react/src/pages/AdminTokenLogin.jsx` | Sovereign Admin clearance screen accepting `.token` / `.key` / `.json` hardware token file uploads or manual serial + passkey entry encrypted with RSA-2048 OAEP. |

---

### 8.4 Operational HTML Dashboards & Shared Live Bridge (`Frontend/`)

| File Location | Purpose |
| :--- | :--- |
| `Frontend/Students/Students-Dashboard.html` | Student workspace for submitting campus complaints with photo/video attachments, live status tracking, persistent filter pills (`All`, `In Progress`, `Pending`, `Resolved`), unfiltered CSV export, and playable completion proof viewing. |
| `Frontend/Students/Profile.html` | Student profile page displaying personal academic details, ticket activity metrics, profile update controls, and synced notification history. |
| `Frontend/Teachers/Teachers-Dashboard.html` | Faculty workspace featuring typable `Room / Building` input, classroom/lab/AV category cards, conditional file upload staging, persistent status/category filters, unfiltered CSV download, and management work proof viewing. |
| `Frontend/Teachers/Profile.html` | Faculty profile management screen with badge/department metadata, contact editing, and real-time notification drawer synchronization. |
| `Frontend/Complaint/Complaint-Dashboard.html` | Branch-scoped technician & dispatch board showing sender role badges, branch pills, reporter media inspection modal (`#detail-modal`), mandatory notes + photo/video completion proof modal (`#resolution-modal`), persistent `Mark all as read`, and logout controls. |
| `Frontend/Admin/Admin-Dashboard.html` | Executive Sovereign Admin command center featuring a 5-second global Live Monitor across all branches, `All` / `Not Done` / `Done` filters, per-row & global refresh, complaint + management solution + proof inspection, KPI analytics, compliance audits, and full system CSV export. |
| `Frontend/shared/campus-api.js` | Shared Vanilla JS integration runtime loaded by all six HTML pages. Handles role-scoped JWT guards, fallback login gates, multipart media uploads, lightbox photo/video playback, branch badges, filter persistence, dual server + `localStorage` notification acknowledgment, unfiltered CSV downloads, and canary decoy registration. |

---

### 8.5 Java Spring Boot 3.4.5 Backend (`backend/`)

#### Build, Wrapper & Resources

| File Location | Purpose |
| :--- | :--- |
| `backend/pom.xml` | Maven project descriptor configuring Java 21 release target, Spring Boot 3.4.5 starters (`web`, `data-jpa`, `security`, `validation`, `test`), H2/MySQL/PostgreSQL drivers, JJWT `0.12.6`, and Google ZXing `3.5.3`. |
| `backend/mvnw.cmd` | Windows Maven Wrapper launcher executing Maven builds/tests without requiring a global Maven installation. |
| `backend/.mvn/wrapper/maven-wrapper.jar` | Maven Wrapper bootstrapper JAR invoked by `mvnw.cmd`. |
| `backend/.mvn/wrapper/maven-wrapper.properties` | Configures the Apache Maven `3.9.9` binary distribution URL for the wrapper. |
| `backend/src/main/resources/application.properties` | Core Spring Boot configuration importing root `.env`, configuring H2 `CIPHER=AES;FILE_LOCK=FS`, disabling H2 console, binding AI keys, encrypted staff vault properties (`Hyderabad` & `Vijayawada`), JWT timeouts, TOTP issuer, and 100 MB multipart limits. |
| `backend/src/main/resources/application-mysql.properties` | Optional `mysql` Spring profile switching JPA datasource to MySQL (`MYSQL_URL`, `MYSQL_USER`, `MYSQL_PASSWORD`). |
| `backend/src/main/resources/application-postgres.properties` | Optional `postgres` Spring profile switching JPA datasource to PostgreSQL (`POSTGRES_URL`, `POSTGRES_USER`, `POSTGRES_PASSWORD`). |

#### Application Entry Points & Configuration (`com.campusresolve`, `cli`, `config`)

| File Location | Purpose |
| :--- | :--- |
| `backend/src/main/java/com/campusresolve/CampusResolveApplication.java` | Main `@SpringBootApplication` entry point booting the embedded Tomcat server on port `8080`. |
| `backend/src/main/java/com/campusresolve/cli/VaultUserCli.java` | Headless offline Spring entry point (`--server.port=0`, `--logging.level.root=OFF`) invoked by `vault-add-user.mjs` and `vault-list-users.mjs` when port `8080` is offline. |
| `backend/src/main/java/com/campusresolve/config/DataInitializer.java` | Startup `CommandLineRunner` that drops legacy single-column unique indexes, restores from `campusresolve-vault.enc` if the DB is empty, upserts encrypted `Hyderabad` (`0003`) and `Vijayawada` (`0004`) Complaint Staff accounts and Admin physical token seeds, backfills missing ticket branches, and syncs the encrypted vault file. |
| `backend/src/main/java/com/campusresolve/config/StaticFrontendConfig.java` | Spring `WebMvcConfigurer` serving uploaded media from `/uploads/**` (configurable via `app.uploads.dir`) and forwarding `/Students`, `/Teachers`, `/Complaint`, and `/Admin` routes to `Frontend/`. |

#### REST Controllers (`com.campusresolve.controller`)

| File Location | Purpose |
| :--- | :--- |
| `backend/src/main/java/com/campusresolve/controller/AuthController.java` | Handles `/api/auth/public-key`, `/api/auth/register` (with global encrypted-DB uniqueness check), `/api/auth/login`, `/api/auth/mfa/verify`, `/api/auth/complaint/login` (branch-bound RSA-OAEP + canary check), and `/api/auth/admin/token-login`. |
| `backend/src/main/java/com/campusresolve/controller/ComplaintController.java` | Thin REST controller for `/api/complaints/**`: classification preview, role/branch-routed listing, notifications, `/acknowledge`, `/strategies`, ticket submission, runtime strategy `/assign`, `/status` transitions, and `/export/csv`. |
| `backend/src/main/java/com/campusresolve/controller/UploadController.java` | Handles `POST /api/uploads` with 128-bit UUID prefixes, path-traversal protection, strict image/video extension whitelist, and magic-byte/script prefix rejection (`400 UNSAFE_UPLOAD_REJECTED`). |
| `backend/src/main/java/com/campusresolve/controller/ProfileController.java` | Exposes `GET /api/profile/me` and `PUT /api/profile/me` delegating to `ProfileManagementService`. |
| `backend/src/main/java/com/campusresolve/controller/AdminController.java` | Exposes Admin-only `GET /api/admin/analytics`, `POST /api/admin/audit`, `GET /api/admin/users`, Hybrid RSA-OAEP `POST /api/admin/users`, and `GET /api/admin/security-status`. |
| `backend/src/main/java/com/campusresolve/controller/HealthController.java` | Exposes public `GET /api/health` liveness endpoint used by `PortalHome.jsx` and startup scripts. |

#### AOOP Domain Layer (`com.campusresolve.domain.*`)

| File Location | Purpose |
| :--- | :--- |
| `backend/src/main/java/com/campusresolve/domain/model/ComplaintCategory.java` | Type-safe domain enum (`ELECTRICAL`, `PLUMBING`, `IT_AV`, `HVAC`, `INFRASTRUCTURE`, `SAFETY_SECURITY`) normalizing category labels and default technician departments (CO1). |
| `backend/src/main/java/com/campusresolve/domain/model/ResolutionRecord.java` | JPA `@Embeddable` value object with `verified(notes, proofJson)` factory guaranteeing a ticket cannot enter `RESOLVED` without non-blank diagnostic notes and at least one media proof item, AES-256-GCM encrypted at rest (CO1). |
| `backend/src/main/java/com/campusresolve/domain/state/TicketState.java` | GoF State Pattern interface declaring `statusName()`, `assign(...)`, `startProgress(...)`, and `resolve(...)` lifecycle operations (CO3). |
| `backend/src/main/java/com/campusresolve/domain/state/TicketStateFactory.java` | Resolves a ticket's persisted status string to its corresponding stateless `TicketState` instance. |
| `backend/src/main/java/com/campusresolve/domain/state/RegisteredState.java` | Initial ticket state allowing technician assignment, direct progress start, or verified resolution. |
| `backend/src/main/java/com/campusresolve/domain/state/AssignedState.java` | Assigned state allowing technician reassignment, transition to `IN_PROGRESS`, or verified resolution. |
| `backend/src/main/java/com/campusresolve/domain/state/InProgressState.java` | Active repair state allowing pause/reassignment back to `ASSIGNED` or verified transition to `RESOLVED`. |
| `backend/src/main/java/com/campusresolve/domain/state/ResolvedState.java` | Terminal immutable state throwing `IllegalTicketStateException` (`409 ILLEGAL_TICKET_STATE`) on any attempt to reassign, reopen, or modify a closed ticket (CO1, CO3, CO4). |
| `backend/src/main/java/com/campusresolve/domain/strategy/AssignmentStrategy.java` | GoF Strategy Pattern interface for pluggable technician selection algorithms (CO3). |
| `backend/src/main/java/com/campusresolve/domain/strategy/WorkloadBasedStrategy.java` | Assigns incoming complaints to the active `COMPLAINT_STAFF` technician with the lowest unresolved ticket count (`workload`). |
| `backend/src/main/java/com/campusresolve/domain/strategy/CategoryMatchStrategy.java` | Matches ticket `ComplaintCategory` against technician specialty/department before tie-breaking by lowest active workload (`category`). |
| `backend/src/main/java/com/campusresolve/domain/strategy/TechnicianAssignmentRouter.java` | Spring-injected strategy registry selecting and executing the requested `AssignmentStrategy` at runtime. |
| `backend/src/main/java/com/campusresolve/domain/observer/TicketLifecycleEvent.java` | Immutable Java `record` carrying ticket code, title, previous/new status, reporter metadata, assigned staff, resolution notes, and timestamp. |
| `backend/src/main/java/com/campusresolve/domain/observer/TicketLifecycleObserver.java` | GoF Observer Pattern subscriber interface notified after every ticket creation, assignment, or status change (CO3). |
| `backend/src/main/java/com/campusresolve/domain/observer/StudentNotificationObserver.java` | Maintains per-reporter in-memory notification feeds on `IN_PROGRESS`/`RESOLVED` transitions and clears acknowledged tickets. |
| `backend/src/main/java/com/campusresolve/domain/observer/VaultSyncObserver.java` | Automatically triggers `EncryptedDataVaultService.syncToEncryptedFile()` whenever a ticket state changes. |
| `backend/src/main/java/com/campusresolve/domain/observer/AuditLogObserver.java` | Emits structured `[AUDIT]` operational log entries recording state transitions, reporters, and technicians. |
| `backend/src/main/java/com/campusresolve/domain/user/AbstractCampusUser.java` | Abstract base class defining polymorphic role contracts (`getDashboardRoute()`, `canSelfRegister()`, `canResolveComplaints()`, `canViewAllCampusComplaints()`) satisfying the Liskov Substitution Principle (CO2). |
| `backend/src/main/java/com/campusresolve/domain/user/StudentUser.java` | Concrete `AbstractCampusUser` subtype representing an authenticated Student reporter. |
| `backend/src/main/java/com/campusresolve/domain/user/TeacherUser.java` | Concrete `AbstractCampusUser` subtype representing an authenticated Faculty/Teacher reporter. |
| `backend/src/main/java/com/campusresolve/domain/user/TechnicianUser.java` | Concrete `AbstractCampusUser` subtype representing branch-scoped Complaint Management Staff. |
| `backend/src/main/java/com/campusresolve/domain/user/AdminUser.java` | Concrete `AbstractCampusUser` subtype representing Sovereign Campus Administrators with all-branch visibility. |
| `backend/src/main/java/com/campusresolve/domain/user/CampusUserFactory.java` | Maps persisted `UserAccount` JPA entities into their polymorphic `AbstractCampusUser` domain objects. |

#### DTOs, Entities, Exceptions & Repositories (`dto`, `entity`, `exception`, `repository`)

| File Location | Purpose |
| :--- | :--- |
| `backend/src/main/java/com/campusresolve/dto/AuthDtos.java` | Immutable request/response records (`RegisterRequest`, `StudentTeacherLoginRequest`, `MfaVerifyRequest`, `ComplaintStaffLoginRequest`, `AdminTokenLoginRequest`, `MfaChallengeResponse`, `UserSummary.fromEntity(...)`, `AuthSuccessResponse`). |
| `backend/src/main/java/com/campusresolve/entity/BaseUser.java` | Abstract JPA `@MappedSuperclass` encapsulating shared user identity columns (`id`, `name` non-blank invariant, `rollNumber`, `collegeEmail`, `phoneNumber`, `passwordHash`, `active`, `createdAt`). |
| `backend/src/main/java/com/campusresolve/entity/UserAccount.java` | `@Entity` (`user_accounts`) extending `BaseUser` with `branch`, `department`, `role`, AES-256-GCM encrypted `mfaSecret`, and `mfaEnabled`. |
| `backend/src/main/java/com/campusresolve/entity/Role.java` | Enumeration of system roles: `STUDENT`, `TEACHER`, `COMPLAINT_STAFF`, and `ADMIN`. |
| `backend/src/main/java/com/campusresolve/entity/ComplaintTicket.java` | `@Entity` (`complaint_tickets`) encapsulating ticket metadata, `branch`, AES-256-GCM encrypted `description`/`reporterContact`/`attachmentsJson`, `@ManyToOne` `technician` FK, `@Embedded ResolutionRecord`, `reporterNotificationSeen`, and `TicketState` transition methods. |
| `backend/src/main/java/com/campusresolve/entity/AdminPhysicalToken.java` | `@Entity` (`admin_physical_tokens`) storing hardware `tokenSerial`, BCrypt-12 `tokenPassHash`, assigned admin metadata, `hardwareLabel`, and `lastUsedAt`. |
| `backend/src/main/java/com/campusresolve/exception/ApiErrorResponse.java` | Standardized JSON error envelope (`timestamp`, `status`, `errorCode`, `message`, `path`, `details`). |
| `backend/src/main/java/com/campusresolve/exception/GlobalExceptionHandler.java` | `@RestControllerAdvice` translating domain and validation exceptions into structured HTTP `400`, `403`, `404`, and `409` `ApiErrorResponse` payloads (CO4). |
| `backend/src/main/java/com/campusresolve/exception/DuplicateCredentialException.java` | Carries field-specific duplicate credential conflicts (`rollNumber`, `collegeEmail`, `phoneNumber`) mapped to `409 CREDENTIAL_ALREADY_IN_USE`. |
| `backend/src/main/java/com/campusresolve/exception/IllegalTicketStateException.java` | Signals invalid `TicketState` transitions (such as editing a `RESOLVED` complaint), mapped to `409 ILLEGAL_TICKET_STATE`. |
| `backend/src/main/java/com/campusresolve/exception/ResolutionProofMissingException.java` | Signals missing resolution notes or photo/video proof, mapped to `400 RESOLUTION_PROOF_REQUIRED`. |
| `backend/src/main/java/com/campusresolve/exception/ResourceNotFoundException.java` | Signals missing tickets, users, or technicians, mapped to `404 RESOURCE_NOT_FOUND`. |
| `backend/src/main/java/com/campusresolve/exception/ExternalNlpServiceException.java` | Checked/domain exception thrown when an external LLM API fails or times out, caught for seamless offline Java triage fallback. |
| `backend/src/main/java/com/campusresolve/repository/UserAccountRepository.java` | Spring Data JPA repository for `UserAccount` lookups by email, roll number, phone number, and role. |
| `backend/src/main/java/com/campusresolve/repository/ComplaintTicketRepository.java` | Spring Data JPA repository for `ComplaintTicket` queries by code, reporter, campus zone, status, priority, and active technician workload `@Query`. |
| `backend/src/main/java/com/campusresolve/repository/AdminPhysicalTokenRepository.java` | Spring Data JPA repository looking up active `AdminPhysicalToken` records by hardware serial. |

#### Security, Cryptography & Vault Persistence (`com.campusresolve.security`)

| File Location | Purpose |
| :--- | :--- |
| `backend/src/main/java/com/campusresolve/security/SecurityConfig.java` | Configures stateless Spring Security 6 filter ordering (`SecurityShieldFilter` → `JwtAuthenticationFilter`), `X-Frame-Options: DENY`, env-configurable CORS (`CORS_ALLOWED_ORIGINS`), BCrypt-12 `PasswordEncoder`, and role-based endpoint authorization rules. |
| `backend/src/main/java/com/campusresolve/security/SecurityShieldFilter.java` | Outer intrusion-prevention filter injecting security headers, blocking traversal/null-byte probes, honeypot paths & Canary decoy keys (`403 HONEYTOKEN_INTRUSION_BLOCKED`), optional `ADMIN_ALLOWED_IPS` allowlist (`403 ADMIN_IP_RESTRICTED`), registration spam limiting (`10/min`), auth burst limiting (`25/min`), concurrent flood guard (`4`), and per-IP failed-login lockout (`8` general / `5` Admin) with `Retry-After` headers & bounded memory pruning. |
| `backend/src/main/java/com/campusresolve/security/CanaryDecoyRegistry.java` | Central server registry of fake canary JWTs, vault keys, shadow serials, trap headers (`X-CR-Shadow-Key`), and honeypot path prefixes (`/.env`, `/.git`, `/h2-console`, `/actuator`, `/api/internal/*`). |
| `backend/src/main/java/com/campusresolve/security/JwtAuthenticationFilter.java` | Extracts `Authorization: Bearer` headers, validates `ACCESS` tokens (rejecting `MFA_PENDING` tokens from bypassing 2FA), and populates `AuthenticatedUser` (including `branch`) into `SecurityContextHolder`. |
| `backend/src/main/java/com/campusresolve/security/JwtService.java` | Signs and verifies HMAC-SHA256 JWT `ACCESS` tokens (embedding `uid`, `role`, `rollNumber`, `branch`) and short-lived `MFA_PENDING` challenge tokens. |
| `backend/src/main/java/com/campusresolve/security/CredentialCryptoService.java` | Provides `PBKDF2WithHmacSHA256` key derivation, `AES-256-GCM` (`ENCv1:...`) encryption/decryption at rest, `RSA-2048 OAEP (SHA-256)` + Hybrid `HYB1:` (`RSA-OAEP` + `AES-256-GCM`) transport encryption/decryption, and constant-time equality verification. |
| `backend/src/main/java/com/campusresolve/security/AesGcmAttributeConverter.java` | JPA `AttributeConverter<String, String>` transparently encrypting entity columns to `ENCv1:...` on database write and decrypting on entity read. |
| `backend/src/main/java/com/campusresolve/security/EncryptedDataVaultService.java` | Serializes and encrypts full database snapshots (`users`, `tickets`, `adminTokens`) into `backend/data/campusresolve-vault.enc` with AES-256-GCM, and restores automatically if the database starts empty. |

#### Services & Segregated ISP Contracts (`com.campusresolve.service.*`)

| File Location | Purpose |
| :--- | :--- |
| `backend/src/main/java/com/campusresolve/service/contracts/ComplaintSubmissionService.java` | ISP contract for reporter operations: classification preview, complaint submission, personal ticket listing, notifications, and notification acknowledgment. |
| `backend/src/main/java/com/campusresolve/service/contracts/TechnicianDispatchService.java` | ISP contract for staff/admin dispatch operations: branch/campus ticket listing, strategy listing, strategy assignment, status transitions, and CSV export. |
| `backend/src/main/java/com/campusresolve/service/contracts/AdminGovernanceService.java` | ISP contract for Sovereign Admin operations: campus analytics, compliance audits, non-Admin encrypted user provisioning, and vault credential summaries. |
| `backend/src/main/java/com/campusresolve/service/contracts/ProfileManagementService.java` | ISP contract for reading and updating authenticated user profiles. |
| `backend/src/main/java/com/campusresolve/service/contracts/ComplaintClassifier.java` | DIP abstraction for NLP/AI complaint classification (`ClassificationResult`). |
| `backend/src/main/java/com/campusresolve/service/ComplaintWorkflowService.java` | Core `@Transactional` workflow engine implementing `ComplaintSubmissionService` and `TechnicianDispatchService`: stamps reporter `branch`, enforces strict `COMPLAINT_STAFF` branch isolation (while giving `ADMIN` global visibility), drives `TicketState` transitions, invokes `TechnicianAssignmentRouter`, publishes `TicketLifecycleEvent`s, and generates CSV exports. |
| `backend/src/main/java/com/campusresolve/service/ComplaintClassifierService.java` | Calls Google Gemini or OpenAI REST APIs when configured in `.env`, and falls back seamlessly to a deterministic pure-Java keyword & urgency triage engine when offline. |
| `backend/src/main/java/com/campusresolve/service/AdminGovernanceServiceImpl.java` | Computes executive analytics & compliance audits, returns decrypted non-Admin credential summaries for `vault:list-users`, and provisions encrypted `COMPLAINT_STAFF`, `TEACHER`, and `STUDENT` accounts (strictly forbidding `ADMIN` / `TOKEN` creation with `403 ACCESS_DENIED`). |
| `backend/src/main/java/com/campusresolve/service/ProfileServiceImpl.java` | Reads and updates user profile attributes while validating phone-number uniqueness via `CredentialUniquenessValidator` and syncing `campusresolve-vault.enc`. |
| `backend/src/main/java/com/campusresolve/service/CredentialUniquenessValidator.java` | Decrypts and checks accounts **within the same role only** (`STUDENT`, `TEACHER`, or `COMPLAINT_STAFF`) in constant time so no two users in the same portal ever share a `Full Name`, `Roll No / ID`, `Email`, or `Phone Number`, while keeping cross-role databases independent. |
| `backend/src/main/java/com/campusresolve/service/TotpMfaService.java` | Pure-Java RFC 6238 TOTP secret generator, constant-time (`MessageDigest.isEqual`) clock-drift-tolerant (`±2 min`) 6-digit verifier, and ZXing PNG QR code data-URL encoder. |

#### Deployment & Containerization Files (Root, `backend/`, `frontend-react/`)

| File Location | Purpose |
| :--- | :--- |
| `.dockerignore` | Excludes `.env*`, `*.token`, `backend/data/`, `backend/uploads/`, `node_modules/`, `target/`, and `dist/` from Docker build contexts so zero secrets enter images. |
| `docker-compose.yml` | Orchestrates `backend` + `frontend` containers with persistent encrypted volumes (`campusresolve_vault_data`, `campusresolve_uploads_data`) and optional `postgres` profile. |
| `backend/Dockerfile` | Multi-stage JDK 21 build → non-root JRE 21 Alpine runtime with `/app/data` and `/app/uploads` mounts and `/api/health` healthcheck. |
| `frontend-react/Dockerfile` | Multi-stage Node 20 build (bundling `frontend-react/` + `Frontend/`) served by Nginx Alpine. |
| `frontend-react/nginx.conf` | Serves SPA routes and role-dedicated HTML dashboards, reverse-proxies `/api/` & `/uploads/` to `backend:8080`, allows `120M` uploads, blocks hidden-file probes, and sets security headers. |
| `vercel.json` | Root Vercel Vite deployment config with SPA/dashboard rewrites and strict `/admin` `DENY` frame headers. |
| `frontend-react/vercel.json` | Subdirectory Vercel config for deploying directly from `frontend-react/`. |

#### Automated Functional & Penetration Security Test Suites (`src/test/`)

| File Location | Purpose |
| :--- | :--- |
| `backend/src/test/java/com/campusresolve/CampusResolveIntegrationTest.java` | End-to-end JUnit 5 + `MockMvc` suite (7 tests) verifying Student/Teacher registration, TOTP QR MFA, per-role isolated duplicate rejection (`Full Name`, `Roll No`, `Email`, `Phone`), cross-role credential independence, branch-bound Complaint Staff login & cross-branch `403` isolation, Strategy assignment, mandatory resolution proof, immutable `RESOLVED` state, persistent notification acknowledgment, LSP user polymorphism, AES vault ciphertext integrity, and locked Admin provisioning boundaries. |
| `backend/src/test/java/com/campusresolve/SecurityHardeningIntegrationTest.java` | Dedicated penetration & intrusion test suite (7 tests via `npm run security:test`) verifying Canary decoy replay (`403 HONEYTOKEN_INTRUSION_BLOCKED`), honeypot path recon, JWT forgery/tampering, `MFA_PENDING` 2FA bypass, vertical privilege escalation, brute-force login lockout (`429 RATE_LIMIT_LOCKED`), registration spam rate limiting (`429 RATE_LIMIT_EXCEEDED` + `Retry-After`), double-encoded traversal/null-byte probes, disguised executable/script upload blocking, branch CSV isolation & formula neutralization (`CWE-1236`), cross-branch `/assign` IDOR, expired Admin envelope replay, crypto self-test, Admin `security-status`, `X-Frame-Options: DENY`, short Admin JWT TTL, and same-branch Student A/B isolation. |
