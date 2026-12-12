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
        return courseService.getAllCourses();
    }

    @GetMapping("/{id}")
    public CourseDto getCourse(@PathVariable Long id) {
        guard.course(id);
        return courseService.getCourse(id);
    }

    @GetMapping("/student/{studentId}")
    public List<CourseDto> getCoursesForStudent(@PathVariable Long studentId) {
        guard.self(studentId);
        return courseService.getCoursesForStudent(studentId);
    }

    @GetMapping("/teacher/{teacherId}")
    public List<CourseDto> getCoursesForTeacher(@PathVariable Long teacherId) {
        guard.self(teacherId);
        return courseService.getCoursesForTeacher(teacherId);
    }
}
