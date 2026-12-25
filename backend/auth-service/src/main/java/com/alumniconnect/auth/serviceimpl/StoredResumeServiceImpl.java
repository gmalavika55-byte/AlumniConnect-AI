package com.alumniconnect.auth.serviceimpl;

import com.alumniconnect.auth.entity.Alumni;
import com.alumniconnect.auth.entity.StoredResume;
import com.alumniconnect.auth.entity.Student;
import com.alumniconnect.auth.repository.StoredResumeRepository;
import com.alumniconnect.auth.service.AlumniService;
import com.alumniconnect.auth.service.StoredResumeService;
import com.alumniconnect.auth.service.StudentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
public class StoredResumeServiceImpl implements StoredResumeService {

    public static final String OWNER_STUDENT = "STUDENT";
    public static final String OWNER_ALUMNI = "ALUMNI";

    @Autowired
    private StoredResumeRepository storedResumeRepository;

    @Autowired
    private StudentService studentService;

    @Autowired
    private AlumniService alumniService;

    private record ValidatedResumeUpload(
            String displayName,
            String storedFileName,
            String contentType,
            byte[] bytes) {
    }

    @Override
    @Transactional
    public Student saveStudentResume(Integer studentId, MultipartFile file) {
        Student student = studentService.getStudentById(studentId);
        ValidatedResumeUpload validated = validateAndRead(file, "student", studentId, "Student_Resume");

        upsertStoredResume(OWNER_STUDENT, studentId, validated);

        student.setResumeName(validated.displayName());
        student.setResumeUrl("/student/resume/download/" + studentId + "?file=" + validated.storedFileName());
        return studentService.updateStudent(student);
    }

    @Override
    @Transactional
    public Alumni saveAlumniResume(Integer alumniId, MultipartFile file) {
        Alumni alumni = alumniService.getAlumniById(alumniId);
        ValidatedResumeUpload validated = validateAndRead(file, "alumni", alumniId, "Alumni_Resume");

        upsertStoredResume(OWNER_ALUMNI, alumniId, validated);

        alumni.setResumeName(validated.displayName());
        alumni.setResumeUrl("/alumni/resume/download/" + alumniId + "?file=" + validated.storedFileName());
        return alumniService.updateAlumni(alumni);
    }

    @Override
    @Transactional(readOnly = true)
    public ResponseEntity<?> buildResumeDownloadResponse(
            String ownerType,
            Integer ownerId,
            String recordedResumeUrl,
            String recordedResumeName,
            String requestedFileName,
            File legacyUploadDir,
            String legacyFilePrefix) {

        if (recordedResumeUrl == null || recordedResumeUrl.trim().isEmpty()) {
            String ownerLabel = OWNER_ALUMNI.equalsIgnoreCase(ownerType) ? "alumni" : "student";
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("No resume recorded for " + ownerLabel + ".");
        }

        String trimmedUrl = recordedResumeUrl.trim();
        if (trimmedUrl.startsWith("http://") || trimmedUrl.startsWith("https://")) {
            return ResponseEntity.status(HttpStatus.FOUND)
                    .header(HttpHeaders.LOCATION, trimmedUrl)
                    .build();
        }

        // 1. Prefer persistent TiDB storage
        Optional<StoredResume> storedOpt = storedResumeRepository.findByOwnerTypeAndOwnerId(
                ownerType.toUpperCase(), ownerId);
        if (storedOpt.isPresent()) {
            StoredResume stored = storedOpt.get();
            byte[] bytes = stored.getFileData();
            if (bytes != null && bytes.length > 0) {
                String fallbackName = stored.getFileName();
                String displayName = resolveDisplayFilename(recordedResumeName, fallbackName);
                String mimeType = resolveMimeType(displayName, stored.getContentType());
                String disposition = resolveDisposition(displayName, mimeType);

                return ResponseEntity.ok()
                        .header(HttpHeaders.CONTENT_DISPOSITION, disposition + "; filename=\"" + sanitizeHeaderFilename(displayName) + "\"")
                        .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "Content-Disposition, Content-Type")
                        .contentType(MediaType.parseMediaType(mimeType))
                        .contentLength(bytes.length)
                        .body(new ByteArrayResource(bytes));
            }
        }

        // 2. Fallback to legacy local disk upload directory if present
        String targetFileName = requestedFileName;
        if ((targetFileName == null || targetFileName.trim().isEmpty()) && trimmedUrl.contains("file=")) {
            targetFileName = trimmedUrl.substring(trimmedUrl.indexOf("file=") + 5);
        }

        File fileToServe = null;
        if (targetFileName != null && !targetFileName.trim().isEmpty() && legacyUploadDir != null) {
            String safeFileName = new File(targetFileName).getName();
            fileToServe = new File(legacyUploadDir, safeFileName);
        }

        if ((fileToServe == null || !fileToServe.exists()) && legacyUploadDir != null
                && legacyUploadDir.exists() && legacyUploadDir.isDirectory()) {
            File[] matches = legacyUploadDir.listFiles((d, name) -> name.startsWith(legacyFilePrefix));
            if (matches != null && matches.length > 0) {
                fileToServe = matches[matches.length - 1];
            }
        }

