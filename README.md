# Smart Attendance backend

Use JDK 21 and PostgreSQL. Supply environment variables from a secret manager or the IDE run configuration. See `.env.example` for names. Spring does not read that file automatically.

Development uses the dev profile. Only an empty development database with APP_SEED_ENABLED=true can receive demo users. Set three unique passwords for that run and then disable seeding. Reset or remove previously seeded users separately.

Production defaults to schema validation. Apply to a backed-up v1.2 schema with Flyway enabled. A fresh database needs the v1.2 tables provisioned first. Terminate HTTPS at a trusted reverse proxy on the same host. Keep the application on loopback.

Use a new 32-byte random signing secret encoded with standard Base64. The short-lived access JWT references an active database session. POST /api/auth/refresh rotates the opaque refresh token. POST /api/auth/logout invalidates the session. Both accept a JSON refreshToken field. Never put tokens in URLs or logs.

## 6. Key REST endpoints
| Method | Path | Purpose |
|---|---|---|
| POST | `/api/auth/login` | Returns JWT + user profile |
| GET | `/api/courses/student/{studentId}` | Student's enrolled courses |
| GET | `/api/courses/teacher/{teacherId}` | Teacher's courses |
| POST | `/api/qr/generate` | Teacher generates a temporary QR session token |
| POST | `/api/qr/scan` | Student scans QR → marks attendance |
| GET | `/api/attendance/history/{studentId}` | Attendance history |
| GET | `/api/attendance/stats/{studentId}` | Per-course % + totals |
| GET | `/api/attendance/course/{courseId}` | Teacher: attendance for a course |
| GET | `/api/notifications/{userId}` | Notifications list |
| PATCH | `/api/notifications/{userId}/read-all` | Mark all as read |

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
