package com.alumniconnect.auth.controller;

import java.io.File;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import com.alumniconnect.auth.entity.Alumni;
import com.alumniconnect.auth.entity.LoginRequest;
import com.alumniconnect.auth.exception.ResourceNotFoundException;
import com.alumniconnect.auth.service.AlumniService;
import com.alumniconnect.auth.service.StoredResumeService;

@RestController
@RequestMapping("/alumni")
public class AlumniController {

    @Autowired
    private AlumniService alumniService;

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
    public Alumni addAlumni(@RequestBody Alumni alumni) {
        return alumniService.addAlumni(alumni);
    }

    @PutMapping("/update")
    public Alumni updateAlumni(
            @RequestBody Alumni alumni,
            @RequestHeader(value = "X-User-Id", required = false) String authenticatedUserId,
            @RequestHeader(value = "X-User-Role", required = false) String authenticatedUserRole) {
        if (authenticatedUserId != null && "ALUMNI".equalsIgnoreCase(authenticatedUserRole)) {
            Integer authId = Integer.parseInt(authenticatedUserId);
            if (!authId.equals(alumni.getAlumniId())) {
                throw new SecurityException("Unauthorized: Cannot modify other alumni profile.");
            }
        }
        return alumniService.updateAlumni(alumni);
    }

    @PostMapping(value = "/{id}/resume/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadResume(
            @PathVariable Integer id,
            @RequestParam("file") MultipartFile file,
            @RequestHeader(value = "X-User-Id", required = false) String authenticatedUserId,
            @RequestHeader(value = "X-User-Role", required = false) String authenticatedUserRole) {

        if ("ALUMNI".equalsIgnoreCase(authenticatedUserRole != null ? authenticatedUserRole.trim() : "")) {
            if (authenticatedUserId == null || !authenticatedUserId.trim().equals(String.valueOf(id))) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Unauthorized: Cannot modify other alumni resume.");
            }
        }

        try {
            Alumni updated = storedResumeService.saveAlumniResume(id, file);
            return ResponseEntity.ok(updated);
        } catch (ResourceNotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Alumni not found with ID: " + id);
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
        String role = authenticatedUserRole != null ? authenticatedUserRole.trim().toUpperCase() : "";
        if ("ADMIN".equals(role)) {
            // Admin may download any alumni resume
        } else if ("ALUMNI".equals(role)) {
            if (authenticatedUserId == null || !authenticatedUserId.trim().equals(String.valueOf(id))) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body("Unauthorized: Cannot access another alumni's resume.");
            }
        } else {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body("Unauthorized: Insufficient role to access alumni resume.");
        }

        Alumni alumni;
        try {
            alumni = alumniService.getAlumniById(id);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Alumni not found with ID: " + id);
        }

        return storedResumeService.buildResumeDownloadResponse(
                "ALUMNI",
                id,
                alumni.getResumeUrl(),
                alumni.getResumeName(),
                fileName,
                getUploadDir(),
                "alumni_" + id + "_");
    }

    @DeleteMapping("/delete/{id}")
    public String deleteAlumni(@PathVariable Integer id) {
        alumniService.deleteAlumni(id);
        return "Alumni deleted successfully";
    }

    @GetMapping("/get/{id}")
    public Alumni getAlumniById(@PathVariable Integer id) {
        return alumniService.getAlumniById(id);
    }

    @GetMapping("/getall")
    public List<Alumni> getAllAlumni() {
        return alumniService.getAllAlumni();
    }

    @GetMapping("/paged")
    public ResponseEntity<com.alumniconnect.auth.entity.PageResponse<com.alumniconnect.auth.entity.AlumniPagedDTO>> getAlumniPaged(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String skill,
            @RequestParam(required = false) String availableForMentorship) {
        com.alumniconnect.auth.entity.PageResponse<com.alumniconnect.auth.entity.AlumniPagedDTO> pagedResult = alumniService.getAlumniPaged(
                page, size, search, department, company, skill, availableForMentorship);
        return ResponseEntity.ok(pagedResult);
    }

    @PostMapping("/login")
    public Alumni login(@RequestBody LoginRequest loginRequest) {
        return alumniService.login(
                loginRequest.getEmail(),
                loginRequest.getPassword());
    }
}
