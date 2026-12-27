package com.smartattendance.backend.config;

import com.smartattendance.backend.model.*;
import com.smartattendance.backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@org.springframework.context.annotation.Profile("dev & !prod")
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true")
@Component
@org.springframework.core.annotation.Order(1) // Needs an empty users table, so it runs before FirstAdmin.
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final CourseRepository courseRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final NotificationRepository notificationRepository;
    private final PasswordEncoder passwordEncoder;

    @org.springframework.beans.factory.annotation.Value("${DEMO_TEACHER_PASSWORD}")
    private String teacherPassword;
    @org.springframework.beans.factory.annotation.Value("${DEMO_STUDENT_PASSWORD}")
    private String studentPassword;
    @org.springframework.beans.factory.annotation.Value("${DEMO_SECOND_STUDENT_PASSWORD}")
    private String secondStudentPassword;

    @Override
    @org.springframework.transaction.annotation.Transactional
    public void run(String... args) {
        if (userRepository.count() > 0) {
            return; // already seeded
        }

        var passwords = java.util.List.of(teacherPassword, studentPassword, secondStudentPassword);
        if (passwords.stream().distinct().count() != 3 || passwords.stream().anyMatch(
                p -> p.isBlank() || p.length() < 12 || p.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)) {
            throw new IllegalStateException("Use distinct development passwords of 12 or more characters, up to 72 bytes");
        }
        // ---- Users ----
        User teacher = userRepository.save(User.builder()
                .email("teacher@college.edu")
                .password(passwordEncoder.encode(teacherPassword))
                .name("Dr. Sarah Mitchell")
                .role(Role.TEACHER)
                .employeeId("EMP1001")
                .department("Computer Science")
                .phoneNumber("+1 555-0100")
                .build());

        User student = userRepository.save(User.builder()
                .email("student@college.edu")
                .password(passwordEncoder.encode(studentPassword))
                .name("John Doe")
                .role(Role.STUDENT)
                .rollNumber("CS2024001")
                .department("Computer Science")
                .semester(5)
                .phoneNumber("+1 555-0200")
                .build());

        User student2 = userRepository.save(User.builder()
                .email("jane@college.edu")
                .password(passwordEncoder.encode(secondStudentPassword))
                .name("Jane Smith")
                .role(Role.STUDENT)
                .rollNumber("CS2024002")
                .department("Computer Science")
                .semester(5)
                .phoneNumber("+1 555-0300")
                .build());

        // ---- Courses ----
        Course android = courseRepository.save(Course.builder()
                .code("CS401")
                .name("Android Development")
                .department("Computer Science")
                .credits(4)
                .teacher(teacher)
                .dayOfWeek("Monday")
                .startTime("09:00")
                .endTime("10:30")
                .roomNumber("A-201")
                .building("Tech Building")
                .roomLatitude(37.4220)
                .roomLongitude(-122.0840)
                .geofenceRadiusMeters(50)
                .build());

        Course dataStructures = courseRepository.save(Course.builder()
                .code("CS301")
                .name("Data Structures")
                .department("Computer Science")
                .credits(4)
                .teacher(teacher)
                .dayOfWeek("Tuesday")
                .startTime("10:30")
                .endTime("12:00")
                .roomNumber("B-105")
                .building("Main Building")
                .roomLatitude(37.4225)
                .roomLongitude(-122.0845)
                .geofenceRadiusMeters(50)
                .build());

        Course webDev = courseRepository.save(Course.builder()
                .code("CS402")
                .name("Web Development")
                .department("Computer Science")
                .credits(3)
                .teacher(teacher)
                .dayOfWeek("Wednesday")
                .startTime("14:00")
                .endTime("15:30")
                .roomNumber("A-310")
                .building("Tech Building")
                .roomLatitude(37.4222)
                .roomLongitude(-122.0838)
                .geofenceRadiusMeters(50)
                .build());

        // ---- Enrollments ----
        for (Course c : new Course[]{android, dataStructures, webDev}) {
            enrollmentRepository.save(Enrollment.builder().student(student).course(c).build());
            enrollmentRepository.save(Enrollment.builder().student(student2).course(c).build());
        }

        // ---- Welcome notification ----
        notificationRepository.save(Notification.builder()
                .user(student)
                .title("Welcome to Smart Attendance")
                .message("Tap a course to scan its QR code and mark your presence.")
                .type(NotificationType.GENERAL)
                .timestamp(LocalDateTime.now())
                .isRead(false)
                .build());
    }
}
