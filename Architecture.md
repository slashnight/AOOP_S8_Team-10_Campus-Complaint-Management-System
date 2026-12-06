# CampusResolve — Complete System Architecture

**CampusResolve** is a full-stack **Campus Complaint Management System** built with a **100% Java Spring Boot 3.4.5** backend, a **React 18 + Vite + Tailwind CSS** authentication gateway, and role-isolated operational dashboards (`Students`, `Teachers`, `Complaint Staff`, and `Admin`) bridged to live REST APIs.

---

## 1. High-Level System Architecture

```mermaid
flowchart TD
    subgraph Client["Client Browser Layer (Port 5173 via Vite Proxy / Port 8080 Static)"]
        direction TB
        subgraph ReactGateway["React 18 + Vite Auth Gateway (frontend-react/)"]
            PH["PortalHome.jsx (/)"]
            STA["StudentTeacherAuth.jsx (/students, /teachers)"]
            CL["ComplaintLogin.jsx (/complaint - RSA-2048 OAEP)"]
            ATL["AdminTokenLogin.jsx (/admin - .token Pass)"]
        end

        subgraph RoleDashboards["Role-Dedicated HTML Dashboards & Profiles (Frontend/)"]
            SD["Students/Students-Dashboard.html"]
            SP["Students/Profile.html"]
            TD["Teachers/Teachers-Dashboard.html"]
            TP["Teachers/Profile.html"]
            CD["Complaint/Complaint-Dashboard.html"]
            AD["Admin/Admin-Dashboard.html"]
        end

        Bridge["Frontend/shared/campus-api.js (Live REST Polling, Media Lightbox, Notifications & Proof Viewer)"]
    end

    subgraph Backend["Java Spring Boot 3.4.5 Backend (backend/ - Port 8080)"]
        direction TB
        subgraph Security["Spring Security 6 & Cryptography"]
            SC["SecurityConfig (Stateless RBAC + BCrypt-12)"]
            JAF["JwtAuthenticationFilter + JwtService (HMAC-SHA256)"]
            CCS["CredentialCryptoService (RSA-2048 OAEP + AES-256-GCM)"]
            TMS["TotpMfaService (RFC 6238 TOTP + ZXing QR)"]
        end

        subgraph Controllers["Spring MVC REST Controllers (/api/*)"]
            AC["AuthController (/api/auth/*)"]
            CC["ComplaintController (/api/complaints/*)"]
            UC["UploadController (/api/uploads)"]
            PC["ProfileController (/api/profile/me)"]
            ADC["AdminController (/api/admin/*)"]
            HC["HealthController (/api/health)"]
        end

        subgraph Services["Domain & Triage Services"]
            CCSvc["ComplaintClassifierService (Gemini / OpenAI API via .env + Pure Java Fallback)"]
            DI["DataInitializer (Encrypted Staff Vault & Admin Token Seeder)"]
        end

        subgraph Persistence["Spring Data JPA / Hibernate"]
            UAR["UserAccountRepository"]
            CTR["ComplaintTicketRepository"]
            ATR["AdminPhysicalTokenRepository"]
        end
    end

    subgraph Storage["Storage & External Integrations"]
        Env[".env Configuration (API Keys, JWT & Vault Secrets)"]
        DB[("H2 File DB (Default) / MySQL / PostgreSQL")]
        Media[("Local Media Store (backend/uploads/)")]
        LLM["Optional Gemini / OpenAI REST API"]
    end

    PH --> STA & CL & ATL
    STA -->|Verified JWT| SD & TD
    SD <--> SP
    TD <--> TP
    CL -->|Verified JWT| CD
    ATL -->|Verified JWT| AD
    RoleDashboards <--> Bridge

    ReactGateway -->|HTTP JSON / RSA-OAEP| JAF
    Bridge -->|Bearer JWT + Multipart Media| JAF
    JAF --> SC --> Controllers

    AC --> CCS & TMS & UAR & ATR
    CC --> CCSvc & CTR & UAR
    UC --> Media
    PC --> UAR
    ADC --> CTR & UAR & ATR
    DI --> UAR & ATR

    CCSvc -.->|When AI_API_KEY set| LLM
    Env --> Backend
    UAR & CTR & ATR --> DB
```

---

## 2. Role-Based Authentication & Cryptographic Flows

CampusResolve enforces three distinct authentication mechanisms tailored to each campus role:

