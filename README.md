# Smart Attendance Backend

![Version](https://img.shields.io/badge/Version-2.0.0-blue)
![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.16-green)
![PostgreSQL](https://img.shields.io/badge/Database-PostgreSQL-336791)
![Spring Security](https://img.shields.io/badge/Security-Spring%20Security-green)

A Spring Boot REST API powering the Smart Attendance Android application.

The backend manages authentication, authorization, QR attendance verification, academic scheduling, student identities, notifications and attendance analytics.

## The App It Powers

| <img src="https://raw.githubusercontent.com/AMEY2908/Smart-Attendance-System/main/docs/screenshots/teacher-live-qr.png" alt="Live QR code" width="240"> | <img src="https://raw.githubusercontent.com/AMEY2908/Smart-Attendance-System/main/docs/screenshots/student-dashboard.png" alt="Student dashboard" width="240"> | <img src="https://raw.githubusercontent.com/AMEY2908/Smart-Attendance-System/main/docs/screenshots/attendance-calendar.png" alt="Attendance calendar" width="240"> |
|:---:|:---:|:---:|
| Live QR code | Student dashboard | Attendance calendar |

The Android app is in [Smart Attendance System](https://github.com/AMEY2908/Smart-Attendance-System).

## Engineering Highlights

- **Rotating QR codes.** Each code is an HMAC of the lecture and a 20-second time window. The secret never leaves the server, so an old photo of the code stops working.
- **One record per student.** A lecture row lock and a unique constraint handle scans that arrive at the same moment.
- **Revocable sessions.** Access tokens last 10 minutes and are checked against an active session. Refresh tokens are stored as hashes and rotate. Reusing an old one ends the login.
- **Rules in the database.** SQL views apply each course's minimum, late credit and medical leave policy, so every screen and report agrees.
- **Safe upgrades.** Flyway builds an empty database or upgrades an existing one. Tests cover both.
- **Reliable notifications.** Emails and push messages are sent after the transaction commits, so a mail failure never undoes attendance.

## Core Features

### Authentication and Security

- JWT-based authentication
- Short-lived access tokens
- Refresh-token rotation and revocation
- BCrypt password hashing
- Role-based access control
- Active device session management
- Email-based password recovery
- API rate limiting
- Request validation
- Centralized exception handling
- Environment-based configuration

### Attendance Management

- Dynamic QR code generation
- Automatic QR rotation every 20 seconds
- Server-side GPS proximity verification
- Course enrollment validation
- Location accuracy and timestamp verification
- Duplicate attendance prevention
- Automatic absence marking
- Manual attendance corrections
- Medical leave management
- Attendance history and statistics

### Academic Management

- Academic year and semester management
- Course and enrollment management
- Batch and section assignment
- Bulk student enrollment
- Student promotion
- Weekly timetable management
- Holiday and class cancellation management
- Course-specific attendance policies
- Course archiving

### Digital Identity

- Student profile photo submission
- Administrator-issued digital student IDs
- Single-use QR verification
- Card validity management
- Administrative audit history

### Analytics and Notifications

- Attendance percentage calculations
- Course-wise attendance insights
- Monthly attendance trends
- Absence streak analysis
- Low attendance alerts, including for students who never scan
- Scheduled class reminders
- Weekly attendance summaries
- Firebase Cloud Messaging
- SMTP email notifications

## Technology Stack

| Category | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 3.5.16 |
| Security | Spring Security, JWT |
| Database | PostgreSQL |
| ORM | Spring Data JPA, Hibernate |
| Database Access | JDBC |
| Database Migration | Flyway |
| Build Tool | Maven |
| Email | Spring Boot Mail |
| Push Notifications | Firebase Admin SDK |
| Testing | JUnit, Spring Boot Test, PostgreSQL, H2 |

## Architecture

```text
Android Application
        |
REST API Controllers
        |
Spring Security / JWT Authentication
        |
Business Logic and Services
        |
JPA Repositories / JDBC
        |
PostgreSQL
```

## Attendance Verification

The backend independently verifies attendance requests using the following checks.

- Authenticated student identity
- Active lecture session
- Current rotating QR token
- Course enrollment
- Valid geographic coordinates
- Location accuracy and freshness
- Distance from the teacher
- Existing attendance record

PostgreSQL enforces one attendance record per student per lecture.

| Configuration | Default |
|---|---|
| QR rotation | 20 seconds |
| Attendance duration | 180 seconds |
| Geofence radius | 100 metres |
| Maximum location accuracy value | 50 metres |
| Maximum location age | 60 seconds |
| JWT access-token lifetime | 10 minutes |
| Password recovery code | 8 digits |
| Recovery code validity | 10 minutes |
| Digital ID verification validity | 60 seconds |

## Getting Started

### Prerequisites

- Java 21
- Maven
- PostgreSQL
- IntelliJ IDEA or another Java IDE

### Clone the Repository

```bash
git clone https://github.com/AMEY2908/Smart-Attendance-Backend.git
cd Smart-Attendance-Backend
```

### Database Setup

Create an empty PostgreSQL database and start the application. Flyway creates the original tables and applies every migration.

Existing databases are upgraded in place. The base tables are only created when no `users` table exists.

Back up existing databases before applying migrations.

### Environment Variables

Configure these variables in IntelliJ Run Configurations or your operating system environment.

| Variable | Description |
|---|---|
| SPRING_PROFILES_ACTIVE | Use `dev` for local development |
| DB_URL | PostgreSQL JDBC connection URL |
| DB_USERNAME | Database application user |
| DB_PASSWORD | Database password |
| JWT_SECRET | Base64-encoded 32-byte random signing key |
| JWT_EXPIRY_MS | Access-token lifetime in milliseconds |
| MAIL_USERNAME | SMTP email account |
| MAIL_PASSWORD | SMTP credential |
| PORT | Backend port, default 8080 |
| QR_VALIDITY_SECONDS | Attendance window duration |
| GEOFENCE_RADIUS_METERS | Attendance verification radius |
| APP_PUSH_ENABLED | Enable Firebase push delivery |
| FIREBASE_PROJECT_ID | Firebase project identifier |
| GOOGLE_APPLICATION_CREDENTIALS | Private service account file path |
| APP_AGENDA_ENABLED | Enable scheduled class reminders |
| NETWORK_LIMIT_PER_MINUTE | Sign-ins allowed per network each minute, default 300 |
| SERVER_ADDRESS | Listening address, default 127.0.0.1 |
| APP_ADMIN_EMAIL | Creates the first administrator, only when none exists |
| APP_ADMIN_PASSWORD | Password for that administrator, 12 or more characters |

The default Spring profile is `prod`. Production requires SMTP credentials and a database password of at least 16 characters.

The development profile can start without SMTP credentials.

Remove `APP_ADMIN_EMAIL` and `APP_ADMIN_PASSWORD` after the first start. See [DEPLOYMENT.md](DEPLOYMENT.md) for a server installation.

### Firebase Integration

1. Create a Firebase project.
2. Enable Firebase Cloud Messaging API v1.
3. Configure Firebase Application Default Credentials.
4. Set `FIREBASE_PROJECT_ID`.
5. Set `APP_PUSH_ENABLED=true`.

For local development, keep the service account JSON file outside the repository and configure `GOOGLE_APPLICATION_CREDENTIALS` with its absolute path.

Never commit private keys, database passwords, JWT secrets or database backups.

### Start the Application

```bash
mvn spring-boot:run
```

Alternatively, run `SmartAttendanceApplication` from IntelliJ IDEA.

Default local server address:

```text
http://127.0.0.1:8080
```

## Database Migrations

Flyway manages incremental database schema updates.

| Migration | Description |
|---|---|
| V1 | Low attendance notification support |
| V2 | Authentication sessions |
| V3 | Unique lecture attendance |
| V4 | Attendance requests |
| V5 | Device sessions |
| V6 | Push notification devices |
| V7 | Academic management and attendance policies |
| V8 | Campus identity and digital student IDs |

Verify migration status using PostgreSQL.

```sql
SELECT version, description, success
FROM flyway_schema_history
ORDER BY installed_rank;
```

## Key REST API Endpoints

### Authentication

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/auth/login` | User authentication |
| POST | `/api/auth/refresh` | Refresh authentication tokens |
| POST | `/api/auth/logout` | Revoke session |
| POST | `/api/auth/code` | Request email verification code |
| POST | `/api/auth/recover` | Recover or activate account |
| POST | `/api/account/password` | Change password |
| GET | `/api/account/devices` | List active sessions |

### Attendance

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/qr/generate` | Generate attendance QR |
| POST | `/api/qr/scan` | Mark attendance |
| GET | `/api/qr/course/{courseId}/active` | Retrieve active QR |
| POST | `/api/qr/course/{courseId}/close` | Close attendance |
| GET | `/api/attendance/history/{studentId}` | Attendance history |
| GET | `/api/attendance/stats/{studentId}` | Attendance statistics |
| GET | `/api/attendance/course/{courseId}/export` | Export CSV |
| PATCH | `/api/attendance/{recordId}/status` | Update attendance |

### Academic and Campus Management

| Method | Endpoint | Purpose |
|---|---|---|
| GET | `/api/admin` | Campus directory |
| POST | `/api/admin/people` | Create user |
| POST | `/api/admin/courses` | Create course |
| GET | `/api/academic` | Academic dashboard |
| POST | `/api/academic/import` | Import student roster |
| POST | `/api/academic/promote` | Update student placement |
| POST | `/api/academic/slot` | Schedule a class |
| POST | `/api/academic/holiday` | Manage holidays |
| GET | `/api/desk/requests` | Retrieve attendance requests |
| POST | `/api/desk/requests` | Submit attendance request |

### Identity and Analytics

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/identity/photo` | Submit profile photo |
| POST | `/api/identity/issue/{id}` | Issue student ID |
| POST | `/api/identity/pass` | Generate verification code |
| POST | `/api/identity/verify` | Verify student identity |
| GET | `/api/identity/audit` | Search audit history |
| GET | `/api/insights?days=30` | Attendance insights |
| GET | `/api/trends?month=2026-12` | Monthly attendance trends |

Protected endpoints require a valid bearer access token and the appropriate role or resource permissions.

## Attendance Policies

The default minimum attendance requirement is 75%.

Administrators can configure course-specific policies for minimum attendance, late arrival credit and approved medical leave exclusions.

Attendance statistics use the applicable course policy while retaining the original attendance records.

## Testing

Run the automated test suite.

```bash
mvn test
```

The PostgreSQL suite covers migrations, QR rotation and replay, concurrent scans, attendance requests, course policies, password recovery, digital IDs, timetables, roster import and scheduled jobs. It is skipped unless `PG_TEST_URL` names a local database whose name ends in `_test`. Use a separate empty database, never one with real data.

```powershell
$env:PG_TEST_URL="jdbc:postgresql://localhost:5432/smart_attendance_test"
$env:PG_TEST_USER="attendance_app"
$env:PG_TEST_PASSWORD="<local password>"
mvn test
```

Firebase delivery and real email delivery still need manual testing.

## Version History

| Version | Major Updates |
|---|---|
| v1.0.0 | Core REST API and attendance management |
| v1.1.0 | Lecture session management |
| v1.2.0 | Attendance reliability and database improvements |
| v1.4.0 | Authentication security, device sessions and attendance requests |
| v1.5.0 | Campus administration, analytics and Firebase integration |
| v1.6.0 | Academic management, dynamic QR rotation, digital identity and password recovery |
| v2.0.0 | Security updates, empty database setup, first administrator setup, PostgreSQL tests and production configuration |

## Project Status

Current version — **v2.0.0**

## Android Application

[Smart Attendance System](https://github.com/AMEY2908/Smart-Attendance-System)

## Developer

**Amey Verma**

[GitHub Profile](https://github.com/AMEY2908)
