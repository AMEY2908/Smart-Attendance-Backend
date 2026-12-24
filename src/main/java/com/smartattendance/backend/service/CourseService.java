package com.smartattendance.backend.service;

import com.smartattendance.backend.dto.CourseDto;
import com.smartattendance.backend.model.Course;
import com.smartattendance.backend.model.Enrollment;
import com.smartattendance.backend.repository.CourseRepository;
import com.smartattendance.backend.repository.EnrollmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CourseService {

    private final CourseRepository courseRepository;
    private final EnrollmentRepository enrollmentRepository;

    public List<CourseDto> getAllCourses() {
        return courseRepository.findAll().stream()
                 .filter(course -> !course.isArchived())
                .map(CourseDto::fromEntity)
                .toList();
    }

    public List<CourseDto> getCoursesForStudent(Long studentId) {
        return enrollmentRepository.findByStudentId(studentId).stream()
                .map(Enrollment::getCourse)
                 .filter(course -> !course.isArchived())
                .map(CourseDto::fromEntity)
                .toList();
    }

    public List<CourseDto> getCoursesForTeacher(Long teacherId) {
        return courseRepository.findByTeacherId(teacherId).stream()
                 .filter(course -> !course.isArchived())
                .map(CourseDto::fromEntity)
                .toList();
    }

    public CourseDto getCourse(Long id) {
        Course course = courseRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Course not found"));
        return CourseDto.fromEntity(course);
    }
}
