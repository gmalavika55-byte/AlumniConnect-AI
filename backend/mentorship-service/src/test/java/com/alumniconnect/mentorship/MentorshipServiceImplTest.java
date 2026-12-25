package com.alumniconnect.mentorship;

import com.alumniconnect.mentorship.MentorshipApplication;
import com.alumniconnect.mentorship.entity.MentorshipRequest;
import com.alumniconnect.mentorship.repository.MentorshipMessageRepository;
import com.alumniconnect.mentorship.repository.MentorshipRequestRepository;
import com.alumniconnect.mentorship.serviceimpl.MentorshipServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.AbstractClientHttpRequestFactoryWrapper;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class MentorshipServiceImplTest {

    private MentorshipRequestRepository mentorshipRepository;
    private MentorshipMessageRepository messageRepository;
    private RestTemplate restTemplate;
    private MentorshipServiceImpl service;

    @BeforeEach
    void setUp() {
        mentorshipRepository = mock(MentorshipRequestRepository.class);
        messageRepository = mock(MentorshipMessageRepository.class);
        restTemplate = mock(RestTemplate.class);
        service = new MentorshipServiceImpl();
        ReflectionTestUtils.setField(service, "mentorshipRepository", mentorshipRepository);
        ReflectionTestUtils.setField(service, "messageRepository", messageRepository);
        ReflectionTestUtils.setField(service, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(service, "authServiceUrl", "http://auth-service:8101");
    }

    @AfterEach
    void tearDown() {
        service.shutdownProfileExecutor();
    }

    @Test
    void failedBatchLookupDoesNotTriggerNPlusOneAndPreservesCoreRecordsWithoutCachingFailure() {
        MentorshipRequest req1 = new MentorshipRequest(1L, 10, 43, LocalDate.now(), "PENDING", null, null, "Resume review");
        MentorshipRequest req2 = new MentorshipRequest(2L, 11, 44, LocalDate.now(), "ACCEPTED", null, null, "Mock interview");
        when(mentorshipRepository.findAll()).thenReturn(List.of(req1, req2));

        // First call: student batch fails (429/502 simulated), alumni batch succeeds
        when(restTemplate.getForObject("http://auth-service:8101/student/getall", Object[].class))
                .thenThrow(new RestClientException("429 Too Many Requests"))
                .thenReturn(new Object[]{
                        Map.of("studentId", 10, "name", "Student Ten"),
                        Map.of("studentId", 11, "name", "Student Eleven")
                });
        when(restTemplate.getForObject("http://auth-service:8101/alumni/getall", Object[].class))
                .thenReturn(new Object[]{
                        Map.of("alumniId", 43, "name", "Alumni 43"),
                        Map.of("alumniId", 44, "name", "Alumni 44")
                });

        List<MentorshipRequest> first = service.getAllMentorships();
        assertEquals(2, first.size());
        assertNull(first.get(0).getStudent());
        assertNotNull(first.get(0).getAlumni());
        assertEquals("Resume review", first.get(0).getRemarks());

        // Must never fall back to per-id N+1 lookups
        verify(restTemplate, never()).getForObject(contains("/student/get/"), eq(Object.class));
        verify(restTemplate, never()).getForObject(contains("/alumni/get/"), eq(Object.class));

        // Second call: failed student batch was NOT cached, so student batch retries while alumni batch uses 60s cache
        List<MentorshipRequest> second = service.getAllMentorships();
        assertEquals(2, second.size());
        assertNotNull(second.get(0).getStudent());
        assertNotNull(second.get(1).getStudent());
        verify(restTemplate, times(2)).getForObject("http://auth-service:8101/student/getall", Object[].class);
        verify(restTemplate, times(1)).getForObject("http://auth-service:8101/alumni/getall", Object[].class);
    }

    @Test
    void concurrentRequestsCoalesceIntoSingleOutboundBatchRefresh() throws Exception {
        MentorshipRequest req = new MentorshipRequest(5L, 10, 43, LocalDate.now(), "PENDING", null, null, "Career guidance");
        when(mentorshipRepository.findAll()).thenReturn(List.of(req));

        AtomicInteger studentCalls = new AtomicInteger(0);
        AtomicInteger alumniCalls = new AtomicInteger(0);

        when(restTemplate.getForObject("http://auth-service:8101/student/getall", Object[].class))
                .thenAnswer(inv -> {
                    studentCalls.incrementAndGet();
                    Thread.sleep(100);
                    return new Object[]{Map.of("studentId", 10, "name", "Asha")};
                });
        when(restTemplate.getForObject("http://auth-service:8101/alumni/getall", Object[].class))
                .thenAnswer(inv -> {
                    alumniCalls.incrementAndGet();
                    Thread.sleep(100);
                    return new Object[]{Map.of("alumniId", 43, "name", "Karthik")};
                });

        ExecutorService callers = Executors.newFixedThreadPool(4);
        CountDownLatch startGate = new CountDownLatch(1);
        try {
            List<Future<List<MentorshipRequest>>> futures = List.of(
                    callers.submit(() -> { startGate.await(); return service.getAllMentorships(); }),
                    callers.submit(() -> { startGate.await(); return service.getAllMentorships(); }),
                    callers.submit(() -> { startGate.await(); return service.getAllMentorships(); }),
                    callers.submit(() -> { startGate.await(); return service.getAllMentorships(); })
            );
            startGate.countDown();
            for (Future<List<MentorshipRequest>> f : futures) {
                List<MentorshipRequest> res = f.get();
                assertEquals(1, res.size());
                assertNotNull(res.get(0).getStudent());
                assertNotNull(res.get(0).getAlumni());
            }
        } finally {
            callers.shutdownNow();
        }

        assertEquals(1, studentCalls.get());
        assertEquals(1, alumniCalls.get());
        verify(restTemplate, never()).getForObject(contains("/student/get/"), any());
        verify(restTemplate, never()).getForObject(contains("/alumni/get/"), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void timedOutSingleFlightFutureIsCleanedUpAndProfileRestTemplateHasBoundedTimeouts() {
        MentorshipApplication app = new MentorshipApplication();
        RestTemplate profileRestTemplate = app.profileRestTemplate();
        ClientHttpRequestFactory rf = profileRestTemplate.getRequestFactory();
        if (rf instanceof AbstractClientHttpRequestFactoryWrapper wrapper) {
            rf = (ClientHttpRequestFactory) ReflectionTestUtils.getField(wrapper, "requestFactory");
        }
        SimpleClientHttpRequestFactory factory = assertInstanceOf(SimpleClientHttpRequestFactory.class, rf);
        assertEquals(2500, ReflectionTestUtils.getField(factory, "connectTimeout"));
        assertEquals(5500, ReflectionTestUtils.getField(factory, "readTimeout"));

        AtomicReference<CompletableFuture<Map<Integer, Object>>> inFlight =
                (AtomicReference<CompletableFuture<Map<Integer, Object>>>) ReflectionTestUtils.getField(service, "inFlightStudentFetch");
        CompletableFuture<Map<Integer, Object>> stalled = new CompletableFuture<>();
        inFlight.set(stalled);

        Map<Integer, Object> result = ReflectionTestUtils.invokeMethod(
                service,
                "awaitBoundedProfiles",
                stalled,
                inFlight,
                System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(25),
                "student");

        assertTrue(result.isEmpty());
        assertNull(inFlight.get(), "Timed-out single-flight reference must be cleared");
        assertTrue(stalled.isDone(), "Timed-out future must be completed");
    }

    @Test
    @SuppressWarnings("unchecked")
    void boundedExecutorRejectionDoesNotLeakInFlightOrBreakCoreRecords() {
        ThreadPoolExecutor executor = (ThreadPoolExecutor) ReflectionTestUtils.getField(service, "profileFetchExecutor");
        assertNotNull(executor);
        assertEquals(4, executor.getMaximumPoolSize());
        assertInstanceOf(ArrayBlockingQueue.class, executor.getQueue());
        assertInstanceOf(ThreadPoolExecutor.AbortPolicy.class, executor.getRejectedExecutionHandler());

        ExecutorService rejectingExecutor = mock(ExecutorService.class);
        doThrow(new RejectedExecutionException("saturated")).when(rejectingExecutor).execute(any());
        ReflectionTestUtils.setField(service, "profileFetchExecutor", rejectingExecutor);

        MentorshipRequest req = new MentorshipRequest(9L, 10, 43, LocalDate.now(), "PENDING", null, null, "Resume");
        when(mentorshipRepository.findAll()).thenReturn(List.of(req));

        List<MentorshipRequest> res = service.getAllMentorships();
        assertEquals(1, res.size());
        assertNull(res.get(0).getStudent());
        assertNull(res.get(0).getAlumni());

        AtomicReference<CompletableFuture<?>> studentInFlight =
                (AtomicReference<CompletableFuture<?>>) ReflectionTestUtils.getField(service, "inFlightStudentFetch");
        AtomicReference<CompletableFuture<?>> alumniInFlight =
                (AtomicReference<CompletableFuture<?>>) ReflectionTestUtils.getField(service, "inFlightAlumniFetch");
        assertNull(studentInFlight.get());
        assertNull(alumniInFlight.get());
        executor.shutdownNow();
    }
}
