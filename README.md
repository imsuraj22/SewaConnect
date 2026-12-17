# SewaConnect — NGO Donation Platform

A microservices-based platform that connects **donors** and **NGOs**, making it easier to donate items or money and manage NGO donation packages securely.

**Repository:** [github.com/imsuraj22/SewaConnect](https://github.com/imsuraj22/SewaConnect)

---

## Demo video

Below is the demo video link for SewaConnect covering registration, NGO workspace, admin approval, and donation flow.

🎥 Demo Video:
https://drive.google.com/file/d/1hoBrr4w2ntdrk8Q6h1zC7IbMDadSrooU/view?usp=sharing



---

## Screenshots

<img width="1600" height="812" alt="WhatsApp Image 2026-06-06 at 18 23 16" src="https://github.com/user-attachments/assets/d2c1a499-83b9-4a8b-972d-9c54bc44236e" />
<img width="1600" height="812" alt="WhatsApp Image 2026-06-06 at 18 22 51" src="https://github.com/user-attachments/assets/9aa17cf5-3d56-43de-b475-f46305e8f756" />
<img width="1600" height="805" alt="WhatsApp Image 2026-06-06 at 18 22 20" src="https://github.com/user-attachments/assets/1e6382e2-fc54-4e78-a9e0-1f05103b7b1e" />
<img width="1600" height="806" alt="WhatsApp Image 2026-06-06 at 18 21 37" src="https://github.com/user-attachments/assets/8e99bd08-d9c1-4a1c-bd14-b963e3610d2d" />
<img width="1600" height="809" alt="WhatsApp Image 2026-06-06 at 18 21 13" src="https://github.com/user-attachments/assets/9a2d5bce-7244-4071-b3c3-a44562a2d2a9" />
<img width="1600" height="804" alt="WhatsApp Image 2026-06-06 at 18 20 34" src="https://github.com/user-attachments/assets/201f2d13-0c7d-4df9-b491-4e646c894660" />


> Add images under `docs/screenshots/` in your repo and update filenames if needed.

---

## Features

| Service | Responsibility |
|---------|----------------|
| **User Service** | Registration with email OTP verification, JWT authentication, roles, profile management, transactional emails (Gmail SMTP) |
| **Donation Service** | Money, bundle, and in-kind donations; Razorpay payments; claim requests; pickup scheduling with door OTP |
| **NGO Service** | NGO profiles, verification documents, bundles, logos, encrypted payout bank details, item-claim no-show ban |
| **Admin Service** | Approve/reject NGOs and users, suspend/deactivate accounts, clear NGO item-claim bans |
| **React Frontend** | Donor, NGO, and admin dashboards with role-based routes and home pages |

### Payments (Razorpay, test mode)

- Money and support-bundle donations go through **Razorpay Checkout** (INR only, minimum ₹1)
- Server creates the order, verifies the signature, and can re-sync status from Razorpay
- Optional webhook: `POST /payments/webhook` (`payment.captured`, `order.paid`)
- Donors can resume an unfinished payment from **My donations → Complete payment**
- NGOs can save payout bank details (account number encrypted with AES-GCM). *Automatic settlement to NGOs is not built yet.*

### Email OTP verification

- New accounts receive a 6-digit OTP by email and must verify before logging in
- OTP can be resent from the verify screen

### In-kind item pickup workflow

1. Donor records an **in-kind item** (no payment step). Items without a chosen NGO are visible to all approved NGOs.
2. An NGO sends a **claim request**. The donor gets an email and offers **3 pickup dates**.
3. The NGO picks one date. On pickup day the NGO generates a **6-digit pickup OTP**, which is emailed to the donor.
4. The NGO enters the OTP the donor gives at the door. The item is marked **COLLECTED** and hidden from other NGOs.
5. If the donor doesn't offer dates in time, or the NGO doesn't collect by the deadline, the claim is **released** automatically and the item reopens.

### NGO no-show protection

- Each pickup the NGO misses counts as a no-show
- After **2 consecutive no-shows**, the NGO is blocked from claiming new in-kind items (money and bundles still work) and receives an email
- A successful collection resets the streak; an admin can clear the ban

### Donor & UI improvements

- Donors can **withdraw** a pending gift or **remove** finished/withdrawn ones from their list
- Users land on a role-specific home after login (donor, NGO, or admin)
- Refreshed **Donate**, **My donations**, and **NGO claims** pages with color-coded status badges

**Cross-cutting capabilities**

- JWT authentication with shared `security-common` module
- Event-driven communication via **Apache Kafka**
- Inter-service REST calls (`RestTemplate`) with internal API key protection
- **PostgreSQL** persistence (separate database per service)
- Docker Compose for local infrastructure (Postgres, Kafka, Zookeeper)

---

## Tech Stack

| Layer | Technologies |
|-------|--------------|
| Backend | Java 17, Spring Boot 3.2, Spring Security, Spring Kafka, Spring Data JPA, Spring Mail |
| Frontend | React 18, Vite, React Router |
| Payments | Razorpay (test mode) |
| Messaging | Apache Kafka |
| Database | PostgreSQL 16 |
| Containerization | Docker & Docker Compose |

---

## Architecture

```mermaid
flowchart LR
  FE[React Frontend :3000]

  FE --> US[User Service :8081]
  FE --> NS[NGO Service :8082]
  FE --> DS[Donation Service :8083]
  FE --> AS[Admin Service :8084]

  AS -->|REST| US
  AS -->|REST| NS
  US -->|REST| NS

  US --> K[(Kafka)]
  DS --> K
  NS --> K
  AS --> K

  US --> PG1[(user_service_db)]
  DS --> PG2[(donation_service_db)]
  NS --> PG3[(ngo_service_db)]
  AS --> PG4[(admin_service_db)]
```

**Kafka topics**

| Area | Topics |
|------|--------|
| NGO & admin | `ngo-save-request`, `ngo-status-events`, `ngo-delete-approved`, `ngo-delete-rejected`, `user-delete-request`, `user-delete-approved`, `user-delete-rejected` |
| Claims | `claim-create-request`, `claim-request-approved`, `approve-claim-request`, `claim-status-changed`, `claim-accepted-event` |
| Pickup | `pickup-awaiting-dates`, `pickup-dates-offered`, `pickup-scheduled`, `pickup-otp`, `pickup-collected`, `pickup-released` |
| No-show ban | `ngo-item-no-show`, `ngo-item-claim-banned` |

The user service listens to claim and pickup events to send donor/NGO emails.

---

## Project Structure

```
SewaConnect/
├── ngo-donation-platform-backend/
│   ├── security-common/       # Shared JWT utilities
│   ├── user-service/          # Port 8081
│   ├── ngo-service/           # Port 8082
│   ├── donation-service/      # Port 8083
│   ├── admin-service/         # Port 8084
│   ├── docker-compose.yml     # Postgres + Kafka + Zookeeper
│   └── docker/postgres/       # DB init + migration scripts
└── ngo-donation-platform-frontend/
    └── src/                   # React pages & API clients
```

---

## Prerequisites

- **Java 17+**
- **Maven 3.8+**
- **Node.js 18+** and npm
- **Docker Desktop** (or Docker Engine + Compose)

---

## Setup & Run

### 1. Clone the repository

```bash
git clone https://github.com/imsuraj22/SewaConnect.git
cd SewaConnect
```

### 2. Start infrastructure

From the backend folder:

```bash
cd ngo-donation-platform-backend
docker compose up -d
```

This starts:

| Service | Port |
|---------|------|
| PostgreSQL | `5432` |
| Zookeeper | `2181` |
| Kafka | `9092` |

Postgres creates four databases on first boot: `user_service_db`, `donation_service_db`, `ngo_service_db`, `admin_service_db`.

Optional: create a `.env` file next to `docker-compose.yml` to override `POSTGRES_PASSWORD` or `POSTGRES_PUBLISH_PORT`.

### 3. Configure microservices

Each service needs its own `src/main/resources/application.properties` (these files are gitignored). Use the templates below.

**Shared values** — use the same JWT secret and internal API key in every service:

```properties
app.jwt.secret=change-me-to-a-secret-at-least-32-characters-long
app.jwt.expiration-ms=86400000
app.internal-api-key=change-me-internal-service-key
spring.kafka.bootstrap-servers=localhost:9092
```

**User service** (`user-service/src/main/resources/application.properties`):

```properties
server.port=8081
spring.datasource.url=jdbc:postgresql://localhost:5432/user_service_db
spring.datasource.username=postgres
spring.datasource.password=postgres
spring.jpa.hibernate.ddl-auto=update
ngo.service.url=http://localhost:8082

# Optional: create first admin on startup
app.bootstrap.admin.enabled=true
app.bootstrap.admin.username=admin
app.bootstrap.admin.email=admin@local.test
app.bootstrap.admin.password=Admin@123

# Email OTP + notifications (Gmail needs an App Password, not your normal password)
spring.mail.host=smtp.gmail.com
spring.mail.port=587
spring.mail.username=your-account@gmail.com
spring.mail.password=your-16-char-app-password
spring.mail.properties.mail.smtp.auth=true
spring.mail.properties.mail.smtp.starttls.enable=true
app.mail.from=your-account@gmail.com
```

See `user-service/application-mail.example.properties` for App Password steps.

**NGO service** (`ngo-service/src/main/resources/application.properties`):

```properties
server.port=8082
spring.datasource.url=jdbc:postgresql://localhost:5432/ngo_service_db
spring.datasource.username=postgres
spring.datasource.password=postgres
spring.jpa.hibernate.ddl-auto=update
```

Payout bank details need an encryption key (see `ngo-service/application-payout.example.properties`):

```bash
# Generate a key
openssl rand -base64 32
# Then set APP_PAYOUT_ENCRYPTION_KEY=<that value> before starting ngo-service
```

**Donation service** (`donation-service/src/main/resources/application.properties`):

```properties
server.port=8083
spring.datasource.url=jdbc:postgresql://localhost:5432/donation_service_db
spring.datasource.username=postgres
spring.datasource.password=postgres
spring.jpa.hibernate.ddl-auto=update
```

Razorpay test keys come from environment variables (see `donation-service/application-razorpay.example.properties`). Get them from the [Razorpay dashboard](https://dashboard.razorpay.com/app/keys):

```bash
# Git Bash / Linux / macOS
export RAZORPAY_KEY_ID=rzp_test_xxxxxxxx
export RAZORPAY_KEY_SECRET=your_key_secret
```

```powershell
# PowerShell
$env:RAZORPAY_KEY_ID="rzp_test_xxxxxxxx"
$env:RAZORPAY_KEY_SECRET="your_key_secret"
```

```cmd
:: CMD
set RAZORPAY_KEY_ID=rzp_test_xxxxxxxx
set RAZORPAY_KEY_SECRET=your_key_secret
```

Set them in the same terminal before running `mvn spring-boot:run` for donation-service.

**Database password:** if your Postgres password differs from the default, set `POSTGRES_PASSWORD` in each backend terminal before starting the service (e.g. `export POSTGRES_PASSWORD=...` or `$env:POSTGRES_PASSWORD="..."`).

**Admin service** (`admin-service/src/main/resources/application.properties`):

```properties
server.port=8084
spring.datasource.url=jdbc:postgresql://localhost:5432/admin_service_db
spring.datasource.username=postgres
spring.datasource.password=postgres
spring.jpa.hibernate.ddl-auto=update
user.service.url=http://localhost:8081
ngo.service.url=http://localhost:8082
```

### Upgrading an existing database

`ddl-auto=update` adds new columns, but it doesn't update existing Postgres check constraints. If you already had data before this release, run the scripts in `ngo-donation-platform-backend/docker/postgres/` against the matching database:

| Script | Database |
|--------|----------|
| `fix-user-verified-column.sql` | `user_service_db` |
| `add-donation-payment-columns.sql`, `fix-donation-status-check.sql` | `donation_service_db` |
| `add-claim-pickup-columns.sql`, `add-claim-pickup-otp-columns.sql`, `fix-claim-pickup-status-check.sql` | `donation_service_db` |
| `add-ngo-item-claim-ban-columns.sql` | `ngo_service_db` |

Example:

```bash
psql -U postgres -d donation_service_db -f docker/postgres/fix-claim-pickup-status-check.sql
```

### 4. Build and run backend services

Build the parent project once (installs `security-common`):

```bash
cd ngo-donation-platform-backend
mvn clean install -DskipTests
```

Start each service in a **separate terminal**:

```bash
cd user-service && mvn spring-boot:run
cd donation-service && mvn spring-boot:run
cd ngo-service && mvn spring-boot:run
cd admin-service && mvn spring-boot:run
```

**Health checks**

| Service | URL |
|---------|-----|
| User | `http://localhost:8081/user-health` |
| NGO | `http://localhost:8082/health` |
| Donation | `http://localhost:8083/health` |
| Admin | `http://localhost:8084/health` |

### 5. Run the frontend

```bash
cd ngo-donation-platform-frontend
npm install
npm run dev
```

Open **http://localhost:3000**

**Testing payments:** use a Razorpay **Indian** test card such as `4100 2800 0000 1007` (Visa) or `5555 5100 0008 1006` (Mastercard), any future expiry, any CVV, and an OTP of 4–10 digits. International test cards are rejected.

Optional environment overrides (`.env` in the frontend folder):

```env
VITE_USER_API=http://localhost:8081
VITE_NGO_API=http://localhost:8082
VITE_DONATION_API=http://localhost:8083
VITE_ADMIN_API=http://localhost:8084
```

---

## Frontend Routes

| Path | Access | Description |
|------|--------|-------------|
| `/` | Public | Home |
| `/login`, `/register` | Public | Authentication |
| `/verify-otp` | Public | Verify email OTP after registration |
| `/ngos`, `/ngos/:id` | Donor | Browse NGOs |
| `/donate` | Donor | Create a donation and pay with Razorpay |
| `/my-donations` | Donor | Track, pay, withdraw, remove donations; respond to claims |
| `/my-donations/pickup/:claimId` | Donor | Offer 3 pickup dates for a claimed item |
| `/profile` | Authenticated | User profile |
| `/ngo-dashboard`, `/ngo/bundles` | NGO | Workspace and packages |
| `/ngo/claims` | NGO | Accept paid gifts, claim items, schedule pickup, verify OTP |
| `/ngo/payout-settings` | NGO | Save payout bank account |
| `/admin` | Admin | Platform administration |

---

## Sample API Endpoints

| Service | Endpoint | Method | Description |
|---------|----------|--------|-------------|
| User | `/auth/register` | POST | Register (donor or NGO) and send email OTP |
| User | `/auth/verify-otp` | POST | Verify email OTP |
| User | `/auth/resend-otp` | POST | Resend email OTP |
| User | `/auth/login` | POST | Login and receive JWT |
| User | `/auth/me` | GET | Current user (Bearer token) |
| Donation | `/donations` | POST | Create donation (multipart) |
| Donation | `/donations/donor/{donorId}` | GET | Donations by donor |
| Donation | `/donations/ngo/{ngoId}` | GET | Gifts for an NGO, including open in-kind items |
| Donation | `/donations/{id}/status` | PATCH | Accept / withdraw a donation |
| Donation | `/donations/{id}` | DELETE | Donor removes a donation from their list |
| Payment | `/payments/create-order` | POST | Create Razorpay order |
| Payment | `/payments/verify` | POST | Verify Razorpay payment signature |
| Payment | `/payments/sync/{donationId}` | POST | Re-sync payment status from Razorpay |
| Payment | `/payments/webhook` | POST | Razorpay webhook |
| Claim | `/claims/ngo/{ngoId}`, `/claims/donor/{donorId}` | GET | List claims |
| Claim | `/claims/{id}/pickup-dates` | POST | Donor offers 3 pickup dates |
| Claim | `/claims/{id}/schedule-pickup` | POST | NGO picks a pickup date |
| Claim | `/claims/{id}/pickup-otp` | POST | NGO sends pickup OTP to donor |
| Claim | `/claims/{id}/verify-pickup-otp` | POST | NGO verifies OTP and marks item collected |
| Claim | `/claims/{id}/withdraw` | PUT | NGO withdraws a claim |
| NGO | `/api/ngos/register/{userId}` | POST | Register NGO profile |
| NGO | `/api/ngos/{ngoId}/packages` | POST | Create donation package |
| NGO | `/api/ngos/{ngoId}/submit-for-review` | POST | Submit NGO for admin review |
| NGO | `/api/ngos/workspace/me/payout-account` | GET / PUT | View / save payout bank account |
| Admin | `/admin/ngos/pending` | GET | Pending NGO approvals |
| Admin | `/admin/ngos/{ngoId}/approve` | POST | Approve NGO |
| Admin | `/admin/ngos/{ngoId}/reject` | POST | Reject NGO |
| Admin | `/admin/ngos/{ngoId}/clear-item-claim-ban` | POST | Clear an NGO's no-show item-claim ban |

Protected endpoints require:

```
Authorization: Bearer <accessToken>
```

---

## User Roles

| Role | Capabilities |
|------|--------------|
| **Donor** (default) | Browse NGOs, donate money/bundles/items, pay with Razorpay, offer pickup dates, share pickup OTP, manage donation history |
| **NGO** | Complete organization profile, upload documents, manage packages, accept paid gifts, claim and collect items, save payout details |
| **Admin** | Approve NGOs/users, suspend accounts, clear NGO item-claim bans, platform oversight |

---

## Stopping the stack

```bash
# Stop Spring Boot apps with Ctrl+C in each terminal

# Stop Docker infrastructure
cd ngo-donation-platform-backend
docker compose down
```

To remove Postgres data volumes as well:

```bash
docker compose down -v
```

---

## Future Enhancements

- Automatic payout settlement to NGO bank accounts (Razorpay Route / payouts)
- Cloud deployment (Dockerized services + reverse proxy + HTTPS)
- CI/CD with GitHub Actions
- API gateway in front of microservices
- Analytics dashboard for NGOs and admins

---

## Contributors

**Suraj** — Backend & architecture
