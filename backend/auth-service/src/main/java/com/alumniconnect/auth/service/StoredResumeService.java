package com.alumniconnect.auth.service;

import com.alumniconnect.auth.entity.Alumni;
import com.alumniconnect.auth.entity.Student;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;

public interface StoredResumeService {

    long MAX_RESUME_SIZE_BYTES = 5L * 1024L * 1024L;

    Student saveStudentResume(Integer studentId, MultipartFile file);

    Alumni saveAlumniResume(Integer alumniId, MultipartFile file);

    ResponseEntity<?> buildResumeDownloadResponse(
            String ownerType,
            Integer ownerId,
            String recordedResumeUrl,
            String recordedResumeName,
            String requestedFileName,
            File legacyUploadDir,
            String legacyFilePrefix);

    void deleteStoredResume(String ownerType, Integer ownerId);
}
