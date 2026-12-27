package com.smartattendance.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartattendance.backend.model.*;
import com.smartattendance.backend.repository.*;
import com.smartattendance.backend.security.JwtUtil;
import com.smartattendance.backend.security.SessionStore;
import com.smartattendance.backend.service.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Runs only when PG_TEST_URL names a local database ending in _test. Never point it at real data. */
@EnabledIfEnvironmentVariable(named = "PG_TEST_URL",
        matches = "jdbc:postgresql://(localhost|127\\.0\\.0\\.1)(:[0-9]+)?/[A-Za-z0-9_]*_test")
@SpringBootTest(properties = {"app.seed.enabled=false", "app.push.enabled=false"})
@ActiveProfiles("dev")
@RecordApplicationEvents
@AutoConfigureMockMvc(printOnlyOnFailure = false, print = org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
class PostgresPhaseNineTest {
    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry p) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        String encoded = Base64.getEncoder().encodeToString(key);
        p.add("app.jwt.secret", () -> encoded);
        p.add("spring.datasource.url", () -> System.getenv("PG_TEST_URL"));
        p.add("spring.datasource.username", () -> System.getenv("PG_TEST_USER"));
        p.add("spring.datasource.password", () -> System.getenv().getOrDefault("PG_TEST_PASSWORD", ""));
    }

    @MockitoBean JavaMailSender mail; // No real email leaves this test.
    @Autowired ApplicationEvents published;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired TransactionTemplate tx;
    @Autowired UserRepository users;
    @Autowired CourseRepository courses;
    @Autowired EnrollmentRepository enrollments;
    @Autowired SessionStore sessions;
    @Autowired JwtUtil jwt;
    @Autowired PasswordEncoder encoder;
    @Autowired AgendaJob agenda;
    @Autowired WeeklyJob weekly;
    private static final String PASSWORD = "Test-" + UUID.randomUUID();

    private User user(Role role) {
        return users.save(User.builder().email(UUID.randomUUID() + "@example.org").name("Example")
                .role(role).password(encoder.encode(PASSWORD)).build());
    }
    private String access(User u) { return jwt.issue(u.getId(), sessions.start(u.getId()).id()); }
    private Course course(User teacher, User... students) {
        var c = courses.save(Course.builder().teacher(teacher).name("Algebra").code("T" + UUID.randomUUID()).build());
        for (var s : students) enrollments.save(Enrollment.builder().course(c).student(s).build());
        return c;
    }
    private JsonNode send(MockHttpServletRequestBuilder req, String token, Object body, int expected) throws Exception {
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (body != null) req.contentType("application/json").content(json.writeValueAsBytes(body));
        var r = mvc.perform(req).andReturn().getResponse();
        assertEquals(expected, r.getStatus(), r.getContentAsString());
        return json.readTree(r.getContentAsByteArray());
    }
    private Map<String, Object> fix(Long course) {
        return new HashMap<>(Map.of("courseId", course, "latitude", 17.0, "longitude", 72.0,
                "accuracyMeters", 15, "capturedAtMs", System.currentTimeMillis()));
    }
    private Map<String, Object> scan(Course c, User s, String token) {
        var m = fix(c.getId());
        m.put("studentId", s.getId());
        m.put("token", token);
        return m;
    }
    private String open(Course c, User teacher, String token) throws Exception {
        var m = fix(c.getId());
        m.put("teacherId", teacher.getId());
        return send(post("/api/qr/generate"), token, m, 200).get("token").asText();
    }
    /** A closed lecture with one record. */
    private long record(Course c, User s, String status) {
        long lecture = db.queryForObject("""
            insert into lecture_sessions(course_id,opened_at,closes_at,closed_at)
            values(?,localtimestamp-interval '5 minutes',localtimestamp-interval '2 minutes',localtimestamp) returning id
            """, Long.class, c.getId());
        return db.queryForObject("""
            insert into attendance_records(student_id,course_id,lecture_session_id,status,marked_at)
            values(?,?,?,?,localtimestamp) returning id""", Long.class, s.getId(), c.getId(), lecture, status);
    }
    private String status(long id) {
        return db.queryForObject("select status from attendance_records where id=?", String.class, id);
    }
    private static Map<String, Object> group() {
        return Map.of("year", "2026-2027", "term", 5, "cohort", "A", "section", "1", "department", "Computing");
    }

    @Test void everyMigrationSucceeded() {
        assertEquals(0, db.queryForObject("select count(*) from flyway_schema_history where not success", Integer.class));
        assertEquals(1, db.queryForObject("select count(*) from flyway_schema_history where version='8'", Integer.class));
    }

    @Test void rotatedQrCannotBeReplayed() throws Exception {
        var teacher = user(Role.TEACHER); var student = user(Role.STUDENT);
        var c = course(teacher, student);
        String t = access(teacher), s = access(student);
        String old = open(c, teacher, t);
        db.update("update qr_sessions set created_at=created_at-interval '21 seconds' where course_id=?", c.getId());
        send(post("/api/qr/scan"), s, scan(c, student, old), 400);
        String now = send(get("/api/qr/course/" + c.getId() + "/active"), t, null, 200).get("token").asText();
        assertNotEquals(old, now);
        send(post("/api/qr/scan"), s, scan(c, student, now.substring(0, now.length() - 2) + "xx"), 400);
        send(post("/api/qr/scan"), s, scan(c, student, "nonsense"), 400);
        // A code belongs to one lecture only.
        var c2 = course(teacher, student);
        open(c2, teacher, t);
        long id2 = db.queryForObject("select id from qr_sessions where course_id=?", Long.class, c2.getId());
        send(post("/api/qr/scan"), s, scan(c2, student, id2 + now.substring(now.indexOf('.'))), 400);
        send(post("/api/qr/scan"), s, scan(c, student, now), 200);
        send(post("/api/qr/scan"), s, scan(c, student, now), 409);
    }

    @Test void closingMarksEachMissingStudentOnce() throws Exception {
        var teacher = user(Role.TEACHER); var a = user(Role.STUDENT); var b = user(Role.STUDENT);
        var c = course(teacher, a, b);
        String t = access(teacher), qr = open(c, teacher, t);
        send(post("/api/qr/scan"), access(a), scan(c, a, qr), 200);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> close = () -> mvc.perform(post("/api/qr/course/" + c.getId() + "/close")
                    .header("Authorization", "Bearer " + t)).andReturn().getResponse().getStatus();
            for (var f : pool.invokeAll(List.of(close, close))) assertEquals(200, f.get());
        }
        assertEquals(List.of("ABSENT", "PRESENT"), db.queryForList(
                "select status from attendance_records where course_id=? order by status", String.class, c.getId()));
    }

    @Test void correctionLifecycle() throws Exception {
        var teacher = user(Role.TEACHER); var student = user(Role.STUDENT); var stranger = user(Role.STUDENT);
        var c = course(teacher, student);
        long id = record(c, student, "ABSENT");
        String s = access(student), t = access(teacher);
        var ask = Map.of("recordId", id, "kind", "CORRECTION", "target", "PRESENT", "reason", "I was there\nsecond line");
        send(post("/api/desk/requests"), access(stranger), ask, 403);
        send(post("/api/desk/requests"), t, ask, 403);
        send(post("/api/desk/requests"), s, Map.of("recordId", id, "kind", "CORRECTION", "target", "ABSENT", "reason", "x"), 400);
        send(post("/api/desk/requests"), s, ask, 200);
        send(post("/api/desk/requests"), s, ask, 409);
        assertEquals(0, send(get("/api/desk/requests"), access(stranger), null, 200).size());
        long ticket = send(get("/api/desk/requests"), t, null, 200).get(0).get("id").asLong();
        var yes = Map.of("approve", true, "reply", "Checked");
        send(post("/api/desk/requests/" + ticket), access(user(Role.TEACHER)), yes, 403);
        send(post("/api/desk/requests/" + ticket), s, yes, 403);
        assertEquals("ABSENT", status(id));
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> decide = () -> mvc.perform(post("/api/desk/requests/" + ticket).header("Authorization", "Bearer " + t)
                    .contentType("application/json").content(json.writeValueAsBytes(yes))).andReturn().getResponse().getStatus();
            var results = pool.invokeAll(List.of(decide, decide));
            assertEquals(List.of(200, 409), Stream.of(results.get(0).get(), results.get(1).get()).sorted().toList());
        }
        assertEquals("PRESENT", status(id));
        assertEquals("APPROVED", send(get("/api/desk/requests"), s, null, 200).get(0).get("state").asText());
        // Rejection leaves the record alone.
        long second = record(c, student, "ABSENT");
        send(post("/api/desk/requests"), s, Map.of("recordId", second, "kind", "CORRECTION", "target", "LATE", "reason", "Bus"), 200);
        long next = send(get("/api/desk/requests"), t, null, 200).get(0).get("id").asLong();
        send(post("/api/desk/requests/" + next), t, Map.of("approve", false, "reply", "No"), 200);
        assertEquals("ABSENT", status(second));
    }

    @Test void openLectureRefusesRequests() throws Exception {
        var teacher = user(Role.TEACHER); var student = user(Role.STUDENT);
        var c = course(teacher, student);
        String s = access(student);
        send(post("/api/qr/scan"), s, scan(c, student, open(c, teacher, access(teacher))), 200);
        long id = db.queryForObject("select id from attendance_records where course_id=?", Long.class, c.getId());
        send(post("/api/desk/requests"), s, Map.of("recordId", id, "kind", "CORRECTION", "target", "ABSENT", "reason", "x"), 403);
    }

    @Test void policyControlsPercentages() throws Exception {
        var teacher = user(Role.TEACHER); var student = user(Role.STUDENT);
        var c = course(teacher, student);
        record(c, student, "PRESENT");
        record(c, student, "LATE");
        long sick = record(c, student, "ABSENT");
        String s = access(student), t = access(teacher), a = access(user(Role.ADMIN));
        send(post("/api/desk/requests"), s, Map.of("recordId", sick, "kind", "MEDICAL", "target", "ABSENT", "reason", "Unwell"), 200);
        long ticket = send(get("/api/desk/requests"), t, null, 200).get(0).get("id").asLong();
        send(post("/api/desk/requests/" + ticket), t, Map.of("approve", true, "reply", "Ok"), 200);
        send(post("/api/desk/requests"), s, Map.of("recordId", sick, "kind", "MEDICAL", "target", "ABSENT", "reason", "Again"), 409);
        String stats = "/api/attendance/stats/" + student.getId();
        assertEquals(66.7, send(get(stats), s, null, 200).get("overallPercentage").asDouble());
        send(post("/api/academic/course/" + c.getId()), a, Map.of("group", group(), "minimum", 80, "late", true, "medical", true), 200);
        assertEquals(100.0, send(get(stats), s, null, 200).get("overallPercentage").asDouble());
        send(post("/api/academic/course/" + c.getId()), a, Map.of("group", group(), "minimum", 80, "late", false, "medical", true), 200);
        assertEquals(50.0, send(get(stats), s, null, 200).get("overallPercentage").asDouble());
        var shortage = send(get("/api/academic"), s, null, 200).get("shortage").get(0);
        assertEquals(3, shortage.get("needed").asInt()); // (1+3)/(2+3)=80%
    }

    @Test void recoveryCodeIsSingleUseAndRevokesSessions() throws Exception {
        var u = user(Role.STUDENT);
        String before = access(u);
        send(post("/api/auth/code"), null, Map.of("email", u.getEmail()), 200);
        String body = published.stream(AcademicMail.Letter.class).filter(l -> l.address().equals(u.getEmail()))
                .reduce((x, y) -> y).orElseThrow().body();
        String code = body.replaceAll("(?s).*code is ([0-9]{8}).*", "$1");
        String wrong = code.equals("00000000") ? "00000001" : "00000000";
        String next = "Next-" + UUID.randomUUID();
        assertFalse(send(post("/api/auth/recover"), null, Map.of("email", u.getEmail(), "code", wrong, "password", next), 200).asBoolean());
        send(get("/api/users/" + u.getId()), before, null, 200);
        assertTrue(send(post("/api/auth/recover"), null, Map.of("email", u.getEmail(), "code", code, "password", next), 200).asBoolean());
        send(get("/api/users/" + u.getId()), before, null, 401);
        assertFalse(send(post("/api/auth/recover"), null, Map.of("email", u.getEmail(), "code", code, "password", PASSWORD), 200).asBoolean());
        send(post("/api/auth/login"), null, Map.of("email", u.getEmail(), "password", PASSWORD), 401);
        send(post("/api/auth/login"), null, Map.of("email", u.getEmail(), "password", next), 200);
        // Unknown addresses look the same to the caller.
        send(post("/api/auth/code"), null, Map.of("email", UUID.randomUUID() + "@example.org"), 200);
        assertFalse(send(post("/api/auth/recover"), null, Map.of("email", UUID.randomUUID() + "@example.org", "code", code, "password", next), 200).asBoolean());
    }

    @Test void recoveryCodeExpiresAndLocksAfterFiveTries() throws Exception {
        var u = user(Role.STUDENT);
        var body = Map.of("email", u.getEmail(), "code", "12345678", "password", "Next-" + UUID.randomUUID());
        db.update("insert into password_codes(user_id,digest,expires) values(?,?,localtimestamp-interval '1 second')", u.getId(), encoder.encode("12345678"));
        assertFalse(send(post("/api/auth/recover"), null, body, 200).asBoolean());
        db.update("update password_codes set expires=localtimestamp+interval '5 minutes',attempts=5 where user_id=?", u.getId());
        assertFalse(send(post("/api/auth/recover"), null, body, 200).asBoolean());
        db.update("update password_codes set attempts=4 where user_id=?", u.getId());
        assertTrue(send(post("/api/auth/recover"), null, body, 200).asBoolean());
    }

    @Test void digitalIdIsShortLivedAndSingleUse() throws Exception {
        var student = user(Role.STUDENT);
        String s = access(student), t = access(user(Role.TEACHER)), a = access(user(Role.ADMIN));
        long id = student.getId();
        assertFalse(send(post("/api/identity/pass"), s, null, 200).has("token"));
        var image = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "jpg", image);
        send(post("/api/identity/photo"), s, Map.of("jpeg", Base64.getEncoder().encodeToString("not a photo".getBytes())), 400);
        send(post("/api/identity/photo"), s, Map.of("jpeg", Base64.getEncoder().encodeToString(image.toByteArray())), 200);
        send(post("/api/academic/promote"), a, Map.of("ids", List.of(id), "group", group()), 200);
        var review = send(get("/api/identity/review/" + id), a, null, 200);
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(review.get("photo").asText().getBytes()));
        send(post("/api/identity/issue/" + id), a, Map.of("until", LocalDate.now().minusDays(1), "name", "Example", "photoHash", hash), 409);
        send(post("/api/identity/issue/" + id), a, Map.of("until", LocalDate.now().plusDays(30), "name", "Other", "photoHash", hash), 409);
        send(post("/api/identity/issue/" + id), a, Map.of("until", LocalDate.now().plusDays(30), "name", "Example", "photoHash", hash), 200);
        String code = send(post("/api/identity/pass"), s, null, 200).get("token").asText();
        assertEquals("Example", send(post("/api/identity/verify"), t, Map.of("token", code), 200).get("name").asText());
        send(post("/api/identity/verify"), t, Map.of("token", code), 400);
        code = send(post("/api/identity/pass"), s, null, 200).get("token").asText();
        db.update("update card_passes set expires=localtimestamp-interval '1 second' where user_id=?", id);
        send(post("/api/identity/verify"), t, Map.of("token", code), 400);
        code = send(post("/api/identity/pass"), s, null, 200).get("token").asText();
        db.update("update auth_sessions set revoked=true where user_id=?", id);
        send(post("/api/identity/verify"), t, Map.of("token", code), 400);
        s = access(student);
        code = send(post("/api/identity/pass"), s, null, 200).get("token").asText();
        send(post("/api/identity/issue/" + id), a, Map.of(), 200);
        send(post("/api/identity/verify"), t, Map.of("token", code), 400);
        assertFalse(send(post("/api/identity/pass"), s, null, 200).has("token"));
    }

    @Test void timetableConflictsMovesAndHolidays() throws Exception {
        var teacher = user(Role.TEACHER); var student = user(Role.STUDENT);
        var c = course(teacher, student); var other = course(teacher); var elsewhere = course(user(Role.TEACHER));
        String a = access(user(Role.ADMIN)), room = "R" + UUID.randomUUID().toString().substring(0, 8);
        var day = LocalDate.now().plusDays(3);
        int weekday = day.getDayOfWeek().getValue();
        send(post("/api/academic/slot"), a, slot(c, weekday, null, "09:00", "10:00", room), 200);
        send(post("/api/academic/slot"), a, slot(other, weekday, null, "09:30", "10:30", room + "x"), 409);
        send(post("/api/academic/slot"), a, slot(elsewhere, weekday, null, "09:30", "10:30", room.toLowerCase()), 409);
        send(post("/api/academic/slot"), a, slot(elsewhere, weekday, null, "10:00", "11:00", room), 200);
        send(post("/api/academic/slot"), a, slot(c, weekday, null, "12:00", "11:00", room), 409);
        String s = access(student);
        int before = send(get("/api/academic"), s, null, 200).get("agenda").size();
        assertEquals(4, before);
        long id = db.queryForObject("select id from class_slots where course_id=?", Long.class, c.getId());
        send(delete("/api/academic/slot/" + id + "?course=" + c.getId() + "&day=" + day), a, null, 200);
        assertEquals(3, send(get("/api/academic"), s, null, 200).get("agenda").size());
        var off = day.plusDays(7);
        send(post("/api/academic/holiday"), a, Map.of("day", off, "title", "Holiday"), 200);
        assertEquals(2, send(get("/api/academic"), s, null, 200).get("agenda").size());
        send(post("/api/academic/slot"), a, slot(c, 0, off, "15:00", "16:00", room), 409);
        send(post("/api/academic/holiday"), a, Map.of("day", off, "title", ""), 200);
        assertEquals(3, send(get("/api/academic"), s, null, 200).get("agenda").size());
        send(delete("/api/academic/slot/" + id + "?course=" + c.getId()), a, null, 200);
        assertEquals(0, send(get("/api/academic"), s, null, 200).get("agenda").size());
    }
    private Map<String, Object> slot(Course c, int weekday, LocalDate day, String start, String end, String room) {
        var m = new HashMap<String, Object>(Map.of("course", c.getId(), "weekday", weekday, "start", start, "end", end, "room", room));
        if (day != null) m.put("day", day);
        return m;
    }

    @Test void rosterPreviewWritesNothingThenImports() throws Exception {
        var teacher = user(Role.TEACHER);
        var c = course(teacher);
        String a = access(user(Role.ADMIN)), mail = UUID.randomUUID() + "@example.org", roll = "R" + UUID.randomUUID();
        var row = Map.of("name", "New Student", "email", mail, "roll", roll);
        var clash = Map.of("name", "Clash", "email", teacher.getEmail(), "roll", "Z" + UUID.randomUUID());
        var preview = send(post("/api/academic/import"), a, Map.of("course", c.getId(), "rows", List.of(row, row, clash), "apply", false), 200);
        assertTrue(preview.get(0).asText().endsWith("Create and enroll"));
        assertTrue(preview.get(1).asText().endsWith("Duplicate in file"));
        assertTrue(preview.get(2).asText().endsWith("Email or roll conflict"));
        assertTrue(users.findByEmail(mail).isEmpty());
        send(post("/api/academic/import"), a, Map.of("course", c.getId(), "rows", List.of(row), "apply", true), 200);
        assertTrue(users.findByEmail(mail).isPresent());
        assertTrue(send(post("/api/academic/import"), a, Map.of("course", c.getId(), "rows", List.of(row), "apply", true), 200)
                .get(0).asText().endsWith("Already enrolled"));
        send(post("/api/academic/archive/" + c.getId()), a, null, 200);
        send(post("/api/academic/archive/" + c.getId()), a, null, 409);
        assertEquals(0, send(get("/api/courses/teacher/" + teacher.getId()), access(teacher), null, 200).size());
    }

    @Test void adminManagesPeopleAndCourses() throws Exception {
        String a = access(user(Role.ADMIN)), mail = UUID.randomUUID() + "@example.org";
        send(post("/api/admin/people"), a, Map.of("name", "T", "email", mail, "role", "TEACHER", "password", PASSWORD), 200);
        send(post("/api/admin/people"), a, Map.of("name", "T", "email", mail.toUpperCase(), "role", "TEACHER", "password", PASSWORD), 409);
        long teacher = users.findByEmail(mail).orElseThrow().getId();
        String code = "C" + UUID.randomUUID().toString().substring(0, 12);
        send(post("/api/admin/courses"), a, Map.of("name", "C", "code", code, "teacherId", teacher), 200);
        send(post("/api/admin/courses"), a, Map.of("name", "C", "code", code.toLowerCase(), "teacherId", teacher), 409);
        long c = db.queryForObject("select id from courses where code=?", Long.class, code.toUpperCase());
        long student = user(Role.STUDENT).getId();
        String path = "/api/admin/courses/" + c + "/students/" + student;
        send(put(path), a, null, 200);
        send(put(path), a, null, 200);
        assertEquals(1, enrollments.findByCourseId(c).size());
        send(delete(path), a, null, 200);
        assertEquals(0, enrollments.findByCourseId(c).size());
        send(get("/api/identity/audit?q=" + code), a, null, 200);
    }

    @Test void everyReadScreenWorksForItsRole() throws Exception {
        var teacher = user(Role.TEACHER); var student = user(Role.STUDENT);
        var c = course(teacher, student);
        record(c, student, "ABSENT"); record(c, student, "ABSENT");
        String s = access(student), t = access(teacher), a = access(user(Role.ADMIN));
        String month = YearMonth.now().toString();
        for (String who : List.of(s, t, a)) {
            for (String path : List.of("/api/academic", "/api/trends?month=" + month, "/api/insights?days=7",
                    "/api/insights?days=30", "/api/insights?days=90", "/api/account/devices", "/api/identity/profile"))
                send(get(path), who, null, 200);
        }
        assertEquals(2, send(get("/api/trends?month=" + month), s, null, 200).get("streaks").get(0).get("streak").asInt());
        for (String path : List.of("/api/desk/days", "/api/desk/requests", "/api/courses", "/api/attendance/history/" + student.getId(),
                "/api/notifications/" + student.getId())) send(get(path), s, null, 200);
        for (String path : List.of("/api/attendance/course/" + c.getId(), "/api/attendance/course/" + c.getId() + "/stats",
                "/api/courses/" + c.getId())) send(get(path), t, null, 200);
        for (String path : List.of("/api/admin", "/api/account/overview", "/api/identity/audit")) send(get(path), a, null, 200);
        var csv = mvc.perform(get("/api/attendance/course/" + c.getId() + "/export").header("Authorization", "Bearer " + t)).andReturn().getResponse();
        assertEquals(200, csv.getStatus());
        assertEquals(3, csv.getContentAsString().lines().count());
        send(patch("/api/notifications/" + student.getId() + "/read-all"), s, null, 200);
    }

    @Test void scheduledJobsRun() {
        var teacher = user(Role.TEACHER); var student = user(Role.STUDENT);
        var c = course(teacher, student);
        var orphan = courses.save(Course.builder().name("No teacher").code("T" + UUID.randomUUID()).build());
        // Starts within ten minutes. Skipped near midnight, when a slot cannot cross the date.
        org.junit.jupiter.api.Assumptions.assumeTrue(LocalTime.now().isBefore(LocalTime.of(23, 30)));
        for (var x : List.of(orphan, c)) db.update("""
            insert into class_slots(course_id,once_on,starts,ends,room)
            values(?,current_date,(localtimestamp+interval '5 minutes')::time,(localtimestamp+interval '15 minutes')::time,'Lab')""", x.getId());
        agenda.remind();
        agenda.remind();
        String count = "select count(*) from notifications where user_id=? and title=?";
        assertEquals(1, db.queryForObject(count, Integer.class, student.getId(), "Upcoming class"));
        assertEquals(1, db.queryForObject(count, Integer.class, teacher.getId(), "Upcoming class"));
        db.update("update users set weekly_digest=true where id=?", student.getId());
        long id = record(c, student, "PRESENT");
        db.update("update lecture_sessions set opened_at=current_date-2 where id=(select lecture_session_id from attendance_records where id=?)", id);
        weekly.send();
        weekly.send();
        assertEquals(1, db.queryForObject(count, Integer.class, student.getId(), "Weekly attendance"));
    }

    @Test void manualEditWinsOverAnEarlierChange() throws Exception {
        var teacher = user(Role.TEACHER); var student = user(Role.STUDENT);
        var c = course(teacher, student);
        long id = record(c, student, "ABSENT");
        String t = access(teacher);
        try (var pool = Executors.newSingleThreadExecutor()) {
            Future<Integer> edit = tx.execute(x -> {
                db.update("update attendance_records set status='PRESENT' where id=?", id);
                var f = pool.submit(() -> mvc.perform(patch("/api/attendance/" + id + "/status").header("Authorization", "Bearer " + t)
                        .contentType("application/json").content("{\"status\":\"ABSENT\"}")).andReturn().getResponse().getStatus());
                try { Thread.sleep(1500); } catch (InterruptedException e) { throw new IllegalStateException(e); }
                return f;
            });
            assertEquals(200, edit.get(10, TimeUnit.SECONDS));
        }
        assertEquals("ABSENT", status(id));
        send(patch("/api/attendance/" + id + "/status"), access(user(Role.TEACHER)), Map.of("status", "LATE"), 403);
    }

    @Test void clientMistakesAreNotServerErrors() throws Exception {
        var student = user(Role.STUDENT);
        String s = access(student);
        send(get("/api/unknown"), s, null, 404);
        send(get("/api/unknown"), null, null, 401);
        send(delete("/api/courses"), s, null, 405);
        var r = mvc.perform(put("/api/users/" + student.getId()).header("Authorization", "Bearer " + s)
                .contentType("text/plain").content("x")).andReturn().getResponse();
        assertEquals(415, r.getStatus());
        var xml = mvc.perform(post("/api/auth/login").contentType("application/xml").content("<x/>")).andReturn().getResponse();
        assertEquals(415, xml.getStatus());
        var reply = mvc.perform(get("/api/courses").header("Authorization", "Bearer " + s).accept("application/xml", "*/*")).andReturn().getResponse();
        assertTrue(reply.getContentType().startsWith("application/json"));
    }

    @Test void selfRenameIsAudited() throws Exception {
        var student = user(Role.STUDENT);
        send(put("/api/users/" + student.getId()), access(student), Map.of("name", "Someone Else"), 200);
        assertEquals(1, db.queryForObject("select count(*) from campus_log where actor=? and event='Profile name changed'",
                Integer.class, student.getId()));
    }

    @Test void absentStudentIsWarnedWithoutEverScanning() throws Exception {
        var teacher = user(Role.TEACHER); var absent = user(Role.STUDENT); var present = user(Role.STUDENT);
        var c = course(teacher, absent, present);
        String t = access(teacher), qr = open(c, teacher, t);
        send(post("/api/qr/scan"), access(present), scan(c, present, qr), 200);
        send(post("/api/qr/course/" + c.getId() + "/close"), t, null, 200);
        String count = "select count(*) from notifications where user_id=? and type='LOW_ATTENDANCE'";
        org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertEquals(1, db.queryForObject(count, Integer.class, absent.getId())));
        assertEquals(0, db.queryForObject(count, Integer.class, present.getId()));
        // A second lecture on the same day does not repeat the warning.
        open(c, teacher, t);
        send(post("/api/qr/course/" + c.getId() + "/close"), t, null, 200);
        org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertEquals(1, db.queryForObject(count, Integer.class, present.getId())));
        Thread.sleep(500);
        assertEquals(1, db.queryForObject(count, Integer.class, absent.getId()));
    }

    @Test void firstAdministratorIsCreatedOnlyOnce() {
        tx.executeWithoutResult(status -> {
            db.update("update users set role='TEACHER' where role='ADMIN'");
            var setup = new com.smartattendance.backend.config.FirstAdmin(db, encoder);
            String mail = UUID.randomUUID() + "@example.org";
            String admins = "select count(*) from users where role='ADMIN'";
            setup(setup, "", "");
            setup.run();
            assertEquals(0, db.queryForObject(admins, Integer.class));
            setup(setup, mail, "too-short");
            assertThrows(IllegalStateException.class, setup::run);
            setup(setup, "not an email", PASSWORD);
            assertThrows(IllegalStateException.class, setup::run);
            setup(setup, mail.toUpperCase(), PASSWORD);
            setup.run();
            assertEquals(mail, db.queryForObject("select email from users where role='ADMIN'", String.class));
            assertTrue(encoder.matches(PASSWORD, db.queryForObject("select password from users where role='ADMIN'", String.class)));
            setup(setup, "second" + mail, "Another-" + PASSWORD);
            setup.run();
            assertEquals(1, db.queryForObject(admins, Integer.class));
            status.setRollbackOnly();
        });
    }
    private static void setup(Object target, String email, String password) {
        org.springframework.test.util.ReflectionTestUtils.setField(target, "email", email);
        org.springframework.test.util.ReflectionTestUtils.setField(target, "password", password);
    }

    @Test void healthIsPublicAndRevealsNothing() throws Exception {
        assertEquals("{\"status\":\"UP\"}", send(get("/actuator/health"), null, null, 200).toString());
        send(get("/actuator/env"), null, null, 401);
        send(get("/actuator/env"), access(user(Role.ADMIN)), null, 404);
    }

    @Test void accountLimitHoldsWhileOthersOnTheNetworkSignIn() throws Exception {
        var target = user(Role.STUDENT);
        var wrong = Map.of("email", target.getEmail(), "password", "wrong");
        for (int i = 0; i < 6; i++) send(post("/api/auth/login"), null, wrong, 401);
        send(post("/api/auth/login"), null, wrong, 429);
        var other = user(Role.STUDENT);
        send(post("/api/auth/login"), null, Map.of("email", other.getEmail(), "password", PASSWORD), 200);
    }
}