        if (fileToServe == null || !fileToServe.exists()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Resume file not found on disk.");
        }

        try {
            String probed = Files.probeContentType(fileToServe.toPath());
            String displayName = resolveDisplayFilename(recordedResumeName, fileToServe.getName());
            String mimeType = resolveMimeType(fileToServe.getName(), probed);
            String disposition = resolveDisposition(fileToServe.getName(), mimeType);

            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, disposition + "; filename=\"" + sanitizeHeaderFilename(displayName) + "\"")
                    .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "Content-Disposition, Content-Type")
                    .contentType(MediaType.parseMediaType(mimeType))
                    .contentLength(fileToServe.length())
                    .body(new FileSystemResource(fileToServe));
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Failed to read file.");
        }
    }

    @Override
    @Transactional
    public void deleteStoredResume(String ownerType, Integer ownerId) {
        if (ownerType == null || ownerId == null) {
            return;
        }
        storedResumeRepository.deleteByOwnerTypeAndOwnerId(ownerType.toUpperCase(), ownerId);
    }

    private void upsertStoredResume(String ownerType, Integer ownerId, ValidatedResumeUpload validated) {
        StoredResume record = storedResumeRepository
                .findByOwnerTypeAndOwnerId(ownerType, ownerId)
                .orElseGet(StoredResume::new);
        record.setOwnerType(ownerType);
        record.setOwnerId(ownerId);
        record.setFileName(validated.displayName());
        record.setContentType(validated.contentType());
        record.setFileSize((long) validated.bytes().length);
        record.setFileData(validated.bytes());
        record.setUpdatedAt(LocalDateTime.now());
        storedResumeRepository.save(record);
    }

    private ValidatedResumeUpload validateAndRead(
            MultipartFile file,
            String filePrefix,
            Integer ownerId,
            String defaultBaseName) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Please select a file to upload.");
        }
        if (file.getSize() > MAX_RESUME_SIZE_BYTES) {
            throw new IllegalArgumentException("File size exceeds maximum limit of 5 MB.");
        }

        String originalFilename = file.getOriginalFilename();
        String ext = (originalFilename != null && originalFilename.contains("."))
                ? originalFilename.substring(originalFilename.lastIndexOf(".")).toLowerCase()
                : "";
        String rawContentType = file.getContentType() != null ? file.getContentType().toLowerCase() : "";

        boolean isPdf = ".pdf".equals(ext) || rawContentType.contains("pdf");
        boolean isDoc = ".doc".equals(ext) || rawContentType.contains("msword");
        boolean isDocx = ".docx".equals(ext)
                || rawContentType.contains("wordprocessingml")
                || rawContentType.contains("officedocument");

        if (!isPdf && !isDoc && !isDocx) {
            throw new IllegalArgumentException("Invalid file format. Only PDF, DOC, and DOCX files are allowed.");
        }

        if (ext.isEmpty()) {
            if (isPdf) ext = ".pdf";
            else if (isDoc) ext = ".doc";
            else ext = ".docx";
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read uploaded resume file.", e);
        }

        if (bytes.length == 0) {
            throw new IllegalArgumentException("Please select a file to upload.");
        }
        if (bytes.length > MAX_RESUME_SIZE_BYTES) {
            throw new IllegalArgumentException("File size exceeds maximum limit of 5 MB.");
        }

        String displayName = (originalFilename != null
                && !originalFilename.trim().isEmpty()
                && !"blob".equalsIgnoreCase(originalFilename.trim()))
                ? new File(originalFilename.trim()).getName()
                : (defaultBaseName + ext);

        String storedFileName = filePrefix + "_" + ownerId + "_" + System.currentTimeMillis() + ext;
        String mimeType = resolveMimeType(displayName, rawContentType);
        return new ValidatedResumeUpload(displayName, storedFileName, mimeType, bytes);
    }

    private String resolveDisplayFilename(String recordedName, String fallbackName) {
        if (recordedName != null && !recordedName.trim().isEmpty()) {
            return recordedName.trim();
        }
        return fallbackName != null ? fallbackName : "resume";
    }

    private String resolveMimeType(String filename, String fallbackMime) {
        String lower = filename != null ? filename.toLowerCase() : "";
        if (lower.endsWith(".pdf")) {
            return "application/pdf";
        }
        if (lower.endsWith(".doc")) {
            return "application/msword";
        }
        if (lower.endsWith(".docx")) {
            return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        }
        if (fallbackMime != null && !fallbackMime.isBlank() && fallbackMime.contains("/")) {
            return fallbackMime;
        }
        return "application/octet-stream";
    }

    private String resolveDisposition(String filename, String mimeType) {
        String lower = filename != null ? filename.toLowerCase() : "";
        String mimeLower = mimeType != null ? mimeType.toLowerCase() : "";
        if (lower.endsWith(".pdf") || mimeLower.contains("pdf")) {
            return "inline";
        }
        return "attachment";
    }

    private String sanitizeHeaderFilename(String name) {
        return name.replace("\"", "").replace("\r", "").replace("\n", "");
    }
}
