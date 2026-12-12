package com.smartattendance.backend.security;
import com.smartattendance.backend.model.*;
import com.smartattendance.backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.access.AccessDeniedException;
@Component
@RequiredArgsConstructor
public class AccessGuard {
 private final UserRepository users;
 private final CourseRepository courses;
 private final EnrollmentRepository enrollments;
 public User current() { var a=SecurityContextHolder.getContext().getAuthentication(); if(a==null) throw new AccessDeniedException("Login required"); return users.findByEmail(a.getName()).orElseThrow(()->new AccessDeniedException("Unknown user")); }
 public void self(Long id) { if(!current().getId().equals(id)) throw new AccessDeniedException("Access denied"); }
 public void teacherCourse(Long id) { var u=current(); var c=courses.findById(id).orElseThrow(()->new AccessDeniedException("Access denied")); if(u.getRole()!=Role.TEACHER || c.getTeacher()==null || !c.getTeacher().getId().equals(u.getId())) throw new AccessDeniedException("Access denied"); }
 public void course(Long id) { var u=current(); if(u.getRole()==Role.TEACHER) teacherCourse(id); else if(u.getRole()!=Role.STUDENT || !enrollments.existsByStudentIdAndCourseId(u.getId(),id)) throw new AccessDeniedException("Access denied"); }
}
