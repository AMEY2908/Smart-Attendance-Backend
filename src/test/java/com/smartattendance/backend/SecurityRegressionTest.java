package com.smartattendance.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartattendance.backend.config.RateLimiter;
import com.smartattendance.backend.model.*;
import com.smartattendance.backend.repository.*;
import com.smartattendance.backend.security.JwtUtil;
import com.smartattendance.backend.security.SessionStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:security;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa",
        "spring.datasource.password=", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false", "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:db/migration/V2__auth_sessions.sql,classpath:db/migration/V5__devices.sql,classpath:audit-test.sql",
        "app.agenda.enabled=false","app.seed.enabled=false", "app.jwt.expiration-ms=600000"
})
@ActiveProfiles("dev")
@AutoConfigureMockMvc(printOnlyOnFailure = false, print = org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
class SecurityRegressionTest {
    @DynamicPropertySource
    static void key(DynamicPropertyRegistry properties) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        String encoded = Base64.getEncoder().encodeToString(key);
        properties.add("app.jwt.secret", () -> encoded);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired CourseRepository courses;
    @Autowired EnrollmentRepository enrollments;
    @Autowired AttendanceRecordRepository records;
    @Autowired SessionStore sessions;
    @Autowired JwtUtil jwt;
    @Autowired PasswordEncoder encoder;
    private final String password = UUID.randomUUID().toString();

    private User user(Role role) {
        return users.save(User.builder().email(UUID.randomUUID() + "@example.org").name("Example")
                .role(role).password(encoder.encode(password)).build());
    }

    private String access(User u) {
        return jwt.issue(u.getId(), sessions.start(u.getId()).id());
    }

    private JsonNode send(MockHttpServletRequestBuilder req, String token, Object body, int expected) throws Exception {
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (body != null) req.contentType("application/json").content(json.writeValueAsBytes(body));
        var response = mvc.perform(req).andReturn().getResponse();
        assertEquals(expected, response.getStatus());
        return json.readTree(response.getContentAsByteArray());
    }

    @Test void authenticationAndOwnership() throws Exception {
        var student = user(Role.STUDENT);
        var teacher = user(Role.TEACHER);
        var other = user(Role.TEACHER);
        var course = courses.save(Course.builder().teacher(teacher).name("Algebra").code(UUID.randomUUID().toString()).build());
        String token = access(student);
        send(get("/api/users/1"), null, null, 401);
        send(get("/api/users/1"), "invalid", null, 401);
        send(get("/api/attendance/history/" + user(Role.STUDENT).getId()), token, null, 403);
        send(post("/api/qr/generate"), token, Map.of(), 403);
        send(post("/api/qr/course/" + course.getId() + "/close"), access(other), null, 403);
        send(put("/api/users/" + teacher.getId()), token, Map.of("name", "Change"), 403);
        send(get("/api/users/" + student.getId()), token, null, 200);
        assertTrue(send(get("/api/courses"), token, null, 200).isEmpty());
        send(post("/api/auth/login"), null, Map.of("email", student.getEmail(), "password", UUID.randomUUID()), 401);
        send(post("/api/auth/login"), null, Map.of(), 400);
    }

    @Test void rotationReplayAndLogout() throws Exception {
        var u = user(Role.STUDENT);
        var credentials = Map.of("email", u.getEmail(), "password", password);
        var login = send(post("/api/auth/login"), null, credentials, 200);
        var original = Map.of("refreshToken", login.get("refreshToken").asText());
        var rotated = send(post("/api/auth/refresh"), null, original, 200);
        assertNotEquals(login.get("refreshToken"), rotated.get("refreshToken"));
        String path = "/api/users/" + u.getId();
        send(get(path), rotated.get("token").asText(), null, 200);
        send(post("/api/auth/refresh"), null, original, 401);
        send(get(path), rotated.get("token").asText(), null, 401);
        var fresh = send(post("/api/auth/login"), null, credentials, 200);
        var logout = Map.of("refreshToken", fresh.get("refreshToken").asText());
        send(post("/api/auth/logout"), null, logout, 204);
        send(get(path), fresh.get("token").asText(), null, 401);
        send(post("/api/auth/refresh"), null, logout, 401);
    }

    @Test void expiredAccessIsRejected() throws Exception {
        var u = user(Role.STUDENT);
        var session = sessions.start(u.getId());
        var encoded = environment.getRequiredProperty("app.jwt.secret");
        var key = io.jsonwebtoken.security.Keys.hmacShaKeyFor(Base64.getDecoder().decode(encoded));
        String expired = io.jsonwebtoken.Jwts.builder().issuer("smart-attendance").subject(u.getId().toString())
                .claim("kind", "access").claim("sid", session.id())
                .issuedAt(new Date(System.currentTimeMillis() - 120000))
                .expiration(new Date(System.currentTimeMillis() - 60000))
                .signWith(key, io.jsonwebtoken.Jwts.SIG.HS256).compact();
        send(get("/api/users/" + u.getId()), expired, null, 401);
    }

    @Autowired org.springframework.core.env.Environment environment;

    @Test void rateLimitSeparatesKeys() {
        var limiter = new RateLimiter();
        limiter.check("one", 1);
        assertEquals(429, assertThrows(ResponseStatusException.class, () -> limiter.check("one", 1)).getStatusCode().value());
        limiter.check("two", 1);
    }

    private Map<String,Object> fix(Long courseId) {
        Map<String,Object> request = new HashMap<>();
        request.put("courseId", courseId);
        request.put("latitude", 17.0);
        request.put("longitude", 72.0);
        request.put("accuracyMeters", 15);
        request.put("capturedAtMs", System.currentTimeMillis());
        return request;
    }

    @Test void sharedQrAndConcurrentScans() throws Exception {
        var teacher = user(Role.TEACHER);
        var a = user(Role.STUDENT);
        var b = user(Role.STUDENT);
        var outsider = user(Role.STUDENT);
        var course = courses.save(Course.builder().teacher(teacher).code(UUID.randomUUID().toString()).name("Geometry").build());
        for (var student : List.of(a, b)) {
            enrollments.save(Enrollment.builder().course(course).student(student).build());
        }
        String teacherToken = access(teacher);
        var open = fix(course.getId());
        open.put("teacherId", teacher.getId());
        String qr = send(post("/api/qr/generate"), teacherToken, open, 200).get("token").asText();
        var request = fix(course.getId());
        request.put("token", qr);
        request.put("studentId", outsider.getId());
        send(post("/api/qr/scan"), access(outsider), request, 403);
        String token = access(a);
        request.put("studentId", a.getId());
        request.put("courseId", course.getId() + 1);
        send(post("/api/qr/scan"), token, request, 403);
        request.put("courseId", course.getId());
        request.put("latitude", 18.0);
        send(post("/api/qr/scan"), token, request, 403);
        request.put("latitude", 17.0);
        request.put("capturedAtMs", 0);
        send(post("/api/qr/scan"), token, request, 400);
        request.put("capturedAtMs", System.currentTimeMillis());
        request.put("accuracyMeters", 500);
        send(post("/api/qr/scan"), token, request, 400);
        request.put("accuracyMeters", 12);
        var start = new CyclicBarrier(2);
        Callable<Integer> scan = () -> {
            start.await(5, TimeUnit.SECONDS);
            return mvc.perform(post("/api/qr/scan").header("Authorization","Bearer " + token)
                    .contentType("application/json").content(json.writeValueAsBytes(request)))
                    .andReturn().getResponse().getStatus();
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var f1 = pool.submit(scan);
            var f2 = pool.submit(scan);
            assertEquals(List.of(200,409), java.util.stream.Stream.of(f1.get(), f2.get()).sorted().toList());
        }
        request.put("studentId", b.getId());
        send(post("/api/qr/scan"), access(b), request, 200);
        assertEquals(2, records.findByCourseIdOrderByMarkedAtDesc(course.getId()).size());
        send(post("/api/qr/course/" + course.getId() + "/close"), teacherToken, null, 200);
        send(post("/api/qr/scan"), access(b), request, 400);
    }

    @Test void accountBoundariesAndRevocation() throws Exception {
        var student = user(Role.STUDENT);
        var current = access(student);
        var other = sessions.start(student.getId());
        var otherAccess = jwt.issue(student.getId(),other.id());
        var unrelated = access(user(Role.STUDENT));
        var devices = send(get("/api/account/devices"),current,null,200);
        assertEquals(2,devices.size());
        int marked = 0;
        for (var device : devices) {
            if (device.path("current").asBoolean()) marked++;
            assertFalse(device.has("refreshToken"));
        }
        assertEquals(1,marked);
        send(get("/api/account/overview"),current,null,403);
        send(get("/api/account/overview"),access(user(Role.TEACHER)),null,403);
        send(get("/api/desk/days"),access(user(Role.TEACHER)),null,403);
        send(get("/api/desk/requests"),null,null,401);
        send(delete("/api/account/devices/"+other.id()),unrelated,null,200);
        send(get("/api/account/devices"),otherAccess,null,200);
        send(delete("/api/account/devices/"+other.id()),current,null,200);
        send(get("/api/account/devices"),otherAccess,null,401);
        var third = access(student);
        send(delete("/api/account/devices"),current,null,200);
        send(get("/api/account/devices"),third,null,401);
        assertEquals(1,send(get("/api/account/devices"),current,null,200).size());
        send(get("/api/account/devices"),unrelated,null,200);
    }

    @Test void campusPermissionsAndValidation() throws Exception {
        String admin=access(user(Role.ADMIN));
        String student=access(user(Role.STUDENT));
        String teacher=access(user(Role.TEACHER));
        var slot=Map.of("day","Monday","start","09:00","end","10:00","room","A2");
        send(get("/api/admin"),null,null,401);
        for(String token:List.of(student,teacher)) {
            send(get("/api/admin"),token,null,403);
            send(put("/api/insights/1/slot"),token,slot,403);
            send(post("/api/admin/people/1/signout"),token,null,403);
            send(put("/api/admin/courses/1/students/1"),token,null,403);
            send(delete("/api/admin/courses/1/students/1"),token,null,403);
        }
        assertTrue(send(get("/api/admin"),admin,null,200).path("people").isArray());
        send(post("/api/admin/people"),admin,Map.of("role","ADMIN","name","Example",
            "email","example@example.org","password",password),400);
        send(get("/api/insights?days=300"),student,null,400);
        send(put("/api/insights/1/slot"),admin,Map.of("day","Monday","start","11:00","end","10:00","room","A2"),400);
    }

    @Test void phaseSevenBoundaries() throws Exception {
        String student=access(user(Role.STUDENT));
        String teacher=access(user(Role.TEACHER));
        send(get("/api/academic"),null,null,401);
        for(String who:List.of(student,teacher)){
            send(post("/api/academic/archive/1"),who,null,403);
            send(delete("/api/academic/slot/1?course=1"),who,null,403);
        }
        send(post("/api/auth/recover"),null,Map.of("email","bad","code","12","password","bad"),400);
        send(post("/api/account/password"),null,null,401);

        send(get("/api/identity/audit"),teacher,null,403);
        send(get("/api/identity/review/1"),student,null,403);
        send(post("/api/identity/pass"),teacher,null,403);
        send(post("/api/identity/verify"),student,Map.of("token","dummy"),403);
    }
}
