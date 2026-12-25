package com.alumniconnect.auth.service;

import java.util.List;
import com.alumniconnect.auth.entity.PageResponse;
import com.alumniconnect.auth.entity.Student;
import com.alumniconnect.auth.entity.StudentDirectoryDTO;

public interface StudentService {
    Student addStudent(Student student);
    Student updateStudent(Student student);
    void deleteStudent(Integer studentId);
    Student getStudentById(Integer studentId);
    List<Student> getAllStudents();
    PageResponse<StudentDirectoryDTO> searchStudentDirectory(String search, int page, int size);
    Student getStudentByEmail(String email);
    Student login(String email, String password);
}
