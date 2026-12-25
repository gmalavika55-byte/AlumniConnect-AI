package com.alumniconnect.auth;

import com.alumniconnect.auth.config.GatewayAuthFilter;
import com.alumniconnect.auth.controller.NotificationController;
import com.alumniconnect.auth.entity.Notification;
import com.alumniconnect.auth.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NotificationSecurityTest {

    private NotificationService notificationService;
    private NotificationController controller;

    @BeforeEach
    void setUp() {
        notificationService = mock(NotificationService.class);
        controller = new NotificationController();
        ReflectionTestUtils.setField(controller, "notificationService", notificationService);
    }

    @Test
    void userCanReadOwnNotificationsButNotAnotherUsersOrMismatchedRole() {
        Notification own = new Notification();
        when(notificationService.getUserNotifications("ALUMNI", 43L)).thenReturn(List.of(own));
        when(notificationService.getUserUnreadCount("ALUMNI", 43L)).thenReturn(1L);

        List<Notification> ownList = controller.getUserNotifications("ALUMNI", 43L, "43", "ALUMNI", null);
        assertEquals(1, ownList.size());

        ResponseEntity<Map<String, Object>> countRes = controller.getUserUnreadCount("ALUMNI", 43L, "43", "ALUMNI", null);
        assertEquals(1L, countRes.getBody().get("unreadCount"));

        // Different userId -> 403 SecurityException
        assertThrows(SecurityException.class,
                () -> controller.getUserNotifications("ALUMNI", 44L, "43", "ALUMNI", null));

        // Mismatched role -> 403 SecurityException
        assertThrows(SecurityException.class,
                () -> controller.getUserNotifications("STUDENT", 43L, "43", "ALUMNI", null));

        // Missing auth headers -> 403 SecurityException
        assertThrows(SecurityException.class,
                () -> controller.markUserAllAsRead("ALUMNI", 43L, null, null, null));

        // Admin may query scoped user notifications
        controller.getUserNotifications("STUDENT", 10L, "1", "ADMIN", null);
        verify(notificationService, times(1)).getUserNotifications("STUDENT", 10L);
    }

    @Test
    void getAllNotificationsRequiresAdminOrInternalService() {
        when(notificationService.getAllNotifications()).thenReturn(List.of());

        assertThrows(SecurityException.class, () -> controller.getAllNotifications("STUDENT", null));
        assertThrows(SecurityException.class, () -> controller.getAllNotifications("ALUMNI", null));

        assertNotNull(controller.getAllNotifications("ADMIN", null));
        assertNotNull(controller.getAllNotifications(null, "true"));
        verify(notificationService, times(2)).getAllNotifications();
    }

    @Test
    void gatewayAuthFilterRejectsForgedHeadersWithoutValidGatewaySecretAndBlocksNonAdminFromAdminNotifications() throws Exception {
        GatewayAuthFilter filter = new GatewayAuthFilter();
        ReflectionTestUtils.setField(filter, "gatewayInternalSecret", "unit-test-secret-value");

        // 1. Direct request forging X-User-Role=ADMIN, X-User-Id=43, X-Internal-Service=true without secret -> 401
        for (String path : List.of("/notification/user/ALUMNI/43", "/notification/getall", "/admin/notifications")) {
            MockHttpServletRequest forgedReq = new MockHttpServletRequest("GET", path);
            forgedReq.addHeader("X-User-Role", "ADMIN");
            forgedReq.addHeader("X-User-Id", "43");
            forgedReq.addHeader("X-Internal-Service", "true");
            MockHttpServletResponse forgedRes = new MockHttpServletResponse();
            filter.doFilter(forgedReq, forgedRes, new MockFilterChain());
            assertEquals(401, forgedRes.getStatus(), "Forged headers without valid secret must fail with 401 on " + path);
        }

        // 2. Wrong X-Gateway-Secret with forged headers -> 401
        MockHttpServletRequest badSecretReq = new MockHttpServletRequest("GET", "/notification/user/ALUMNI/43");
        badSecretReq.addHeader("X-Gateway-Secret", "wrong-secret");
        badSecretReq.addHeader("X-Internal-Service", "true");
        MockHttpServletResponse badSecretRes = new MockHttpServletResponse();
        filter.doFilter(badSecretReq, badSecretRes, new MockFilterChain());
        assertEquals(401, badSecretRes.getStatus());

        // 3. Valid X-Gateway-Secret + non-admin role on /admin/notifications -> 403
        MockHttpServletRequest studentAdminNotifReq = new MockHttpServletRequest("GET", "/admin/notifications");
        studentAdminNotifReq.addHeader("X-Gateway-Secret", "unit-test-secret-value");
        studentAdminNotifReq.addHeader("X-User-Role", "STUDENT");
        studentAdminNotifReq.addHeader("X-User-Id", "10");
        MockHttpServletResponse studentAdminNotifRes = new MockHttpServletResponse();
        filter.doFilter(studentAdminNotifReq, studentAdminNotifRes, new MockFilterChain());
        assertEquals(403, studentAdminNotifRes.getStatus());
    }
}
