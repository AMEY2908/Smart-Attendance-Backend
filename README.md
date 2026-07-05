# Smart Attendance — Spring Boot Backend (PostgreSQL)

## 1. Prerequisites
- JDK 17+
- Maven 3.9+
- PostgreSQL 14+ running locally (or remote)

## 2. Create the database
```sql
CREATE DATABASE smart_attendance;
```
Tables are auto-created/updated on startup (`spring.jpa.hibernate.ddl-auto: update`).

## 3. Configure connection
Edit `src/main/resources/application.yml`:
```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/smart_attendance
    username: postgres
    password: postgres
```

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

Seeded data includes 3 courses (Android Development, Data Structures, Web Development)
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

## 7. Connecting the Android app
In `data/network/RetrofitClient.kt`, set `BASE_URL`:
- **Emulator** → `http://10.0.2.2:8080/` (default, already set)
- **Physical device** → `http://<your-pc-LAN-IP>:8080/` (must be on same Wi-Fi)
- **Deployed** → `https://your-domain.com/`

`AndroidManifest.xml` has `usesCleartextTraffic="true"` to allow local HTTP during development.
For production, deploy the backend behind HTTPS and remove that flag.

## 8. Architecture notes
- **JWT auth**: `/api/auth/login` issues a token; Android stores it in `RetrofitClient.authToken`
  and it's attached to every request via an OkHttp interceptor.
- **QR flow**: Teacher calls `/api/qr/generate` → gets a unique token (stored as a `QrSession`,
  60s expiry) → encoded into a QR image. Student scans it with CameraX/ML Kit →
  `/api/qr/scan` validates expiry + prevents duplicate check-ins → creates an `AttendanceRecord`
  → triggers an `ATTENDANCE_MARKED` notification.
- **Entities**: User, Course, Enrollment, AttendanceRecord, QrSession, Notification — all JPA
  entities mapped to PostgreSQL tables automatically.
