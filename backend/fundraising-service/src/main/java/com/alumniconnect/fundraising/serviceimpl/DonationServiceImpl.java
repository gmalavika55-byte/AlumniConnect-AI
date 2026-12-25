package com.alumniconnect.fundraising.serviceimpl;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import jakarta.annotation.PreDestroy;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import com.alumniconnect.fundraising.entity.Donation;
import com.alumniconnect.fundraising.entity.Fundraising;
import com.alumniconnect.fundraising.exception.ResourceNotFoundException;
import com.alumniconnect.fundraising.repository.DonationRepository;
import com.alumniconnect.fundraising.repository.FundraisingRepository;
import com.alumniconnect.fundraising.service.DonationService;

@Service
public class DonationServiceImpl implements DonationService {

    @Autowired
    private DonationRepository donationRepository;

    @Autowired
    private FundraisingRepository fundraisingRepository;

    @Autowired
    private RestTemplate restTemplate;

    @Value("${auth-service.url:http://localhost:8101}")
    private String authServiceUrl;

    private static final long PROFILE_CACHE_TTL_MS = 60_000L;
    private static final long PROFILE_FETCH_TIMEOUT_MS = 5_000L;
    private static final int MAX_PROFILE_CACHE_ENTRIES = 500;

    private static final class CachedAlumniProfile {
        final Object profile;
        final long expiresAtMillis;

        CachedAlumniProfile(Object profile, long expiresAtMillis) {
            this.profile = profile;
            this.expiresAtMillis = expiresAtMillis;
        }

        boolean isFresh(long nowMillis) {
            return profile != null && nowMillis < expiresAtMillis;
        }
    }

