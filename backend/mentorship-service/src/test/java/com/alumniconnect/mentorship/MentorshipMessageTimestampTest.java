package com.alumniconnect.mentorship;

import com.alumniconnect.mentorship.entity.MentorshipMessage;
import com.alumniconnect.mentorship.entity.MentorshipRequest;
import com.alumniconnect.mentorship.repository.MentorshipMessageRepository;
import com.alumniconnect.mentorship.repository.MentorshipRequestRepository;
import com.alumniconnect.mentorship.serviceimpl.MentorshipServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MentorshipMessageTimestampTest {

    private MentorshipRequestRepository mentorshipRepository;
    private MentorshipMessageRepository messageRepository;
    private MentorshipServiceImpl service;

    @BeforeEach
    void setUp() {
        mentorshipRepository = mock(MentorshipRequestRepository.class);
        messageRepository = mock(MentorshipMessageRepository.class);
        service = new MentorshipServiceImpl();
        ReflectionTestUtils.setField(service, "mentorshipRepository", mentorshipRepository);
        ReflectionTestUtils.setField(service, "messageRepository", messageRepository);
        ReflectionTestUtils.setField(service, "restTemplate", mock(RestTemplate.class));
        ReflectionTestUtils.setField(service, "authServiceUrl", "http://auth-service:8101");
    }

    @AfterEach
    void tearDown() {
        service.shutdownProfileExecutor();
    }

    @Test
    void sendMessageStoresUtcTimestampBoundedByUtcClockBeforeAndAfter() {
        MentorshipRequest session = new MentorshipRequest(7L, 10, 43, LocalDate.now(), "ACCEPTED", null, null, "Career chat");
        when(mentorshipRepository.findById(7L)).thenReturn(Optional.of(session));
        when(messageRepository.save(any(MentorshipMessage.class))).thenAnswer(inv -> inv.getArgument(0));

        LocalDateTime beforeUtc = LocalDateTime.now(ZoneOffset.UTC).minusSeconds(2);
        MentorshipMessage saved = service.sendMessage(7L, 10, "STUDENT", "Hello mentor");
        LocalDateTime afterUtc = LocalDateTime.now(ZoneOffset.UTC).plusSeconds(2);

        assertNotNull(saved.getTimestamp());
        assertFalse(saved.getTimestamp().isBefore(beforeUtc), "Timestamp must not be before UTC window");
        assertFalse(saved.getTimestamp().isAfter(afterUtc), "Timestamp must not be after UTC window");
    }

    @Test
    void mentorshipMessageSerializesWithExplicitUtcZSuffix() throws Exception {
        LocalDateTime utcTime = LocalDateTime.of(2026, 12, 25, 17, 31, 0, 123_000_000);
        MentorshipMessage msg = new MentorshipMessage(7L, 10, "STUDENT", 43, "ALUMNI", "Test message", utcTime);
        msg.setId(99L);

        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        String json = mapper.writeValueAsString(msg);

        assertTrue(json.contains("\"timestamp\":\"2026-12-25T17:31:00.123Z\""),
                "Serialized JSON must include explicit UTC 'Z' suffix, got: " + json);
    }
}
