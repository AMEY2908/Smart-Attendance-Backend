# Smart Attendance — Spring Boot Backend (PostgreSQL)

KINDLY FOLLOW THIS 

## 1. Prerequisites
- JDK 17+
- Maven 3.9+
- PostgreSQL 14+ running locally (or remote)

## 2. Create the database
```sql
CREATE DATABASE smart_attendance;
```
Tables are auto-created/updated on startup (`spring.jpa.hibernate.ddl-auto: update`).

## 3. Configure Connection

The backend uses environment variables to manage database and authentication credentials.

Configure the following variables in your IntelliJ run configuration:

| Variable              | Description                                |
|-----------------------|--------------------------------------------|
| `DB_URL`              | PostgreSQL connection URL                  |
| `DB_USERNAME`         | PostgreSQL username                        |
| `DB_PASSWORD`         | PostgreSQL password                        |
| `JWT_SECRET`          | JWT signing secret                         |
| `MAIL_USERNAME`       | SMTP email address                         |
| `MAIL_PASSWORD`       | SMTP application password                  |
| `QR_VALIDITY_SECONDS` | QR session validity (default: 180 seconds) |

Default database connection URL:

`jdbc:postgresql://localhost:5432/smart_attendance`

Never commit actual database passwords, JWT secrets or SMTP credentials to version control.
## 4. Run
```bash
mvn spring-boot:run
```
Server starts on **http://localhost:8080**

## 5. Demo accounts (auto-seeded on first run)
| Role    | Email               | Password |
|---------|---------------------|----------|
| Student | student@college.edu | 1234     |
| Teacher | teacher@college.edu | 1234     |

data includes 3 courses (Android Development, Data Structures)
both demo students are enrolled in, plus a welcome notification.

## 6. Key REST endpoints
| Method | Path | Purpose |
|---|---|---|
| POST | `/api/auth/login` | Returns JWT + user profile |
| GET | `/api/courses/student/{studentId}` | Student's enrolled courses |
| GET | `/api/courses/teacher/{teacherId}` | Teacher's courses |
| POST | `/api/qr/generate` | Teacher generates a 60s QR session token |
| POST | `/api/qr/scan` | Student scans QR → marks attendance |
| GET | `/api/attendance/history/{studentId}` | Attendance history |
| GET | `/api/attendance/stats/{studentId}` | Per-course % + totals |
| GET | `/api/attendance/course/{courseId}` | Teacher: attendance for a course |
| GET | `/api/notifications/{userId}` | Notifications list |
| PATCH | `/api/notifications/{userId}/read-all` | Mark all as read |

## 7. Connecting the Android Application

The recommended local development setup uses ADB reverse over USB.

1. Start the PostgreSQL service.
2. Run the Spring Boot backend in IntelliJ IDEA.
3. Connect an Android device with USB debugging enabled.
4. Execute the following commands:

```
adb devices
adb reverse tcp:8080 tcp:8080
adb reverse --list
```

Configure `BASE_URL` in `data/network/RetrofitClient.kt`:

```kotlin
private const val BASE_URL = "http://127.0.0.1:8080/"
```

The backend is restricted to localhost for local development.

HTTP communication is intended for development only. Production deployment requires HTTPS and additional security hardening.

## 8. Architecture notes
- **JWT auth**: `/api/auth/login` issues a token; Android stores it in `RetrofitClient.authToken`
  and it's attached to every request via an OkHttp interceptor.
- **QR flow**: Teacher calls `/api/qr/generate` → gets a unique token (stored as a `QrSession`,
  60s expiry) → encoded into a QR image. Student scans it with CameraX/ML Kit →
  `/api/qr/scan` validates expiry + prevents duplicate check-ins → creates an `AttendanceRecord`
  → triggers an `ATTENDANCE_MARKED` notification.
- **Entities**: User, Course, Enrollment, AttendanceRecord, QrSession, Notification — all JPA
  entities mapped to PostgreSQL tables automatically.
---

## What's New — v1.2.0

### Dynamic Geofencing
- Teacher GPS coordinates captured during QR session generation.
- Session-specific geofence coordinates and radius stored in PostgreSQL.
- Configurable attendance radius with a default of 100 meters.
- Server-side distance calculation using the Haversine formula.
- Validation of student and teacher GPS coordinates.
- Attendance rejection when a student is outside the configured attendance area.

### Attendance Reliability
- Event-driven attendance notification handling.
- Notification processing after successful attendance transactions.
- Separate transactions for attendance notification processing.
- Improved exception handling to prevent notification failures from rolling back attendance records.

### Notification and Email Improvements
- 24-hour cooldown for low-attendance warnings.
- Email dispatch after successful notification transaction commits.
- Improved SMTP configuration and exception handling.
- QR notification messages aligned with configurable session expiration.

### Database Management
- Flyway integration for version-controlled database migrations.
- PostgreSQL migration support.
- Baseline support for existing database installations.
- Migration to repair the low-attendance notification constraint.
- Hibernate schema management retained for the remaining database schema.

### QR Session Management
- Configurable QR validity with a default of 180 seconds.
- Improved active QR session validation.
- Session-specific location verification.
- Improved attendance error responses.

**Release Status:** Development milestone. Demo accounts are intended for local testing only. GPS verification is not resistant to all location spoofing techniques.

---

## What's New — v1.1.0

### Lecture Session Management
- Dedicated lecture session management.
- Automatic attendance session expiration.
- Scheduled session monitoring.
- Automatic marking of absent students when sessions close.

### QR Attendance
- Active QR session retrieval API.
- Improved QR session lifecycle management.
- Prevention of duplicate active sessions.
- Manual attendance session termination.

### Attendance Statistics
- Course-wise attendance statistics API.
- Present and absent student counts.
- Attendance percentage calculation.
- Improved attendance repository queries.

### Security
- Centralized access control using AccessGuard.
- Improved endpoint authorization.
- Enhanced global exception handling.
- Environment-based credential management.
- Localhost-only binding for local development.

### Profile Management
- Teacher department modification support.
- Updated profile management API.

## Android Application

[Smart Attendance System](https://github.com/AMEY2908/Smart-Attendance-System)
