package com.smartattendance.backend.service;

import com.smartattendance.backend.config.RateLimiter;
import com.smartattendance.backend.dto.GenerateQrRequest;
import com.smartattendance.backend.dto.GenerateQrResponse;
import com.smartattendance.backend.dto.ScanQrRequest;
import com.smartattendance.backend.dto.ScanQrResponse;
import com.smartattendance.backend.exception.DuplicateAttendanceException;
import com.smartattendance.backend.exception.ResourceNotFoundException;
import com.smartattendance.backend.model.*;
import com.smartattendance.backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.security.SecureRandom;
import java.time.format.DateTimeFormatter;
import java.util.Base64;

@Service
@RequiredArgsConstructor
public class QrService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private void checkFix(Double accuracy, Long time) {
        long now = System.currentTimeMillis();
        if (accuracy == null || !Double.isFinite(accuracy) || accuracy <= 0 || accuracy > 50
                || time == null || time < now - 60000 || time > now + 10000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a recent precise location and check device time");
        }
    }

    private final QrSessionRepository qrSessionRepository;
    private final CourseRepository courseRepository;
    private final UserRepository userRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final RateLimiter rateLimiter;
    private final com.smartattendance.backend.security.AccessGuard guard;
    private final EnrollmentRepository enrollments;

    private final LectureSessionRepository lectures;
    private final LectureSessionService lectureService;

    @Value("${app.qr.validity-seconds:60}")
    private long validitySeconds;

    @Value("${app.qr.geofence-radius-meters:100}")
    private int geofenceRadiusMeters;

    @org.springframework.transaction.annotation.Transactional
    public GenerateQrResponse generate(GenerateQrRequest request) {
        guard.self(request.getTeacherId());
        guard.teacherCourse(request.getCourseId());
        rateLimiter.check("generate:" + request.getTeacherId(), 10);
        checkFix(request.getAccuracyMeters(), request.getCapturedAtMs());
        if (!validLocation(request.getLatitude(), request.getLongitude())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid teacher GPS location required");
        if (geofenceRadiusMeters <= 0 || validitySeconds <= 0 || validitySeconds > 900) throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Invalid session configuration");
        Course course = courseRepository.lockById(request.getCourseId())
                .orElseThrow(() -> new ResourceNotFoundException("Course not found"));

        if(course.isArchived()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Course archived");
        User teacher = userRepository.findById(request.getTeacherId())
                .orElseThrow(() -> new ResourceNotFoundException("Teacher not found"));

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusSeconds(validitySeconds);

        var previous = lectures.findFirstByCourseIdAndClosedAtIsNull(course.getId());
        if (previous.isPresent()) {
            if (previous.get().getClosesAt().isAfter(now)) throw new ResponseStatusException(HttpStatus.CONFLICT,"Attendance window already open");
            lectureService.close(previous.get().getId());
        }
        LectureSession lecture = lectures.save(LectureSession.builder().course(course).openedAt(now).closesAt(expiresAt).build());
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(random);

        QrSession session = QrSession.builder()
                .token(token)
                .lectureSession(lecture)
                .course(course)
                .teacher(teacher)
                .createdAt(now)
                .expiresAt(expiresAt)
                .active(true)
                .centerLatitude(request.getLatitude())
                .centerLongitude(request.getLongitude())
                .radiusMeters(geofenceRadiusMeters)
                .build();

        qrSessionRepository.save(session);

        return frame(session,now);
    }

    // A fresh random secret stays on the server. Only the current 20 s frame is accepted.
    private GenerateQrResponse frame(QrSession s, LocalDateTime now) {
        long age = java.time.Duration.between(s.getCreatedAt(),now).toMillis();
        long left = java.time.Duration.between(now,s.getExpiresAt()).toMillis();
        if (age<0 || left<=0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Expired QR");
        try {
            var mac=javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(Base64.getUrlDecoder().decode(s.getToken()),"HmacSHA256"));
            var data=java.nio.ByteBuffer.allocate(16).putLong(s.getLectureSession().getId()).putLong(age/20000).array();
            String text=s.getId()+"."+Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(data));
            return GenerateQrResponse.builder().token(text).rotatesInMs(Math.min(left,20000-age%20000))
                .expiresInSeconds((left+999)/1000).expiresAt(s.getExpiresAt().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)).build();
        } catch(java.security.GeneralSecurityException e) {throw new IllegalStateException(e);}
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.Optional<GenerateQrResponse> active(Long courseId) {
        guard.teacherCourse(courseId);
        LocalDateTime now = LocalDateTime.now();
        return qrSessionRepository.findFirstByCourseIdAndActiveTrueOrderByCreatedAtDesc(courseId)
            .filter(s -> s.getLectureSession() != null && s.getLectureSession().getClosedAt() == null
                && s.getLectureSession().getClosesAt().isAfter(now) && s.getExpiresAt().isAfter(now)
                && validLocation(s.getCenterLatitude(), s.getCenterLongitude()) && s.getRadiusMeters() != null && s.getRadiusMeters() > 0)
            .map(s -> frame(s,now));
    }

    private boolean validLocation(Double lat, Double lon) { return lat != null && lon != null && Double.isFinite(lat) && Double.isFinite(lon) && Math.abs(lat)<=90 && Math.abs(lon)<=180; }

    @org.springframework.transaction.annotation.Transactional
    public ScanQrResponse scan(ScanQrRequest request) {
        guard.self(request.getStudentId());
        rateLimiter.check("scan:" + request.getStudentId(), 10);
        checkFix(request.getAccuracyMeters(), request.getCapturedAtMs());

        String text=request.getToken();
        int split=text.indexOf('.');
        long key;
        try { key=Long.parseLong(text.substring(0,split)); }
        catch (IllegalArgumentException | IndexOutOfBoundsException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid QR");
        }
        QrSession session = qrSessionRepository.findById(key)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid QR code"));

        if (session.getLectureSession() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Legacy QR expired; generate a new QR");
        LectureSession lecture = lectures.lockById(session.getLectureSession().getId()).orElseThrow();
        if (lecture.getClosedAt()!=null || !lecture.getClosesAt().isAfter(LocalDateTime.now())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lecture closed");
        if (!java.security.MessageDigest.isEqual(text.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                frame(session,LocalDateTime.now()).getToken().getBytes(java.nio.charset.StandardCharsets.UTF_8)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Code changed. Scan the current QR.");
        if (!session.isActive() || !session.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This QR code has expired");
        }

        User student = userRepository.findById(request.getStudentId())
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));

        Course course = session.getCourse();
        if (!course.getId().equals(request.getCourseId())
                || !course.getId().equals(lecture.getCourse().getId())
                || course.getTeacher() == null || !course.getTeacher().getId().equals(session.getTeacher().getId())) {
            throw new org.springframework.security.access.AccessDeniedException("Course mismatch");
        }
        if (!enrollments.existsByStudentIdAndCourseId(student.getId(), course.getId())) throw new org.springframework.security.access.AccessDeniedException("Not enrolled");
        if (!validLocation(session.getCenterLatitude(), session.getCenterLongitude()) || session.getRadiusMeters() == null || session.getRadiusMeters() <= 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Old QR session: ask teacher to end it and generate a new QR");
        if (!validLocation(request.getLatitude(), request.getLongitude())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid GPS location required");
        double dLat = Math.toRadians(request.getLatitude() - session.getCenterLatitude());
        double dLon = Math.toRadians(request.getLongitude() - session.getCenterLongitude());
        double a = Math.pow(Math.sin(dLat/2),2) + Math.cos(Math.toRadians(session.getCenterLatitude())) * Math.cos(Math.toRadians(request.getLatitude())) * Math.pow(Math.sin(dLon/2),2);
        double distance = 6371000 * 2 * Math.asin(Math.sqrt(Math.min(1,a)));
        if (distance > session.getRadiusMeters()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Outside attendance area. Move closer to the teacher and retry.");

        boolean alreadyMarked = attendanceRecordRepository.existsByStudentIdAndLectureSessionId(student.getId(), lecture.getId());

        if (alreadyMarked) {
            throw new DuplicateAttendanceException(
                    "Attendance already marked for this session in " + course.getName());
        }

        LocalDateTime now = LocalDateTime.now();

        AttendanceRecord record = AttendanceRecord.builder()
                .student(student)
                .lectureSession(lecture)
                .course(course)
                .status(AttendanceStatus.PRESENT)
                .markedAt(now)
                .latitude(request.getLatitude())
                .longitude(request.getLongitude())
                .build();

        attendanceRecordRepository.save(record);

        events.publishEvent(new AttendanceMarkedEvent(student.getId(), course.getId()));

        return ScanQrResponse.builder()
                .success(true)
                .message("Attendance marked successfully")
                .courseName(course.getName())
                .status(AttendanceStatus.PRESENT.name())
                .markedAt(now.format(DateTimeFormatter.ofPattern("hh:mm a")))
                .build();
    }
}
