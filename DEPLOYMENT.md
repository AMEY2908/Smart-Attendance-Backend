# Deployment

One Linux server with Java 21, PostgreSQL and an HTTPS reverse proxy. The backend listens on `127.0.0.1` and only the proxy is public.

The rate limits and scheduled jobs assume **one** running backend. Do not run several copies.

## 1. Database

```bash
sudo -u postgres createuser --pwprompt attendance_app
sudo -u postgres createdb -O attendance_app smart_attendance
```

Use a password of 16 or more characters. The backend creates every table on its first start.

## 2. Backend

Build with `mvn clean package` and copy `target/backend-2.0.0.jar` to `/opt/attendance/backend.jar`.

Create `/etc/attendance.env`, owned by root with mode 600:

```bash
DB_URL=jdbc:postgresql://localhost:5432/smart_attendance
DB_USERNAME=attendance_app
DB_PASSWORD=
JWT_SECRET=
MAIL_USERNAME=
MAIL_PASSWORD=
APP_ADMIN_EMAIL=
APP_ADMIN_PASSWORD=
```

Generate `JWT_SECRET` with `openssl rand -base64 32`. Changing it later signs everyone out.

Create `/etc/systemd/system/attendance.service`:

```ini
[Unit]
Description=Smart Attendance backend
After=network.target postgresql.service

[Service]
User=attendance
EnvironmentFile=/etc/attendance.env
ExecStart=/usr/bin/java -jar /opt/attendance/backend.jar
SuccessExitStatus=143
Restart=on-failure
NoNewPrivileges=true
ProtectSystem=strict
PrivateTmp=true

[Install]
WantedBy=multi-user.target
```

```bash
sudo useradd --system --no-create-home attendance
sudo systemctl enable --now attendance
curl http://127.0.0.1:8080/actuator/health
```

The last command should print `{"status":"UP"}`. Sign in as the administrator, then delete both `APP_ADMIN_` lines and restart.

Set the server and PostgreSQL to the campus time zone. Class times and reminders use it.

## 3. HTTPS

Point a domain at the server. Example `/etc/caddy/Caddyfile`, which obtains the certificate itself:

```text
attendance.example.org {
    request_body {
        max_size 1MB
    }
    reverse_proxy 127.0.0.1:8080
}
```

Open only ports 80 and 443. Never expose 8080 or 5432.

## 4. Android app

Add this to your private `~/.gradle/gradle.properties`, including the final slash:

```properties
ATTENDANCE_API_URL=https://attendance.example.org/
```

In Android Studio choose **Build > Generate Signed App Bundle or APK**. Keep the keystore and its passwords backed up and out of Git. Without them you cannot update the installed app.

## 5. Backups and updates

```bash
sudo -u postgres pg_dump -Fc smart_attendance > attendance-$(date +%F).backup
```

Run this daily, keep copies on another machine and test a restore. Take one before every update, then replace the jar and restart.
