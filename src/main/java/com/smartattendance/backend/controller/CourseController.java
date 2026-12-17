package com.smartattendance.backend.controller;

import com.smartattendance.backend.dto.CourseDto;
import com.smartattendance.backend.service.CourseService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/courses")
@RequiredArgsConstructor
public class CourseController {

    private final com.smartattendance.backend.security.AccessGuard guard;
    private final CourseService courseService;

    @GetMapping
    public List<CourseDto> getAllCourses() {
        var user = guard.current();
        return switch (user.getRole()) {
            case STUDENT -> courseService.getCoursesForStudent(user.getId());
            case TEACHER -> courseService.getCoursesForTeacher(user.getId());
            default -> throw new org.springframework.security.access.AccessDeniedException("Access denied");
        };
    }

    @GetMapping("/{id}")
    public CourseDto getCourse(@PathVariable Long id) {
        guard.course(id);
        return courseService.getCourse(id);
    }

    @org.springframework.security.access.prepost.PreAuthorize("hasRole('STUDENT')")
    @GetMapping("/student/{studentId}")
    public List<CourseDto> getCoursesForStudent(@PathVariable Long studentId) {
        guard.self(studentId);
        return courseService.getCoursesForStudent(studentId);
    }

    @org.springframework.security.access.prepost.PreAuthorize("hasRole('TEACHER')")
    @GetMapping("/teacher/{teacherId}")
    public List<CourseDto> getCoursesForTeacher(@PathVariable Long teacherId) {
        guard.self(teacherId);
        return courseService.getCoursesForTeacher(teacherId);
    }
}
