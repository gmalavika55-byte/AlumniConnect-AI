package com.alumniconnect.auth;

import com.alumniconnect.auth.config.GatewayAuthFilter;
import com.alumniconnect.auth.controller.StudentController;
import com.alumniconnect.auth.entity.PageResponse;
import com.alumniconnect.auth.entity.Student;
import com.alumniconnect.auth.entity.StudentDirectoryDTO;
import com.alumniconnect.auth.service.StudentService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StudentDirectorySecurityTest {

    @Test
    void studentDirectoryDtoExposesOnlySafePublicFields() {
        Student student = new Student();
        student.setStudentId(12);
        student.setName("Asha Rao");
        student.setDepartment("CSE");
        student.setCourse("B.E.");
        student.setYearOfStudy(3);
        student.setBatch("2023-2027");
        student.setSkills("Java, React");
        student.setCareerGoal("Backend Engineer");
        student.setEmail("asha@example.com");
        student.setMobile("9999999999");
        student.setRegisterNo("REG123");
        student.setPassword("hashed-secret");
        student.setCgpa(9.1);
        student.setResumeUrl("/student/resume/download/12");

        StudentDirectoryDTO dto = new StudentDirectoryDTO(student);

        assertEquals(12, dto.getStudentId());
        assertEquals("Asha Rao", dto.getName());
        assertEquals("CSE", dto.getDepartment());
        assertEquals("B.E.", dto.getCourse());
        assertEquals(3, dto.getYearOfStudy());
        assertEquals("2023-2027", dto.getBatch());
        assertEquals("Java, React", dto.getSkills());
        assertEquals("Backend Engineer", dto.getCareerGoal());

        // Sensitive fields must not exist on StudentDirectoryDTO
        assertThrows(NoSuchMethodException.class, () -> StudentDirectoryDTO.class.getMethod("getPassword"));
        assertThrows(NoSuchMethodException.class, () -> StudentDirectoryDTO.class.getMethod("getEmail"));
        assertThrows(NoSuchMethodException.class, () -> StudentDirectoryDTO.class.getMethod("getMobile"));
        assertThrows(NoSuchMethodException.class, () -> StudentDirectoryDTO.class.getMethod("getRegisterNo"));
        assertThrows(NoSuchMethodException.class, () -> StudentDirectoryDTO.class.getMethod("getCgpa"));
        assertThrows(NoSuchMethodException.class, () -> StudentDirectoryDTO.class.getMethod("getResumeUrl"));
    }

    @Test
    void gatewayAuthFilterAllowsAlumniAndAdminOnDirectoryButBlocksStudentAndDirectAccess() throws Exception {
        GatewayAuthFilter filter = new GatewayAuthFilter();
        ReflectionTestUtils.setField(filter, "gatewayInternalSecret", "unit-test-secret-value");

        // 1. Direct request without X-Gateway-Secret -> 401
        MockHttpServletRequest noSecretReq = new MockHttpServletRequest("GET", "/student/directory");
        MockHttpServletResponse noSecretRes = new MockHttpServletResponse();
        filter.doFilter(noSecretReq, noSecretRes, new MockFilterChain());
        assertEquals(401, noSecretRes.getStatus());

        // 2. ALUMNI calling /student/directory with secret -> allowed (200)
        MockHttpServletRequest alumniDirReq = new MockHttpServletRequest("GET", "/student/directory");
        alumniDirReq.addHeader("X-Gateway-Secret", "unit-test-secret-value");
        alumniDirReq.addHeader("X-User-Role", "ALUMNI");
        MockHttpServletResponse alumniDirRes = new MockHttpServletResponse();
        filter.doFilter(alumniDirReq, alumniDirRes, new MockFilterChain());
        assertEquals(200, alumniDirRes.getStatus());

        // 3. STUDENT calling /student/directory -> 403 Forbidden
        MockHttpServletRequest studentDirReq = new MockHttpServletRequest("GET", "/student/directory");
        studentDirReq.addHeader("X-Gateway-Secret", "unit-test-secret-value");
        studentDirReq.addHeader("X-User-Role", "STUDENT");
        MockHttpServletResponse studentDirRes = new MockHttpServletResponse();
        filter.doFilter(studentDirReq, studentDirRes, new MockFilterChain());
        assertEquals(403, studentDirRes.getStatus());

        // 4. ALUMNI calling /student/getall -> still 403 Forbidden
        MockHttpServletRequest alumniGetAllReq = new MockHttpServletRequest("GET", "/student/getall");
        alumniGetAllReq.addHeader("X-Gateway-Secret", "unit-test-secret-value");
        alumniGetAllReq.addHeader("X-User-Role", "ALUMNI");
        MockHttpServletResponse alumniGetAllRes = new MockHttpServletResponse();
        filter.doFilter(alumniGetAllReq, alumniGetAllRes, new MockFilterChain());
        assertEquals(403, alumniGetAllRes.getStatus());
    }

    @Test
    void studentControllerDirectoryEnforcesRoleAndDelegates() {
        StudentService studentService = mock(StudentService.class);
        StudentController controller = new StudentController();
        ReflectionTestUtils.setField(controller, "studentService", studentService);

        PageResponse<StudentDirectoryDTO> page = new PageResponse<>(List.of(), 0, 10, 0, 0, false, false);
        when(studentService.searchStudentDirectory("asha", 0, 8)).thenReturn(page);

        ResponseEntity<PageResponse<StudentDirectoryDTO>> res = controller.searchStudentDirectory("asha", 0, 8, "ALUMNI");
        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertSame(page, res.getBody());

        assertThrows(SecurityException.class, () -> controller.searchStudentDirectory("asha", 0, 8, "STUDENT"));
    }
}
