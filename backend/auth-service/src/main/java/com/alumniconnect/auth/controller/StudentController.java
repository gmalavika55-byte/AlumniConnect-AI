package com.alumniconnect.auth.controller;

import java.io.File;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import com.alumniconnect.auth.entity.LoginRequest;
import com.alumniconnect.auth.entity.PageResponse;
import com.alumniconnect.auth.entity.Student;
import com.alumniconnect.auth.entity.StudentDirectoryDTO;
import com.alumniconnect.auth.exception.ResourceNotFoundException;
import com.alumniconnect.auth.service.StoredResumeService;
import com.alumniconnect.auth.service.StudentService;

@RestController
@RequestMapping("/student")
public class StudentController {

    @Autowired
    private StudentService studentService;

    @Autowired
    private StoredResumeService storedResumeService;

    private static File getUploadDir() {
        File dir = new File(System.getProperty("user.dir"), "uploads/resumes");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    @PostMapping("/add")
    public Student addStudent(@RequestBody Student student) {
        return studentService.addStudent(student);
    }

    @PutMapping("/update")
    public Student updateStudent(
            @RequestBody Student student,
            @RequestHeader(value = "X-User-Id", required = false) String authenticatedUserId,
            @RequestHeader(value = "X-User-Role", required = false) String authenticatedUserRole) {
        if (authenticatedUserId != null && "STUDENT".equalsIgnoreCase(authenticatedUserRole)) {
            Integer authId = Integer.parseInt(authenticatedUserId);
            if (!authId.equals(student.getStudentId())) {
                throw new SecurityException("Unauthorized: Cannot modify other student's profile.");
            }
        }
        return studentService.updateStudent(student);
    }

    @PostMapping(value = "/{id}/resume/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadResume(
            @PathVariable Integer id,
            @RequestParam("file") MultipartFile file,
            @RequestHeader(value = "X-User-Id", required = false) String authenticatedUserId,
            @RequestHeader(value = "X-User-Role", required = false) String authenticatedUserRole) {

        if ("STUDENT".equalsIgnoreCase(authenticatedUserRole != null ? authenticatedUserRole.trim() : "")) {
            if (authenticatedUserId == null || !authenticatedUserId.trim().equals(String.valueOf(id))) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Unauthorized: Cannot modify other student resume.");
            }
        }

        try {
            Student updated = storedResumeService.saveStudentResume(id, file);
            return ResponseEntity.ok(updated);
        } catch (ResourceNotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Student not found with ID: " + id);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Failed to upload resume file: " + e.getMessage());
        }
    }

    @GetMapping({"/resume/download/{id}", "/{id}/resume"})
    public ResponseEntity<?> downloadResume(
            @PathVariable Integer id,
            @RequestParam(value = "file", required = false) String fileName,
            @RequestHeader(value = "X-User-Id", required = false) String authenticatedUserId,
            @RequestHeader(value = "X-User-Role", required = false) String authenticatedUserRole) {
        if ("STUDENT".equalsIgnoreCase(authenticatedUserRole != null ? authenticatedUserRole.trim() : "")) {
            if (authenticatedUserId == null || !authenticatedUserId.trim().equals(String.valueOf(id))) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Unauthorized: Cannot access other student's resume.");
            }
        }
        Student student;
        try {
            student = studentService.getStudentById(id);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Student not found with ID: " + id);
        }

        return storedResumeService.buildResumeDownloadResponse(
                "STUDENT",
                id,
                student.getResumeUrl(),
                student.getResumeName(),
                fileName,
                getUploadDir(),
                "student_" + id + "_");
    }

    @DeleteMapping("/delete/{id}")
    public String deleteStudent(@PathVariable Integer id) {
        studentService.deleteStudent(id);
        return "Student deleted successfully";
    }

    @GetMapping("/get/{id}")
    public Student getStudentById(
            @PathVariable Integer id,
            @RequestHeader(value = "X-User-Id", required = false) String authenticatedUserId,
            @RequestHeader(value = "X-User-Role", required = false) String authenticatedUserRole) {
        if (authenticatedUserId != null && "STUDENT".equalsIgnoreCase(authenticatedUserRole)) {
            Integer authId = Integer.parseInt(authenticatedUserId);
            if (!authId.equals(id)) {
                throw new SecurityException("Unauthorized: Cannot access other student's profile.");
            }
        }
        return studentService.getStudentById(id);
    }

    @GetMapping("/getall")
    public List<Student> getAllStudents() {
        return studentService.getAllStudents();
    }

    @GetMapping("/directory")
    public ResponseEntity<PageResponse<StudentDirectoryDTO>> searchStudentDirectory(
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestHeader(value = "X-User-Role", required = false) String authenticatedUserRole) {
        if (authenticatedUserRole != null && !authenticatedUserRole.trim().isEmpty()) {
            String role = authenticatedUserRole.trim().toUpperCase();
            if (!"ALUMNI".equals(role) && !"ADMIN".equals(role)) {
                throw new SecurityException("Unauthorized: Access denied for student directory.");
            }
        }
        return ResponseEntity.ok(studentService.searchStudentDirectory(search, page, size));
    }

    @PostMapping("/login")
    public Student login(@RequestBody LoginRequest loginRequest) {
        return studentService.login(
                loginRequest.getEmail(),
                loginRequest.getPassword());
    }
}
