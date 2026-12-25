package com.alumniconnect.auth;

import com.alumniconnect.auth.config.GatewayAuthFilter;
import com.alumniconnect.auth.config.StoredResumeSchemaInitializer;
import com.alumniconnect.auth.controller.AlumniController;
import com.alumniconnect.auth.controller.StudentController;
import com.alumniconnect.auth.entity.Alumni;
import com.alumniconnect.auth.entity.StoredResume;
import com.alumniconnect.auth.entity.Student;
import com.alumniconnect.auth.repository.AdminRepository;
import com.alumniconnect.auth.repository.AlumniRepository;
import com.alumniconnect.auth.repository.NotificationRepository;
import com.alumniconnect.auth.repository.StoredResumeRepository;
import com.alumniconnect.auth.repository.StudentRepository;
import com.alumniconnect.auth.service.AlumniService;
import com.alumniconnect.auth.service.StoredResumeService;
import com.alumniconnect.auth.service.StudentService;
import com.alumniconnect.auth.serviceimpl.AlumniServiceImpl;
import com.alumniconnect.auth.serviceimpl.StoredResumeServiceImpl;
import com.alumniconnect.auth.serviceimpl.StudentServiceImpl;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class StoredResumePersistenceTest {

    private Map<String, StoredResume> inMemoryResumeStore;
    private Map<Integer, Student> studentStore;
    private Map<Integer, Alumni> alumniStore;
    private StoredResumeRepository storedResumeRepository;
    private StudentRepository studentRepository;
    private AlumniRepository alumniRepository;
    private StudentServiceImpl studentService;
    private AlumniServiceImpl alumniService;
    private StoredResumeServiceImpl storedResumeService;
    private StudentController studentController;
    private AlumniController alumniController;

    @BeforeEach
    void setUp() {
        inMemoryResumeStore = new ConcurrentHashMap<>();
        studentStore = new ConcurrentHashMap<>();
        alumniStore = new ConcurrentHashMap<>();
        AtomicLong idSeq = new AtomicLong(1);

        storedResumeRepository = mock(StoredResumeRepository.class);
        when(storedResumeRepository.findByOwnerTypeAndOwnerId(anyString(), anyInt())).thenAnswer(inv -> {
            String key = inv.<String>getArgument(0).toUpperCase() + ":" + inv.getArgument(1);
            return Optional.ofNullable(inMemoryResumeStore.get(key));
        });
        when(storedResumeRepository.save(any(StoredResume.class))).thenAnswer(inv -> {
            StoredResume sr = inv.getArgument(0);
            if (sr.getId() == null) {
                sr.setId(idSeq.getAndIncrement());
            }
            String key = sr.getOwnerType().toUpperCase() + ":" + sr.getOwnerId();
            inMemoryResumeStore.put(key, sr);
            return sr;
        });
        doAnswer(inv -> {
            String key = inv.<String>getArgument(0).toUpperCase() + ":" + inv.getArgument(1);
            inMemoryResumeStore.remove(key);
            return null;
        }).when(storedResumeRepository).deleteByOwnerTypeAndOwnerId(anyString(), anyInt());

        studentRepository = mock(StudentRepository.class);
        when(studentRepository.findById(anyInt())).thenAnswer(inv -> Optional.ofNullable(studentStore.get(inv.getArgument(0))));
        when(studentRepository.save(any(Student.class))).thenAnswer(inv -> {
            Student s = inv.getArgument(0);
            studentStore.put(s.getStudentId(), s);
            return s;
        });

        alumniRepository = mock(AlumniRepository.class);
        when(alumniRepository.findById(anyInt())).thenAnswer(inv -> Optional.ofNullable(alumniStore.get(inv.getArgument(0))));
        when(alumniRepository.save(any(Alumni.class))).thenAnswer(inv -> {
            Alumni a = inv.getArgument(0);
            alumniStore.put(a.getAlumniId(), a);
            return a;
        });

        studentService = new StudentServiceImpl();
        ReflectionTestUtils.setField(studentService, "studentRepository", studentRepository);
        ReflectionTestUtils.setField(studentService, "alumniRepository", alumniRepository);
        ReflectionTestUtils.setField(studentService, "adminRepository", mock(AdminRepository.class));
        ReflectionTestUtils.setField(studentService, "passwordEncoder", mock(PasswordEncoder.class));
        ReflectionTestUtils.setField(studentService, "notificationRepository", mock(NotificationRepository.class));
        ReflectionTestUtils.setField(studentService, "storedResumeRepository", storedResumeRepository);

        alumniService = new AlumniServiceImpl();
        ReflectionTestUtils.setField(alumniService, "alumniRepository", alumniRepository);
        ReflectionTestUtils.setField(alumniService, "studentRepository", studentRepository);
        ReflectionTestUtils.setField(alumniService, "adminRepository", mock(AdminRepository.class));
        ReflectionTestUtils.setField(alumniService, "passwordEncoder", mock(PasswordEncoder.class));
        ReflectionTestUtils.setField(alumniService, "notificationRepository", mock(NotificationRepository.class));
        ReflectionTestUtils.setField(alumniService, "storedResumeRepository", storedResumeRepository);

        storedResumeService = createResumeServiceInstance();
        studentController = new StudentController();
        ReflectionTestUtils.setField(studentController, "studentService", studentService);
        ReflectionTestUtils.setField(studentController, "storedResumeService", storedResumeService);

        alumniController = new AlumniController();
        ReflectionTestUtils.setField(alumniController, "alumniService", alumniService);
        ReflectionTestUtils.setField(alumniController, "storedResumeService", storedResumeService);
    }

    private StoredResumeServiceImpl createResumeServiceInstance() {
        StoredResumeServiceImpl svc = new StoredResumeServiceImpl();
        ReflectionTestUtils.setField(svc, "storedResumeRepository", storedResumeRepository);
        ReflectionTestUtils.setField(svc, "studentService", studentService);
        ReflectionTestUtils.setField(svc, "alumniService", alumniService);
        return svc;
    }

    @Test
    void studentUploadPersistsAcrossSimulatedRedeployAndReplacementUpdatesSingleUniqueRow() throws Exception {
        Student student = new Student();
        student.setStudentId(1);
        student.setName("Malavika");
        student.setPassword("hashed");
        studentStore.put(1, student);

        byte[] pdfV1 = "%PDF-1.4\nResume Version 1\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile fileV1 = new MockMultipartFile("file", "Malavika_Resume.pdf", "application/pdf", pdfV1);

        ResponseEntity<?> uploadRes1 = studentController.uploadResume(1, fileV1, "1", "STUDENT");
        assertEquals(HttpStatus.OK, uploadRes1.getStatusCode());
        Student updated1 = assertInstanceOf(Student.class, uploadRes1.getBody());
        assertEquals("Malavika_Resume.pdf", updated1.getResumeName());
        assertTrue(updated1.getResumeUrl().startsWith("/student/resume/download/1?file=student_1_"));
        assertEquals(1, inMemoryResumeStore.size());

        // Replacement upload must reuse/replace the same (STUDENT, 1) record rather than creating duplicates
        byte[] pdfV2 = "%PDF-1.4\nResume Version 2 Updated\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile fileV2 = new MockMultipartFile("file", "Malavika_Resume_v2.pdf", "application/pdf", pdfV2);
        ResponseEntity<?> uploadRes2 = studentController.uploadResume(1, fileV2, "1", "STUDENT");
        assertEquals(HttpStatus.OK, uploadRes2.getStatusCode());
        assertEquals(1, inMemoryResumeStore.size());

        // Simulate container redeploy: fresh service + controller with no local disk files
        StudentController postRedeployController = new StudentController();
        ReflectionTestUtils.setField(postRedeployController, "studentService", studentService);
        ReflectionTestUtils.setField(postRedeployController, "storedResumeService", createResumeServiceInstance());

        ResponseEntity<?> downloadRes = postRedeployController.downloadResume(1, null, "1", "STUDENT");
        assertEquals(HttpStatus.OK, downloadRes.getStatusCode());
        assertEquals("application/pdf", downloadRes.getHeaders().getContentType().toString());
        assertTrue(downloadRes.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION).contains("inline"));
        ByteArrayResource body = assertInstanceOf(ByteArrayResource.class, downloadRes.getBody());
        assertArrayEquals(pdfV2, body.getByteArray());

        // Authorized ALUMNI viewing student resume -> 200 OK
        ResponseEntity<?> alumniViewRes = postRedeployController.downloadResume(1, null, "43", "ALUMNI");
        assertEquals(HttpStatus.OK, alumniViewRes.getStatusCode());
    }

    @Test
    void alumniUploadDownloadAndDeletionWorkTransactionally() throws Exception {
        Alumni alumni = new Alumni();
        alumni.setAlumniId(43);
        alumni.setName("Lohidha");
        alumni.setPassword("hashed");
        alumniStore.put(43, alumni);

        byte[] docBytes = "DOCX-RESUME-CONTENT".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "Lohidha_CV.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                docBytes);

        ResponseEntity<?> uploadRes = alumniController.uploadResume(43, file, "43", "ALUMNI");
        assertEquals(HttpStatus.OK, uploadRes.getStatusCode());
        Alumni updated = assertInstanceOf(Alumni.class, uploadRes.getBody());
        assertTrue(updated.getResumeUrl().startsWith("/alumni/resume/download/43?file=alumni_43_"));

        ResponseEntity<?> downloadRes = alumniController.downloadResume(43, null, "43", "ALUMNI");
        assertEquals(HttpStatus.OK, downloadRes.getStatusCode());
        assertTrue(downloadRes.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION).contains("attachment"));
        ByteArrayResource body = assertInstanceOf(ByteArrayResource.class, downloadRes.getBody());
        assertArrayEquals(docBytes, body.getByteArray());

        // Clearing resumeUrl via profile update removes StoredResume binary
        Alumni cleared = new Alumni();
        cleared.setAlumniId(43);
        cleared.setName("Lohidha");
        cleared.setResumeName("");
        cleared.setResumeUrl("");
        alumniService.updateAlumni(cleared);
        assertFalse(inMemoryResumeStore.containsKey("ALUMNI:43"));

        ResponseEntity<?> afterClear = alumniController.downloadResume(43, null, "43", "ALUMNI");
        assertEquals(HttpStatus.NOT_FOUND, afterClear.getStatusCode());
    }

    @Test
    void enforcesAlumniResumeDownloadAuthorizationAcrossRoutesAndFilter() throws Exception {
        Alumni alumni43 = new Alumni();
        alumni43.setAlumniId(43);
        alumni43.setName("Lohidha");
        alumni43.setPassword("hashed");
        alumniStore.put(43, alumni43);

        byte[] pdfBytes = "%PDF-1.4\nAlumni 43 CV".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "Alumni43.pdf", "application/pdf", pdfBytes);
        assertEquals(HttpStatus.OK, alumniController.uploadResume(43, file, "43", "ALUMNI").getStatusCode());

        // 1. Alumni downloading own resume -> allowed (200)
        ResponseEntity<?> selfRes = alumniController.downloadResume(43, null, "43", "ALUMNI");
        assertEquals(HttpStatus.OK, selfRes.getStatusCode());

        // 2. Alumni downloading another alumni's resume -> 403 Forbidden
        ResponseEntity<?> otherAlumniRes = alumniController.downloadResume(43, null, "44", "ALUMNI");
        assertEquals(HttpStatus.FORBIDDEN, otherAlumniRes.getStatusCode());

        // 3. Student downloading alumni resume -> 403 Forbidden (both controller and GatewayAuthFilter routes)
        ResponseEntity<?> studentControllerRes = alumniController.downloadResume(43, null, "1", "STUDENT");
        assertEquals(HttpStatus.FORBIDDEN, studentControllerRes.getStatusCode());

        // 4. Admin downloading any alumni resume -> allowed (200)
        ResponseEntity<?> adminRes = alumniController.downloadResume(43, null, "1", "ADMIN");
        assertEquals(HttpStatus.OK, adminRes.getStatusCode());

        // 5. GatewayAuthFilter checks on both route aliases (/alumni/resume/download/{id} and /alumni/{id}/resume)
        GatewayAuthFilter filter = new GatewayAuthFilter();
        ReflectionTestUtils.setField(filter, "gatewayInternalSecret", "unit-secret");

        for (String path : java.util.List.of("/alumni/resume/download/43", "/alumni/43/resume")) {
            // Unauthenticated / missing gateway secret (even with forged headers) -> 401
            MockHttpServletRequest unauthReq = new MockHttpServletRequest("GET", path);
            unauthReq.addHeader("X-User-Role", "ADMIN");
            unauthReq.addHeader("X-User-Id", "43");
            MockHttpServletResponse unauthRes = new MockHttpServletResponse();
            filter.doFilter(unauthReq, unauthRes, new MockFilterChain());
            assertEquals(401, unauthRes.getStatus());

            // Student role with valid gateway secret -> 403 at filter level
            MockHttpServletRequest studentReq = new MockHttpServletRequest("GET", path);
            studentReq.addHeader("X-Gateway-Secret", "unit-secret");
            studentReq.addHeader("X-User-Role", "STUDENT");
            studentReq.addHeader("X-User-Id", "1");
            MockHttpServletResponse studentFilterRes = new MockHttpServletResponse();
            filter.doFilter(studentReq, studentFilterRes, new MockFilterChain());
            assertEquals(403, studentFilterRes.getStatus());

            // Alumni role with valid gateway secret -> passes filter (200) to controller ownership check
            MockHttpServletRequest alumniReq = new MockHttpServletRequest("GET", path);
            alumniReq.addHeader("X-Gateway-Secret", "unit-secret");
            alumniReq.addHeader("X-User-Role", "ALUMNI");
            alumniReq.addHeader("X-User-Id", "43");
            MockHttpServletResponse alumniFilterRes = new MockHttpServletResponse();
            filter.doFilter(alumniReq, alumniFilterRes, new MockFilterChain());
            assertEquals(200, alumniFilterRes.getStatus());

            // Admin role with valid gateway secret -> passes filter (200)
            MockHttpServletRequest adminReq = new MockHttpServletRequest("GET", path);
            adminReq.addHeader("X-Gateway-Secret", "unit-secret");
            adminReq.addHeader("X-User-Role", "ADMIN");
            adminReq.addHeader("X-User-Id", "1");
            MockHttpServletResponse adminFilterRes = new MockHttpServletResponse();
            filter.doFilter(adminReq, adminFilterRes, new MockFilterChain());
            assertEquals(200, adminFilterRes.getStatus());
        }
    }

    @Test
    void enforcesOwnershipGatewaySecuritySizeLimitAndInvalidType() throws Exception {
        Student student = new Student();
        student.setStudentId(1);
        student.setPassword("hashed");
        student.setResumeUrl("/student/resume/download/1?file=student_1_test.pdf");
        studentStore.put(1, student);

        // 1. Cross-user student download & upload blocked (403)
        ResponseEntity<?> otherStudentDownload = studentController.downloadResume(1, null, "2", "STUDENT");
        assertEquals(HttpStatus.FORBIDDEN, otherStudentDownload.getStatusCode());

        MockMultipartFile validPdf = new MockMultipartFile("file", "cv.pdf", "application/pdf", "%PDF-1.4".getBytes(StandardCharsets.UTF_8));
        ResponseEntity<?> otherStudentUpload = studentController.uploadResume(1, validPdf, "2", "STUDENT");
        assertEquals(HttpStatus.FORBIDDEN, otherStudentUpload.getStatusCode());

        ResponseEntity<?> otherAlumniUpload = alumniController.uploadResume(43, validPdf, "44", "ALUMNI");
        assertEquals(HttpStatus.FORBIDDEN, otherAlumniUpload.getStatusCode());

        // 2. Direct microservice access without X-Gateway-Secret rejected (401)
        GatewayAuthFilter filter = new GatewayAuthFilter();
        ReflectionTestUtils.setField(filter, "gatewayInternalSecret", "unit-secret");
        MockHttpServletRequest directReq = new MockHttpServletRequest("GET", "/student/resume/download/1");
        MockHttpServletResponse directRes = new MockHttpServletResponse();
        filter.doFilter(directReq, directRes, new MockFilterChain());
        assertEquals(401, directRes.getStatus());

        // 3. Over 5 MB limit rejected (400) and invalid extension rejected (400)
        byte[] overLimit = new byte[(int) StoredResumeService.MAX_RESUME_SIZE_BYTES + 1];
        MockMultipartFile tooBig = new MockMultipartFile("file", "huge.pdf", "application/pdf", overLimit);
        assertEquals(HttpStatus.BAD_REQUEST, studentController.uploadResume(1, tooBig, "1", "STUDENT").getStatusCode());

        MockMultipartFile badExe = new MockMultipartFile("file", "malware.exe", "application/octet-stream", "MZ".getBytes(StandardCharsets.UTF_8));
        assertEquals(HttpStatus.BAD_REQUEST, studentController.uploadResume(1, badExe, "1", "STUDENT").getStatusCode());
    }

    @Test
    void preservesExternalUrlRedirectAndLegacyDiskFallback(@TempDir Path tempDir) throws Exception {
        // 1. External https URL redirects (302)
        Student extStudent = new Student();
        extStudent.setStudentId(5);
        extStudent.setResumeUrl("https://drive.google.com/file/d/sample");
        studentStore.put(5, extStudent);

        ResponseEntity<?> redirectRes = studentController.downloadResume(5, null, "5", "STUDENT");
        assertEquals(HttpStatus.FOUND, redirectRes.getStatusCode());
        assertEquals("https://drive.google.com/file/d/sample", redirectRes.getHeaders().getFirst(HttpHeaders.LOCATION));

        // 2. Legacy disk fallback works when StoredResume row is absent
        byte[] diskBytes = "%PDF-1.4\nLegacy Disk PDF".getBytes(StandardCharsets.UTF_8);
        Path diskFile = tempDir.resolve("student_6_legacy.pdf");
        Files.write(diskFile, diskBytes);

        ResponseEntity<?> fallbackRes = storedResumeService.buildResumeDownloadResponse(
                "STUDENT",
                6,
                "/student/resume/download/6?file=student_6_legacy.pdf",
                "Legacy.pdf",
                null,
                tempDir.toFile(),
                "student_6_");
        assertEquals(HttpStatus.OK, fallbackRes.getStatusCode());
        org.springframework.core.io.Resource resource = assertInstanceOf(org.springframework.core.io.Resource.class, fallbackRes.getBody());
        try (var in = resource.getInputStream()) {
            assertArrayEquals(diskBytes, in.readAllBytes());
        }
    }

    @Test
    void verifiesEntitySchemaConstraintsNonDestructiveDdlAndNoBlobsOnUserEntities() {
        Table table = StoredResume.class.getAnnotation(Table.class);
        assertNotNull(table);
        assertEquals("STORED_RESUME", table.name());
        UniqueConstraint[] constraints = table.uniqueConstraints();
        assertEquals(1, constraints.length);
        assertArrayEquals(new String[]{"OWNER_TYPE", "OWNER_ID"}, constraints[0].columnNames());

        assertDoesNotThrow(() -> {
            var field = StoredResume.class.getDeclaredField("fileData");
            assertTrue(field.isAnnotationPresent(Lob.class));
        });
        assertThrows(NoSuchFieldException.class, () -> Student.class.getDeclaredField("fileData"));
        assertThrows(NoSuchFieldException.class, () -> Alumni.class.getDeclaredField("fileData"));

        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        StoredResumeSchemaInitializer initializer = new StoredResumeSchemaInitializer();
        ReflectionTestUtils.setField(initializer, "jdbcTemplate", jdbcTemplate);
        initializer.ensureStoredResumeTableExists();
        verify(jdbcTemplate, times(1)).execute(contains("CREATE TABLE IF NOT EXISTS STORED_RESUME"));
    }
}
