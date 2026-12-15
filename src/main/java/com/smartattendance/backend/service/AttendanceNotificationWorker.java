package com.smartattendance.backend.service;

import com.smartattendance.backend.repository.UserRepository;
import com.smartattendance.backend.repository.CourseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

@Service
@RequiredArgsConstructor
public class AttendanceNotificationWorker {
    private final UserRepository users;
    private final CourseRepository courses;
    private final NotificationService notifications;
    private final AttendanceService attendance;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void marked(AttendanceMarkedEvent event) {
        notifications.notifyAttendanceMarked(users.findById(event.studentId()).orElseThrow(),
                courses.findById(event.courseId()).orElseThrow());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void lowAttendance(AttendanceMarkedEvent event) {
        // Serialize warning checks for the same course across concurrent scans.
        var course = courses.lockById(event.courseId()).orElseThrow();
        attendance.checkAndNotifyLowAttendance(users.findById(event.studentId()).orElseThrow(), course);
    }
}