### 2.1 Student & Teacher Registration + TOTP Authenticator QR MFA

- Self-registration is **strictly restricted** to `STUDENT` and `TEACHER` accounts.
- Collects `Name`, `Roll Number / Faculty ID`, `Branch`, `Department`, `College Mail`, `Phone Number`, and `Password` (hashed with **BCrypt cost 12**).
- Generates a role-scoped `otpauth://` URI (`CampusResolve-Student` or `CampusResolve-Teacher`) and a **ZXing PNG QR Code** compatible with Google Authenticator and Microsoft Authenticator.
- Persists user credentials permanently so returning users can sign in anytime using their `College Mail`, `Roll Number`, or `Phone Number`.

```mermaid
sequenceDiagram
    autonumber
    actor User as Student / Teacher
    participant UI as StudentTeacherAuth.jsx
    participant Auth as AuthController
    participant TOTP as TotpMfaService
    participant DB as UserAccountRepository

    User->>UI: Submit Registration (Name, Roll/ID, Branch, Dept, Email, Phone, Password)
    UI->>Auth: POST /api/auth/register
    Auth->>TOTP: generateSecret() + buildOtpAuthUri() + generateQrCodeDataUrl()
    Auth->>DB: Save UserAccount (BCrypt-12 passwordHash, mfaSecret, mfaEnabled=false)
    Auth-->>UI: pendingToken + QR Code Data URL
    User->>User: Scan QR in Google / Microsoft Authenticator
    User->>UI: Enter 6-digit TOTP Code
    UI->>Auth: POST /api/auth/mfa/verify (pendingToken, code)
    Auth->>TOTP: verifyCode() (+/-10 step drift tolerance)
    Auth->>DB: Mark mfaEnabled=true
    Auth-->>UI: JWT accessToken + UserSummary
    UI->>UI: Redirect to Students-Dashboard.html or Teachers-Dashboard.html
```

### 2.2 Complaint Staff End-to-End Encrypted Login (Login-Only Vault)

- Self-registration is **blocked (`403 Forbidden`)** for `COMPLAINT_STAFF`.
- **Zero Plaintext Anywhere**:
  1. **UI Layer**: No credential hints or identifying placeholders exist in `ComplaintLogin.jsx` or `campus-api.js`.
  2. **Transport Layer (`RSA-2048 OAEP` with `SHA-256`)**: Browser fetches `/api/auth/public-key` and encrypts `{ idNo, email, password, ts }` via Web Crypto before sending `POST /api/auth/complaint/login`.
  3. **Storage Layer (`AES-256-GCM` + `BCrypt-12`)**: Staff ID and Email are stored as `ENCv1:...` AES-256-GCM ciphertexts (key derived via `PBKDF2WithHmacSHA256`), and the password is stored as a salted BCrypt-12 hash.
  4. **Session Masking**: Returned JWT claims and `UserSummary` mask the Staff ID (`STAFF-ENCRYPTED`) and Email (`encrypted@campusresolve.local`) so browser storage never exposes credentials.

```mermaid
sequenceDiagram
    autonumber
    actor Staff as Complaint Staff
    participant UI as ComplaintLogin.jsx
    participant Auth as AuthController
    participant Crypto as CredentialCryptoService
    participant DB as UserAccountRepository

    Staff->>UI: Enter ID No, Email, Password
    UI->>Auth: GET /api/auth/public-key
    Auth-->>UI: RSA-2048 SPKI Public Key (Base64)
    UI->>UI: Web Crypto RSA-OAEP (SHA-256) encrypt {idNo, email, password, ts}
    UI->>Auth: POST /api/auth/complaint/login {encryptedPayload}
    Auth->>Crypto: decryptRsaOaepPayload() + verify timestamp freshness
    Auth->>DB: findByRole(COMPLAINT_STAFF)
    Auth->>Crypto: decryptAtRest(ENCv1:...) + constantTimeEqualsIgnoreCase()
    Auth->>Auth: BCrypt-12 passwordEncoder.matches()
    Auth-->>UI: JWT accessToken + Masked UserSummary (STAFF-ENCRYPTED)
    UI->>UI: Redirect to /Complaint/Complaint-Dashboard.html
```

### 2.3 Admin Sovereign Physical Token Pass