    private final ConcurrentHashMap<Integer, CachedAlumniProfile> alumniProfileCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, CompletableFuture<Object>> inFlightAlumniLookups = new ConcurrentHashMap<>();
    private final ExecutorService profileLookupExecutor = new ThreadPoolExecutor(
            2,
            4,
            60L,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32),
            runnable -> {
                Thread t = new Thread(runnable, "fundraising-profile-lookup");
                t.setDaemon(true);
                return t;
            },
            new ThreadPoolExecutor.AbortPolicy());

    @PreDestroy
    public void shutdownProfileLookupExecutor() {
        profileLookupExecutor.shutdownNow();
    }

    private String authUrl(String path) {
        String base = authServiceUrl == null ? "" : authServiceUrl.trim().replaceAll("/+$", "");
        return base + path;
    }

    @Override
    @Transactional
    public Donation processDonation(Donation donation) {
        // 1. Validate donation input
        if (donation == null) {
            throw new IllegalArgumentException("Donation payload must not be null.");
        }
        if (donation.getAmount() == null || donation.getAmount() <= 0) {
            throw new IllegalArgumentException("Donation amount must be greater than 0.");
        }
        if (donation.getAlumniId() == null) {
            throw new IllegalArgumentException("Alumni ID must be specified.");
        }

        // 2. Validate campaign existence
        if (donation.getFundraising() == null || donation.getFundraising().getFundId() == null) {
            throw new IllegalArgumentException("Campaign ID must be specified.");
        }
        Long fundId = donation.getFundraising().getFundId();
        Fundraising fundraising = fundraisingRepository.findById(fundId)
                .orElseThrow(() -> new ResourceNotFoundException("Fundraising campaign not found with ID: " + fundId));

        // 3. Validate campaign status
        String status = fundraising.getStatus();
        if (status != null && ("CLOSED".equalsIgnoreCase(status) || "COMPLETED".equalsIgnoreCase(status))) {
            throw new IllegalArgumentException("This campaign is closed and no longer accepting donations.");
        }

        // 4. Validate deadline
        if (fundraising.getEndDate() != null && LocalDate.now().isAfter(fundraising.getEndDate())) {
            throw new IllegalArgumentException("The deadline for this campaign has passed.");
        }

        // 5. Validate target reached & remaining target
        BigDecimal target = fundraising.getTargetAmount() != null ? fundraising.getTargetAmount() : BigDecimal.ZERO;
        BigDecimal currentCollected = fundraising.getCollectedAmount() != null ? fundraising.getCollectedAmount() : BigDecimal.ZERO;

        if (target.compareTo(BigDecimal.ZERO) > 0 && currentCollected.compareTo(target) >= 0) {
            throw new IllegalArgumentException("Target amount for this campaign has already been reached.");
        }

        BigDecimal donationAmt = BigDecimal.valueOf(donation.getAmount());
        if (target.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal remaining = target.subtract(currentCollected);
            if (donationAmt.compareTo(remaining) > 0) {
                throw new IllegalArgumentException("Donation amount exceeds remaining target of ₹" + remaining + ".");
            }
        }

        // 6. Update campaign collected amount & auto-complete if target reached
        BigDecimal newCollected = currentCollected.add(donationAmt);
        fundraising.setCollectedAmount(newCollected);
        if (target.compareTo(BigDecimal.ZERO) > 0 && newCollected.compareTo(target) >= 0) {
            fundraising.setStatus("COMPLETED");
        }
        fundraisingRepository.save(fundraising);

        // 7. Persist donation
        if (donation.getDonationDate() == null) {
            donation.setDonationDate(LocalDate.now());
        }
        if (donation.getPaymentStatus() == null || donation.getPaymentStatus().trim().isEmpty()) {
            donation.setPaymentStatus("SUCCESS");
        }
        donation.setFundraising(fundraising);

        Donation saved = donationRepository.save(donation);
        hydrateUserProfiles(saved);

        // Send ADMIN notification for donation
        try {
            java.util.Map<String, Object> adminNotifPayload = new java.util.HashMap<>();
            adminNotifPayload.put("userId", saved.getDonationId());
            adminNotifPayload.put("userType", "ADMIN");
            adminNotifPayload.put("title", "Donation Received");
            adminNotifPayload.put("message", "A new donation of ₹" + saved.getAmount() + " has been successfully received.");
            adminNotifPayload.put("notificationDate", java.time.LocalDateTime.now().toString());
            adminNotifPayload.put("status", "UNREAD");

            restTemplate.postForObject(authUrl("/notification/add"), adminNotifPayload, Object.class);
        } catch (Exception e) {}

        return saved;
    }

    @Override
    public List<Donation> getDonationsByCampaign(Long fundId) {
        List<Donation> list = donationRepository.findByFundraisingFundId(fundId);
        hydrateDonationsBatch(list);
        return list;
    }

    @Override
    public List<Donation> getDonationsByAlumni(Integer alumniId) {
        List<Donation> list = donationRepository.findByAlumniId(alumniId);
        if (list.isEmpty() || alumniId == null) {
            return list;
        }
        Object alumni = getCachedAlumniProfile(alumniId);
        for (Donation d : list) {
            d.setAlumni(alumni);
        }
        return list;
    }

    private Object getCachedAlumniProfile(Integer alumniId) {
        long now = System.currentTimeMillis();
        CachedAlumniProfile cached = alumniProfileCache.get(alumniId);
        if (cached != null && cached.isFresh(now)) {
            return cached.profile;
        }

        CompletableFuture<Object> created = new CompletableFuture<>();
        CompletableFuture<Object> existing = inFlightAlumniLookups.putIfAbsent(alumniId, created);
        CompletableFuture<Object> targetFuture = existing != null ? existing : created;

        if (existing == null) {
            try {
                profileLookupExecutor.execute(() -> {
                    if (created.isDone()) {
                        inFlightAlumniLookups.remove(alumniId, created);
                        return;
                    }
                    try {
                        Object fetched = restTemplate.getForObject(authUrl("/alumni/get/" + alumniId), Object.class);
                        if (fetched != null) {
                            if (alumniProfileCache.size() >= MAX_PROFILE_CACHE_ENTRIES) {
                                long cleanupNow = System.currentTimeMillis();
                                alumniProfileCache.entrySet().removeIf(entry -> !entry.getValue().isFresh(cleanupNow));
                                if (alumniProfileCache.size() >= MAX_PROFILE_CACHE_ENTRIES) {
                                    alumniProfileCache.clear();
                                }
                            }
                            alumniProfileCache.put(
                                    alumniId,
                                    new CachedAlumniProfile(fetched, System.currentTimeMillis() + PROFILE_CACHE_TTL_MS));
                        }
                        created.complete(fetched);
                    } catch (Exception e) {
                        System.err.println("[DonationService] Failed fetching alumni " + alumniId + ": " + e.getMessage());
                        created.complete(null);
                    } finally {
                        inFlightAlumniLookups.remove(alumniId, created);
                    }
                });
            } catch (Exception submitErr) {
                inFlightAlumniLookups.remove(alumniId, created);
                created.complete(null);
            }
        }

        try {
            return targetFuture.get(PROFILE_FETCH_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            inFlightAlumniLookups.remove(alumniId, targetFuture);
            targetFuture.complete(null);
            return null;
        } catch (Exception e) {
            inFlightAlumniLookups.remove(alumniId, targetFuture);
            targetFuture.complete(null);
            return null;
        }
    }

    @Override
    public List<Donation> getAllDonations() {
        List<Donation> list = donationRepository.findAll();
        hydrateDonationsBatch(list);
        return list;
    }

    private void hydrateDonationsBatch(List<Donation> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        java.util.Map<Integer, Object> alumniMap = new java.util.HashMap<>();
        try {
            Object[] alumniArr = restTemplate.getForObject(authUrl("/alumni/getall"), Object[].class);
            if (alumniArr != null) {
                for (Object obj : alumniArr) {
                    if (obj instanceof java.util.Map<?, ?> m && m.get("alumniId") instanceof Number num) {
                        alumniMap.put(num.intValue(), obj);
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("[DonationService] Failed batch alumni fetch from auth-service: " + e.getMessage());
        }

        for (Donation donation : list) {
            if (donation.getAlumniId() != null) {
                if (alumniMap.containsKey(donation.getAlumniId())) {
                    donation.setAlumni(alumniMap.get(donation.getAlumniId()));
                } else if (alumniMap.isEmpty()) {
                    hydrateUserProfiles(donation);
                }
            }
        }
    }

    private void hydrateUserProfiles(Donation donation) {
        if (donation.getAlumniId() != null) {
            try {
                Object alumni = restTemplate.getForObject(
                        authUrl("/alumni/get/" + donation.getAlumniId()), Object.class);
                donation.setAlumni(alumni);
            } catch (Exception e) {
                System.err.println("[DonationService] Failed fetching alumni " + donation.getAlumniId() + ": " + e.getMessage());
                donation.setAlumni(null);
            }
        }
    }
}
