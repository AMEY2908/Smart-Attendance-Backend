package com.smartattendance.backend.service;

import com.smartattendance.backend.config.RateLimiter;
import com.smartattendance.backend.dto.GenerateQrRequest;
import com.smartattendance.backend.dto.GenerateQrResponse;
import com.smartattendance.backend.dto.ScanQrRequest;
import com.smartattendance.backend.dto.ScanQrResponse;
import com.smartattendance.backend.exception.DuplicateAttendanceException;
import com.smartattendance.backend.exception.ResourceNotFoundException;
import com.smartattendance.backend.exception.UnauthorizedException;
import com.smartattendance.backend.model.*;
import com.smartattendance.backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class QrService {

    private final QrSessionRepository qrSessionRepository;
    private final CourseRepository courseRepository;
    private final UserRepository userRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final NotificationService notificationService;
    private final AttendanceService attendanceService;
    private final RateLimiter rateLimiter;

    @Value("${app.qr.validity-seconds:60}")
    private long validitySeconds;

    public GenerateQrResponse generate(GenerateQrRequest request) {
        Course course = courseRepository.findById(request.getCourseId())
                .orElseThrow(() -> new ResourceNotFoundException("Course not found"));

        User teacher = userRepository.findById(request.getTeacherId())
                .orElseThrow(() -> new ResourceNotFoundException("Teacher not found"));

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusSeconds(validitySeconds);

        String token = UUID.randomUUID().toString().replace("-", "")
                + ":" + course.getId()
                + ":" + now.toEpochSecond(ZoneOffset.UTC);

        QrSession session = QrSession.builder()
                .token(token)
                .course(course)
                .teacher(teacher)
                .createdAt(now)
                .expiresAt(expiresAt)
                .active(true)
                .build();

        qrSessionRepository.save(session);

        return GenerateQrResponse.builder()
                .token(token)
                .expiresInSeconds(validitySeconds)
                .expiresAt(expiresAt.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))
                .build();
    }

    public ScanQrResponse scan(ScanQrRequest request) {
        // Rate limit per student
        String rateLimitKey = "scan:" + request.getStudentId();
        if (!rateLimiter.tryConsume(rateLimitKey)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many scan attempts. Please wait a moment.");
        }

        QrSession session = qrSessionRepository.findByToken(request.getToken())
                .orElseThrow(() -> new UnauthorizedException("Invalid QR code"));

        if (!session.isActive() || session.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new UnauthorizedException("This QR code has expired");
        }

        User student = userRepository.findById(request.getStudentId())
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));

        Course course = session.getCourse();

        boolean alreadyMarked = attendanceRecordRepository.existsByStudentIdAndCourseIdAndMarkedAtBetween(
                student.getId(), course.getId(), session.getCreatedAt(), session.getExpiresAt());

        if (alreadyMarked) {
            throw new DuplicateAttendanceException(
                    "Attendance already marked for this session in " + course.getName());
        }

        LocalDateTime now = LocalDateTime.now();

        AttendanceRecord record = AttendanceRecord.builder()
                .student(student)
                .course(course)
                .status(AttendanceStatus.PRESENT)
                .markedAt(now)
                .latitude(request.getLatitude())
                .longitude(request.getLongitude())
                .build();

        attendanceRecordRepository.save(record);

        notificationService.notifyAttendanceMarked(student, course);
        attendanceService.checkAndNotifyLowAttendance(student, course);

        return ScanQrResponse.builder()
                .success(true)
                .message("Attendance marked successfully")
                .courseName(course.getName())
                .status(AttendanceStatus.PRESENT.name())
                .markedAt(now.format(DateTimeFormatter.ofPattern("hh:mm a")))
                .build();
    }
}