- Requires uploading a `.token` hardware pass file or entering a valid `tokenSerial` + `tokenPasskey` (`POST /api/auth/admin/token-login`).
- Verified against BCrypt-12 hashed `AdminPhysicalToken` records, recording `lastUsedAt` audit timestamps before unlocking `Admin-Dashboard.html`.

---

## 3. End-to-End Complaint Lifecycle & Mandatory Proof Workflow

```mermaid
sequenceDiagram
    autonumber
    actor Reporter as Student / Teacher
    participant RepUI as Student / Teacher Dashboard
    participant API as Spring Boot API (/api/uploads & /api/complaints)
    participant StaffUI as Complaint-Dashboard.html
    actor Staff as Complaint Management Staff

    Reporter->>RepUI: Fill complaint + attach issue photos/videos
    RepUI->>API: POST /api/uploads (multipart files)
    API-->>RepUI: Uploaded media URLs (/uploads/*)
    RepUI->>API: POST /api/complaints (title, location, desc, attachmentsJson)
    API->>API: AI Triage (Category, Priority, SLA, Diagnostic Steps)
    API-->>RepUI: Created Ticket (TICK-XXXX, status=ASSIGNED)

    StaffUI->>API: Live Poll GET /api/complaints?status=all
    API-->>StaffUI: Render card with STUDENT/TEACHER badge, sender info & media count

    Staff->>StaffUI: Click complaint card -> Opens #detail-modal first
    StaffUI->>Staff: Display reporter's submitted photos & playable video
    Staff->>StaffUI: Click "Resolve & Note" -> Opens #resolution-modal
    Note over Staff,StaffUI: "Complete & Close Ticket" stays disabled until BOTH<br/>diagnostic notes AND >=1 proof photo/video are added
    Staff->>StaffUI: Enter work summary + pick completion photo/video
    StaffUI->>API: POST /api/uploads (completion proof media)
    StaffUI->>API: PATCH /api/complaints/{ticketCode}/status (RESOLVED + notes + proofJson)
    API-->>StaffUI: Ticket updated (RESOLVED) — stays visible on Complaint-Dashboard

    RepUI->>API: Live Poll GET /api/complaints?mineOnly=true
    API-->>RepUI: Ticket RESOLVED + resolutionNotes + resolutionProofJson
    RepUI->>Reporter: Show Work Completed Banner + Toast + Bell Badge + Playable Proof Media
```

### Ticket State Machine

```mermaid
stateDiagram-v2
    [*] --> ASSIGNED: Student / Teacher submits complaint (+ optional media)
    ASSIGNED --> IN_PROGRESS: Staff clicks "Start Progress"
    IN_PROGRESS --> ASSIGNED: Staff clicks "Pause"
    ASSIGNED --> RESOLVED: Staff inspects media + submits mandatory notes & proof media
    IN_PROGRESS --> RESOLVED: Staff inspects media + submits mandatory notes & proof media
    RESOLVED --> [*]: Retained on Staff Board + Notifies Sender with Proof Media
```

---

## 4. Database Entity-Relationship Diagram

```mermaid
erDiagram
    USER_ACCOUNTS ||--o{ COMPLAINT_TICKETS : "submits (reporterId)"
    USER_ACCOUNTS {
        BIGINT id PK
        VARCHAR name
        VARCHAR roll_number "Composite Unique with role (AES-256-GCM for Staff)"
        VARCHAR branch
        VARCHAR department
        VARCHAR college_email "Unique (AES-256-GCM for Staff)"
        VARCHAR phone_number
        VARCHAR password_hash "BCrypt-12 Salted Hash"
        VARCHAR role "STUDENT | TEACHER | COMPLAINT_STAFF | ADMIN"
        VARCHAR mfa_secret "Base32 RFC 6238 Secret"
        BOOLEAN mfa_enabled
        BOOLEAN active
        TIMESTAMP created_at
    }

    COMPLAINT_TICKETS {
        BIGINT id PK
        VARCHAR ticket_code "Unique (e.g. TICK-8412)"
        VARCHAR title
        VARCHAR location
        VARCHAR campus_zone "NORTH | SOUTH | EAST | DOWNTOWN"
        VARCHAR description
        VARCHAR category "Electrical | Plumbing | IT & AV | HVAC | Infrastructure"
        VARCHAR priority "EMERGENCY | HIGH | MEDIUM | LOW"
        VARCHAR status "ASSIGNED | IN_PROGRESS | RESOLVED"
        BIGINT reporter_id FK
        VARCHAR reporter_name
        VARCHAR reporter_email
        VARCHAR reporter_role
        VARCHAR reporter_contact
        VARCHAR assigned_staff_id
        VARCHAR assigned_staff_name
        VARCHAR resolution_notes "Mandatory when RESOLVED"
        CLOB attachments_json "Reporter uploaded photo/video JSON array"
        CLOB resolution_proof_json "Management completion photo/video JSON array"
        VARCHAR sla_remaining
        CLOB ai_suggested_steps
        TIMESTAMP created_at
        TIMESTAMP updated_at
        TIMESTAMP resolved_at
    }

    ADMIN_PHYSICAL_TOKENS {
        BIGINT id PK
        VARCHAR token_serial "Unique Hardware Serial"
        VARCHAR token_pass_hash "BCrypt-12 Salted Passkey Hash"
        VARCHAR assigned_admin_name
        VARCHAR assigned_admin_email
        VARCHAR hardware_label
        BOOLEAN active
        TIMESTAMP last_used_at
    }
```

