package com.alumniconnect.event;

import com.alumniconnect.event.EventApplication;
import com.alumniconnect.event.entity.Event;
import com.alumniconnect.event.entity.EventRegistration;
import com.alumniconnect.event.repository.EventRegistrationRepository;
import com.alumniconnect.event.repository.EventRepository;
import com.alumniconnect.event.serviceimpl.EventRegistrationServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.AbstractClientHttpRequestFactoryWrapper;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EventRegistrationServiceImplTest {

    private EventRegistrationRepository registrationRepository;
    private EventRepository eventRepository;
    private RestTemplate restTemplate;
    private EventRegistrationServiceImpl service;

    @BeforeEach
    void setUp() {
        registrationRepository = mock(EventRegistrationRepository.class);
        eventRepository = mock(EventRepository.class);
        restTemplate = mock(RestTemplate.class);
        service = new EventRegistrationServiceImpl();
        ReflectionTestUtils.setField(service, "registrationRepository", registrationRepository);
        ReflectionTestUtils.setField(service, "eventRepository", eventRepository);
        ReflectionTestUtils.setField(service, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(service, "authServiceUrl", "http://auth-service:8101");
    }

    @AfterEach
    void tearDown() {
        service.shutdownProfileLookupExecutor();
    }

    @Test
    void cachesSuccessfulProfilePerUserTypeAndIdWithoutCrossUserLeakage() {
        Event event = new Event();
        event.setEventId(60008);
        EventRegistration regAlumni = new EventRegistration(1, event, null, 43, new Date(), "REGISTERED");
        EventRegistration regStudent = new EventRegistration(2, event, 43, null, new Date(), "REGISTERED");

        when(registrationRepository.findByAlumniId(43)).thenReturn(List.of(regAlumni));
        when(registrationRepository.findByStudentId(43)).thenReturn(List.of(regStudent));
        when(restTemplate.getForObject("http://auth-service:8101/alumni/get/43", Object.class))
                .thenReturn(Map.of("alumniId", 43, "name", "Alumni 43"));
        when(restTemplate.getForObject("http://auth-service:8101/student/get/43", Object.class))
                .thenReturn(Map.of("studentId", 43, "name", "Student 43"));

        List<EventRegistration> alumniFirst = service.getRegistrationsForUser("alumni", 43);
        List<EventRegistration> alumniSecond = service.getRegistrationsForUser("alumni", 43);
        List<EventRegistration> studentFirst = service.getRegistrationsForUser("student", 43);

        assertEquals(Map.of("alumniId", 43, "name", "Alumni 43"), alumniFirst.get(0).getAlumni());
        assertEquals(Map.of("alumniId", 43, "name", "Alumni 43"), alumniSecond.get(0).getAlumni());
        assertEquals(Map.of("studentId", 43, "name", "Student 43"), studentFirst.get(0).getStudent());
        assertNull(studentFirst.get(0).getAlumni());

        verify(restTemplate, times(1)).getForObject("http://auth-service:8101/alumni/get/43", Object.class);
        verify(restTemplate, times(1)).getForObject("http://auth-service:8101/student/get/43", Object.class);
    }

    @Test
    void failedLookupDoesNotCacheNullAndEmptyListSkipsAuthService() {
        when(registrationRepository.findByAlumniId(99)).thenReturn(Collections.emptyList());
        assertTrue(service.getRegistrationsForUser("alumni", 99).isEmpty());
        verifyNoInteractions(restTemplate);

        Event event = new Event();
        event.setEventId(10);
        EventRegistration reg = new EventRegistration(3, event, null, 44, new Date(), "REGISTERED");
        when(registrationRepository.findByAlumniId(44)).thenReturn(List.of(reg));
        when(restTemplate.getForObject("http://auth-service:8101/alumni/get/44", Object.class))
                .thenThrow(new RestClientException("429"))
                .thenReturn(Map.of("alumniId", 44, "name", "Alumni 44"));

        List<EventRegistration> failedRes = service.getRegistrationsForUser("alumni", 44);
        assertEquals(1, failedRes.size());
        assertNull(failedRes.get(0).getAlumni());

        List<EventRegistration> recoveredRes = service.getRegistrationsForUser("alumni", 44);
        assertEquals(Map.of("alumniId", 44, "name", "Alumni 44"), recoveredRes.get(0).getAlumni());
        verify(restTemplate, times(2)).getForObject("http://auth-service:8101/alumni/get/44", Object.class);
    }

    @Test
    void restTemplateHasBoundedTimeoutsWithinFiveSecondBudget() {
        EventApplication app = new EventApplication();
        RestTemplate rt = app.restTemplate();
        ClientHttpRequestFactory rf = rt.getRequestFactory();
        if (rf instanceof AbstractClientHttpRequestFactoryWrapper wrapper) {
            rf = (ClientHttpRequestFactory) ReflectionTestUtils.getField(wrapper, "requestFactory");
        }
        SimpleClientHttpRequestFactory factory = assertInstanceOf(SimpleClientHttpRequestFactory.class, rf);
        assertEquals(2000, ReflectionTestUtils.getField(factory, "connectTimeout"));
        assertEquals(3000, ReflectionTestUtils.getField(factory, "readTimeout"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void boundedExecutorRejectionCleansUpInFlightAndPreservesRegistrations() {
        ThreadPoolExecutor executor = (ThreadPoolExecutor) ReflectionTestUtils.getField(service, "profileLookupExecutor");
        assertNotNull(executor);
        assertEquals(4, executor.getMaximumPoolSize());
        assertInstanceOf(ArrayBlockingQueue.class, executor.getQueue());
        assertInstanceOf(ThreadPoolExecutor.AbortPolicy.class, executor.getRejectedExecutionHandler());

        ExecutorService rejectingExecutor = mock(ExecutorService.class);
        doThrow(new RejectedExecutionException("saturated")).when(rejectingExecutor).execute(any());
        ReflectionTestUtils.setField(service, "profileLookupExecutor", rejectingExecutor);

        Event event = new Event();
        event.setEventId(60008);
        EventRegistration reg = new EventRegistration(9, event, null, 77, new Date(), "REGISTERED");
        when(registrationRepository.findByAlumniId(77)).thenReturn(List.of(reg));

        List<EventRegistration> res = service.getRegistrationsForUser("alumni", 77);
        assertEquals(1, res.size());
        assertNull(res.get(0).getAlumni());

        ConcurrentHashMap<String, ?> inFlight =
                (ConcurrentHashMap<String, ?>) ReflectionTestUtils.getField(service, "inFlightProfileLookups");
        assertTrue(inFlight.isEmpty());
        executor.shutdownNow();
    }
}
