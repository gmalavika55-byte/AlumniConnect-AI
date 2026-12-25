package com.alumniconnect.fundraising;

import com.alumniconnect.fundraising.FundraisingApplication;
import com.alumniconnect.fundraising.entity.Donation;
import com.alumniconnect.fundraising.entity.Fundraising;
import com.alumniconnect.fundraising.repository.DonationRepository;
import com.alumniconnect.fundraising.repository.FundraisingRepository;
import com.alumniconnect.fundraising.serviceimpl.DonationServiceImpl;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DonationServiceImplTest {

    private DonationRepository donationRepository;
    private FundraisingRepository fundraisingRepository;
    private RestTemplate restTemplate;
    private DonationServiceImpl service;

    @BeforeEach
    void setUp() {
        donationRepository = mock(DonationRepository.class);
        fundraisingRepository = mock(FundraisingRepository.class);
        restTemplate = mock(RestTemplate.class);
        service = new DonationServiceImpl();
        ReflectionTestUtils.setField(service, "donationRepository", donationRepository);
        ReflectionTestUtils.setField(service, "fundraisingRepository", fundraisingRepository);
        ReflectionTestUtils.setField(service, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(service, "authServiceUrl", "http://auth-service:8101");
    }

    @AfterEach
    void tearDown() {
        service.shutdownProfileLookupExecutor();
    }

    @Test
    void cachesAlumniLookupWithinTtlWithoutCrossUserLeakageAndDoesNotCacheFailures() {
        Fundraising camp = new Fundraising();
        camp.setFundId(1L);
        Donation d43 = new Donation(10L, camp, 43, 1000.0, LocalDate.now(), "SUCCESS", "txn_1");
        Donation d44 = new Donation(11L, camp, 44, 500.0, LocalDate.now(), "SUCCESS", "txn_2");

        when(donationRepository.findByAlumniId(43)).thenReturn(List.of(d43));
        when(donationRepository.findByAlumniId(44)).thenReturn(List.of(d44));

        when(restTemplate.getForObject("http://auth-service:8101/alumni/get/43", Object.class))
                .thenReturn(Map.of("alumniId", 43, "name", "Alumni 43"));
        when(restTemplate.getForObject("http://auth-service:8101/alumni/get/44", Object.class))
                .thenThrow(new RestClientException("502"))
                .thenReturn(Map.of("alumniId", 44, "name", "Alumni 44"));

        List<Donation> first43 = service.getDonationsByAlumni(43);
        List<Donation> second43 = service.getDonationsByAlumni(43);
        assertEquals(Map.of("alumniId", 43, "name", "Alumni 43"), first43.get(0).getAlumni());
        assertEquals(Map.of("alumniId", 43, "name", "Alumni 43"), second43.get(0).getAlumni());
        verify(restTemplate, times(1)).getForObject("http://auth-service:8101/alumni/get/43", Object.class);

        List<Donation> failed44 = service.getDonationsByAlumni(44);
        assertEquals(1, failed44.size());
        assertNull(failed44.get(0).getAlumni());

        List<Donation> recovered44 = service.getDonationsByAlumni(44);
        assertEquals(Map.of("alumniId", 44, "name", "Alumni 44"), recovered44.get(0).getAlumni());
        verify(restTemplate, times(2)).getForObject("http://auth-service:8101/alumni/get/44", Object.class);
    }

    @Test
    void restTemplateHasBoundedTimeoutsWithinFiveSecondBudget() {
        FundraisingApplication app = new FundraisingApplication();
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
    void boundedExecutorRejectionCleansUpInFlightAndPreservesDonations() {
        ThreadPoolExecutor executor = (ThreadPoolExecutor) ReflectionTestUtils.getField(service, "profileLookupExecutor");
        assertNotNull(executor);
        assertEquals(4, executor.getMaximumPoolSize());
        assertInstanceOf(ArrayBlockingQueue.class, executor.getQueue());
        assertInstanceOf(ThreadPoolExecutor.AbortPolicy.class, executor.getRejectedExecutionHandler());

        ExecutorService rejectingExecutor = mock(ExecutorService.class);
        doThrow(new RejectedExecutionException("saturated")).when(rejectingExecutor).execute(any());
        ReflectionTestUtils.setField(service, "profileLookupExecutor", rejectingExecutor);

        Fundraising camp = new Fundraising();
        camp.setFundId(1L);
        Donation d = new Donation(15L, camp, 77, 500.0, LocalDate.now(), "SUCCESS", "txn_x");
        when(donationRepository.findByAlumniId(77)).thenReturn(List.of(d));

        List<Donation> res = service.getDonationsByAlumni(77);
        assertEquals(1, res.size());
        assertNull(res.get(0).getAlumni());

        ConcurrentHashMap<Integer, ?> inFlight =
                (ConcurrentHashMap<Integer, ?>) ReflectionTestUtils.getField(service, "inFlightAlumniLookups");
        assertTrue(inFlight.isEmpty());
        executor.shutdownNow();
    }
}