---

## 5. REST API Reference

| Method | Endpoint | Access | Purpose |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/health` | Public | Backend health & status check |
| `GET` | `/api/auth/public-key` | Public | Returns RSA-2048 SPKI public key (`RSA-OAEP-256`) for encrypted login |
| `POST` | `/api/auth/register` | Public (`STUDENT`/`TEACHER` only) | Registers account, hashes password, returns TOTP MFA QR code |
| `POST` | `/api/auth/login` | Public (`STUDENT`/`TEACHER` only) | Verifies stored credentials and initiates TOTP MFA challenge |
| `POST` | `/api/auth/mfa/verify` | Public (with `pendingToken`) | Verifies 6-digit TOTP code and issues JWT access token |
| `POST` | `/api/auth/complaint/login` | Public (`COMPLAINT_STAFF`) | Decrypts RSA-OAEP payload and verifies against AES-256-GCM + BCrypt-12 vault |
| `POST` | `/api/auth/admin/token-login` | Public (`ADMIN`) | Validates physical `.token` serial & passkey and issues Admin JWT |
| `GET` | `/api/profile/me` | Authenticated | Returns current user's profile (masked for `COMPLAINT_STAFF`) |
| `PUT` | `/api/profile/me` | Authenticated | Updates user's name, branch, department, and phone number |
| `POST` | `/api/uploads` | Authenticated | Stores photo/video attachments (up to 100 MB) and returns `/uploads/*` URLs |
| `POST` | `/api/complaints/classify` | Authenticated | Runs AI Triage (Gemini/OpenAI via `.env` or local Java classifier) |
| `GET` | `/api/complaints` | Authenticated | Lists own tickets (`STUDENT`/`TEACHER`) or full campus queue (`COMPLAINT_STAFF`/`ADMIN`) |
| `POST` | `/api/complaints` | Authenticated | Creates a new complaint ticket with AI triage & reporter metadata |
| `PATCH` | `/api/complaints/{code}/status` | `COMPLAINT_STAFF`, `ADMIN` | Updates status; enforces mandatory notes + proof media for `RESOLVED` |
| `GET` | `/api/complaints/export/csv` | `COMPLAINT_STAFF`, `ADMIN` | Downloads full CSV audit export of campus complaints |
| `GET` | `/api/admin/analytics` | `ADMIN` | Aggregated KPIs, resolution rate, category breakdown, and campus zone counts |
| `POST` | `/api/admin/audit` | `ADMIN` | Generates compliance audit snapshot |

---

## 6. AOOP Engineering Mapping (M1–M6 / CO1–CO6)

| Module / Outcome | Architectural Principle | Implementation in CampusResolve |
| :--- | :--- | :--- |
| **M1 (CO1)** | Encapsulation, Object Guarantees & Eliminating Illegal States | `ComplaintCategory`, `ResolutionRecord` (immutable factory enforcing mandatory notes + proof), `BaseUser`, and `ResolvedState` (blocks editing/rolling back closed tickets with `409 ILLEGAL_TICKET_STATE`). |
| **M2 (CO2)** | Abstract Classes, LSP & Interface Segregation (ISP) | `AbstractCampusUser` → `StudentUser`, `TeacherUser`, `TechnicianUser`, `AdminUser`; `BaseUser` (`@MappedSuperclass`); segregated contracts (`ComplaintSubmissionService`, `TechnicianDispatchService`, `AdminGovernanceService`, `ProfileManagementService`). |
| **M3 (CO3)** | SOLID, DI, State, Strategy & Observer Patterns | **State**: `RegisteredState`, `AssignedState`, `InProgressState`, `ResolvedState`. **Strategy**: `WorkloadBasedStrategy`, `CategoryMatchStrategy` via `TechnicianAssignmentRouter`. **Observer**: `StudentNotificationObserver`, `VaultSyncObserver`, `AuditLogObserver`. |
| **M4 (CO4)** | Failure as a First-Class Design Concern | `GlobalExceptionHandler` (`@RestControllerAdvice`) returning structured `ApiErrorResponse` for `IllegalTicketStateException` (`409`), `ResolutionProofMissingException` (`400`), `ResourceNotFoundException` (`404`), and graceful fallback on `ExternalNlpServiceException`. |
| **M5 (CO5)** | Persistence, ORM Mapping & Atomic Transactions | JPA `@ManyToOne` foreign key `complaint_tickets.technician_id` → `user_accounts.id`, `@Embedded ResolutionRecord`, `@Transactional` atomic workflows in `ComplaintWorkflowService`, H2 `CIPHER=AES` + `AES-256-GCM` vault (`backend/data/`) + MySQL/PostgreSQL profiles. |
| **M6 (CO6)** | Security by Design & Layered Architecture | Spring Security 6 stateless JWT RBAC (`STUDENT`, `TEACHER`, `COMPLAINT_STAFF`, `ADMIN`), RFC 6238 TOTP MFA, RSA-2048 OAEP transport encryption, clean separation of Controller → Service → Domain → Repository → External NLP API. |

```mermaid
classDiagram
    class AbstractCampusUser {
        <<abstract>>
        +getDashboardRoute() String
        +canSelfRegister() boolean
        +canResolveComplaints() boolean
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

## 7. Repository Directory Structure

```text
Campus-Complaint-Management-System/
├── .env                          # Local git-ignored secrets & AI API keys
├── .envExample                   # Safe template for .env configuration
├── .gitignore                    # Ignores .env, node_modules, target, data, uploads, dist
├── Architecture.md               # System architecture diagrams & API specification
├── README.md                     # Setup, portals, security, and usage guide
├── package.json                  # Root npm scripts delegating to frontend-react/
├── start-local.ps1               # PowerShell launcher (loads .env + starts Backend & Frontend)
├── start-local.bat               # Windows batch launcher
├── Frontend/                     # Role-dedicated operational HTML dashboards & profiles
│   ├── Admin/Admin-Dashboard.html
│   ├── Complaint/Complaint-Dashboard.html
│   ├── Students/
│   │   ├── Students-Dashboard.html
│   │   └── Profile.html
│   ├── Teachers/
│   │   ├── Teachers-Dashboard.html
│   │   └── Profile.html
│   └── shared/campus-api.js      # Shared REST API, media upload, notification & proof bridge
├── frontend-react/               # React 18 + Vite + Tailwind CSS Portal Gateway
│   ├── vite.config.js            # Loads root .env, serves ../Frontend, proxies /api & /uploads
│   └── src/
│       ├── App.jsx
│       ├── api.js
│       └── pages/
│           ├── PortalHome.jsx
│           ├── StudentTeacherAuth.jsx
│           ├── ComplaintLogin.jsx
│           └── AdminTokenLogin.jsx
└── backend/                      # 100% Java Spring Boot 3.4.5 Backend
    ├── pom.xml
    ├── mvnw.cmd
    └── src/
        ├── main/
        │   ├── java/com/campusresolve/
        │   │   ├── CampusResolveApplication.java
        │   │   ├── config/       # DataInitializer, StaticFrontendConfig
        │   │   ├── controller/   # Auth, Complaint, Upload, Profile, Admin, Health
        │   │   ├── dto/          # AuthDtos
        │   │   ├── entity/       # UserAccount, ComplaintTicket, AdminPhysicalToken, Role
        │   │   ├── repository/   # Spring Data JPA repositories
        │   │   ├── security/     # SecurityConfig, JwtService, JwtAuthenticationFilter, CredentialCryptoService
        │   │   └── service/      # ComplaintClassifierService, TotpMfaService
        │   └── resources/        # application.properties, mysql & postgres profiles
        └── test/java/com/campusresolve/
            └── CampusResolveIntegrationTest.java
```
