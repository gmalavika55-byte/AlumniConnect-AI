import React, { createContext, useContext, useState, useEffect, useRef, useCallback } from 'react';
import api from '../services/api';

// ────────────────────────────────────────────
// TRANSLATION OBJECT  (English ↔ Tamil)
// ────────────────────────────────────────────
const translations = {
  dashboard: { english: 'Dashboard', tamil: 'டாஷ்போர்டு' },
  myProfile: { english: 'My Profile', tamil: 'என் சுயவிவரம்' },
  events: { english: 'Events', tamil: 'நிகழ்வுகள்' },
  myEvents: { english: 'My Events', tamil: 'என் நிகழ்வுகள்' },
  career: { english: 'Career', tamil: 'தொழில்' },
  mentorships: { english: 'Mentorships', tamil: 'வழிகாட்டுதல்கள்' },
  mentorshipRequests: { english: 'Mentorship Requests', tamil: 'வழிகாட்டுதல் கோரிக்கைகள்' },
  fundraising: { english: 'Fundraising', tamil: 'நிதி திரட்டல்' },
  settings: { english: 'Settings', tamil: 'அமைப்புகள்' },
  logout: { english: 'Logout', tamil: 'வெளியேறு' },
  uploadResume: { english: 'Upload Resume', tamil: 'சுருக்கம் பதிவேற்று' },
  editProfile: { english: 'Edit Profile', tamil: 'சுயவிவரம் திருத்து' },
  addSkill: { english: 'Add Skill', tamil: 'திறன் சேர்' },
  addCertificate: { english: 'Add Certificate', tamil: 'சான்றிதழ் சேர்' },
  requestMentorship: { english: 'Request Mentorship', tamil: 'வழிகாட்டுதல் கோரு' },
  viewProfile: { english: 'View Profile', tamil: 'சுயவிவரம் பார்' },
  registerEvent: { english: 'Register', tamil: 'பதிவு' },
  saveChanges: { english: 'Save Changes', tamil: 'மாற்றங்கள் சேமி' },
  cancel: { english: 'Cancel', tamil: 'ரத்துசெய்' },
  language: { english: 'Language', tamil: 'மொழி' },
  theme: { english: 'Theme', tamil: 'தீம்' },
  appearance: { english: 'Appearance & Language', tamil: 'தோற்றம் & மொழி' },
  notifications: { english: 'Notifications', tamil: 'அறிவிப்புகள்' },
  security: { english: 'Account & Security', tamil: 'கணக்கு & பாதுகாப்பு' },
  privacy: { english: 'Privacy & Visibility', tamil: 'தனியுரிமை & தெரிவுநிலை' },
  userManagement: { english: 'User Management', tamil: 'பயனர் மேலாண்மை' },
  studentManagement: { english: 'Student Management', tamil: 'மாணவர் மேலாண்மை' },
  alumniManagement: { english: 'Alumni Management', tamil: 'முன்னாள் மாணவர் மேலாண்மை' },
  mentorshipManagement: { english: 'Mentorship Management', tamil: 'வழிகாட்டுதல் மேலாண்மை' },
  eventManagement: { english: 'Event Management', tamil: 'நிகழ்வு மேலாண்மை' },
  fundraisingManagement: { english: 'Fundraising Management', tamil: 'நிதி திரட்டல் மேலாண்மை' },
  reports: { english: 'Reports', tamil: 'அறிக்கைகள்' },
  analytics: { english: 'Analytics', tamil: 'பகுப்பாய்வு' },
  reportsAnalytics: { english: 'Reports & Analytics', tamil: 'அறிக்கைகள் & பகுப்பாய்வு' },
  settingsRoles: { english: 'Settings & Roles', tamil: 'அமைப்புகள் & பாத்திரங்கள்' },
};

// ────────────────────────────────────────────
// CONTEXT CREATION
// ────────────────────────────────────────────
const AppContext = createContext(null);

export const useAppContext = () => {
  const ctx = useContext(AppContext);
  if (!ctx) throw new Error('useAppContext must be used inside AppProvider');
  return ctx;
};

// ────────────────────────────────────────────
// HELPER: translate a key
// ────────────────────────────────────────────
export const useTranslation = () => {
  const { language } = useAppContext();
  const t = (key) => {
    const entry = translations[key];
    if (!entry) return key;
    return language === 'Tamil' ? entry.tamil : entry.english;
  };
  return { t, language };
};

const PASSIVE_REFRESH_COOLDOWN_MS = 30000;
const SINGLE_TASK_COLD_START_DELAY_MS = 4000;
const MAX_RETRY_AFTER_MS = 120000;

const getAuthIdentity = () => {
  const token = localStorage.getItem('alumni_auth_token');
  const userStr = localStorage.getItem('alumni_user_data');
  if (!token || !userStr) return null;

  try {
    const user = JSON.parse(userStr);
    const userRole = user?.role ? String(user.role).toLowerCase() : '';
    const userId = user?.studentId || user?.alumniId || user?.adminId || user?.id || user?.userId || '';
    return {
      token,
      user,
      userRole,
      userId,
      userKey: `${userRole}:${userId}:${token}`
    };
  } catch {
    return null;
  }
};

const getRetryAfterMs = (error) => {
  const headers = error?.response?.headers;
  if (!headers) return 0;

  const raw = typeof headers.get === 'function'
    ? headers.get('retry-after')
    : (headers['retry-after'] ?? headers['Retry-After']);

  if (!raw) return 0;
  const trimmed = String(raw).trim();
  const seconds = Number(trimmed);
  if (!Number.isNaN(seconds) && seconds >= 0) {
    return Math.min(seconds * 1000, MAX_RETRY_AFTER_MS);
  }

  const parsedDate = Date.parse(trimmed);
  if (!Number.isNaN(parsedDate)) {
    return Math.max(0, Math.min(parsedDate - Date.now(), MAX_RETRY_AFTER_MS));
  }
  return 0;
};

// Only retry explicit gateway/Render cold-start responses (502/503/504) per endpoint;
// never retry 429 or ERR_NETWORK (CORS-blocked edge 429s appear as ERR_NETWORK).
const isSingleTaskColdStartRetryable = (error) => {
  if (!error) return false;
  if (error.name === 'CanceledError' || error.name === 'AbortError' || error.code === 'ERR_CANCELED') {
    return false;
  }
  const status = error.response?.status;
  return status === 502 || status === 503 || status === 504;
};

// ────────────────────────────────────────────
// PROVIDER
// ────────────────────────────────────────────
export const AppProvider = ({ children }) => {
  const [theme, setThemeState] = useState(
    () => {
      const saved = localStorage.getItem('alumniConnectTheme');
      if (saved) return saved.toLowerCase();
      const legacy = localStorage.getItem('ac_theme');
      if (legacy) return legacy.toLowerCase();
      return 'light';
    }
  );
  const [language, setLanguageState] = useState(
    () => localStorage.getItem('ac_language') || 'English'
  );
  const [searchQuery, setSearchQuery] = useState('');

  // Centralized states loaded from backend (or fallback to empty lists)
  const [mentors, setMentors] = useState([]);
  const [events, setEvents] = useState([]);
  const [requests, setRequests] = useState([]);
  const [activeMentorships, setActiveMentorships] = useState([]);
  const [meetingsHistory, setMeetingsHistory] = useState([]);

  // Centralized states for notifications (shared, filtered per role)
  const [alumniNotifications, setAlumniNotifications] = useState([]);
  const [studentNotifications, setStudentNotifications] = useState([]);

  // Centralized states for alumni mentorship requests and donations
  const [alumniRequests, setAlumniRequests] = useState([]);
  const [alumniDonations, setAlumniDonations] = useState(0);
  const [loading, setLoading] = useState(true);

  const inFlightPromiseRef = useRef(null);
  const inFlightForcePromiseRef = useRef(null);
  const lastFetchedAtRef = useRef(0);
  const rateLimitUntilRef = useRef(0);
  const lastUserKeyRef = useRef(null);
  const sessionVersionRef = useRef(0);
  const retryTimersRef = useRef(new Set());
  const mentorsRef = useRef([]);
  const eventsRef = useRef([]);
  const studentPrefRef = useRef(null);

  const clearRetryTimers = useCallback(() => {
    retryTimersRef.current.forEach((timerId) => clearTimeout(timerId));
    retryTimersRef.current.clear();
  }, []);

  const resetCacheAndState = useCallback(() => {
    sessionVersionRef.current += 1;
    clearRetryTimers();
    inFlightPromiseRef.current = null;
    inFlightForcePromiseRef.current = null;
    lastFetchedAtRef.current = 0;
    rateLimitUntilRef.current = 0;
    lastUserKeyRef.current = null;
    mentorsRef.current = [];
    eventsRef.current = [];
    studentPrefRef.current = null;
    setMentors([]);
    setEvents([]);
    setRequests([]);
    setActiveMentorships([]);
    setMeetingsHistory([]);
    setAlumniNotifications([]);
    setStudentNotifications([]);
    setAlumniRequests([]);
    setAlumniDonations(0);
    setLoading(false);
  }, [clearRetryTimers]);

  // Clear retry timers on unmount
  useEffect(() => {
    return () => {
      clearRetryTimers();
    };
  }, [clearRetryTimers]);

  const recordRateLimitIfNeeded = useCallback((error) => {
    const status = error?.response?.status;
    if (status === 429) {
      const retryAfterMs = getRetryAfterMs(error);
      const cooldownMs = retryAfterMs > 0 ? retryAfterMs : PASSIVE_REFRESH_COOLDOWN_MS;
      rateLimitUntilRef.current = Math.max(rateLimitUntilRef.current, Date.now() + cooldownMs);
      return;
    }
    if (!error?.response && error?.code === 'ERR_NETWORK') {
      rateLimitUntilRef.current = Math.max(rateLimitUntilRef.current, Date.now() + PASSIVE_REFRESH_COOLDOWN_MS);
    }
  }, []);

  const waitForRetryDelay = useCallback((delayMs, fetchSessionVersion) => {
    return new Promise((resolve) => {
      const timerId = setTimeout(() => {
        retryTimersRef.current.delete(timerId);
        resolve(sessionVersionRef.current === fetchSessionVersion);
      }, delayMs);
      retryTimersRef.current.add(timerId);
    });
  }, []);

  const runSingleEndpointWithColdStartRetry = useCallback(async (requestFn, fetchSessionVersion) => {
    try {
      return await requestFn();
    } catch (err) {
      recordRateLimitIfNeeded(err);
      if (
        !isSingleTaskColdStartRetryable(err) ||
        sessionVersionRef.current !== fetchSessionVersion ||
        Date.now() < rateLimitUntilRef.current
      ) {
        throw err;
      }

      const retryAfterMs = getRetryAfterMs(err);
      const delayMs = retryAfterMs > 0
        ? Math.max(SINGLE_TASK_COLD_START_DELAY_MS, retryAfterMs)
        : SINGLE_TASK_COLD_START_DELAY_MS;

      const stillActive = await waitForRetryDelay(delayMs, fetchSessionVersion);
      if (!stillActive || Date.now() < rateLimitUntilRef.current) {
        throw err;
      }

      try {
        return await requestFn();
      } catch (retryErr) {
        recordRateLimitIfNeeded(retryErr);
        throw retryErr;
      }
    }
  }, [recordRateLimitIfNeeded, waitForRetryDelay]);

  const executeBackendFetch = useCallback(async (auth) => {
    const { userRole, userId, userKey } = auth;
    lastUserKeyRef.current = userKey;
    const fetchSessionVersion = sessionVersionRef.current;

    if (lastFetchedAtRef.current === 0) {
      setLoading(true);
    }

    // 1. Fetch Alumni Sub-task
    const fetchAlumniTask = async () => {
      try {
        const alumniRes = await runSingleEndpointWithColdStartRetry(
          () => api.get('/alumni/getall'),
          fetchSessionVersion
        );
        if (sessionVersionRef.current !== fetchSessionVersion) return { success: false };

        const allAlumni = alumniRes.data || [];
        const mappedMentors = allAlumni.map(a => ({
          id: a.alumniId,
          name: a.name,
          avatar: a.name ? a.name.split(' ').map(n => n[0]).join('').toUpperCase() : 'A',
          match: '95% match',
          role: a.designation || 'Software Engineer',
          company: a.currentCompany || 'Independent',
          skills: a.skills ? a.skills.split(',').map(s => s.trim()) : [],
          batch: a.batch || 'N/A',
          rating: 4.8,
          bio: a.currentCompany ? `Alumni (Class of ${a.batch}). Specialized in ${a.skills || 'Engineering'}.` : 'Alumni Connect Member',
          availableForMentorship: a.availableForMentorship,
          email: a.email,
          mobile: a.mobile,
          department: a.department,
          location: a.location,
          linkedin: a.linkedin
        }));
        mentorsRef.current = mappedMentors;
        setMentors(mappedMentors);
        return { success: true, mentors: mappedMentors };
      } catch (err) {
        console.warn('Alumni fetch failed (preserving existing data):', err.message);
        return { success: false };
      }
    };

    // 2. Fetch Events Sub-task (events & user registrations isolated so partial failures preserve existing data)
    const fetchEventsTask = async () => {
      try {
        const eventsPromise = runSingleEndpointWithColdStartRetry(
          () => api.get('/event/getall'),
          fetchSessionVersion
        );

        const shouldFetchRegs = (userRole === 'student' || userRole === 'alumni') && Boolean(userId);
        const type = userRole === 'student' ? 'student' : 'alumni';
        const regsPromise = shouldFetchRegs
          ? runSingleEndpointWithColdStartRetry(
              () => api.get(`/event/registrations/user/${type}/${userId}`),
              fetchSessionVersion
            )
          : Promise.resolve(null);

        const [eventsOutcome, regsOutcome] = await Promise.allSettled([eventsPromise, regsPromise]);
        if (sessionVersionRef.current !== fetchSessionVersion) return { success: false };

        let registeredEventIds = null;
        if (shouldFetchRegs) {
          if (regsOutcome.status === 'fulfilled' && regsOutcome.value) {
            registeredEventIds = (regsOutcome.value.data || [])
              .map(r => r.eventId || (r.event ? r.event.eventId : null))
              .filter(Boolean);
          } else if (regsOutcome.status === 'rejected') {
            console.warn("Error loading user event registrations (preserving existing state):", regsOutcome.reason?.message);
          }
        } else {
          registeredEventIds = [];
        }

        if (eventsOutcome.status !== 'fulfilled') {
          console.warn("Event fetch failed (preserving existing data):", eventsOutcome.reason?.message);
          return { success: false };
        }

        const allEvents = eventsOutcome.value.data || [];
        const previousRegisteredIds = new Set(
          (eventsRef.current || []).filter(ev => ev.registered).map(ev => ev.id)
        );
        const effectiveRegisteredSet = registeredEventIds !== null
          ? new Set(registeredEventIds)
          : previousRegisteredIds;

        const mappedEvents = allEvents.map(e => {
          const dateObj = e.eventDate ? new Date(e.eventDate) : new Date();
          const months = ['JAN', 'FEB', 'MAR', 'APR', 'MAY', 'JUN', 'JUL', 'AUG', 'SEP', 'OCT', 'NOV', 'DEC'];
          return {
            id: e.eventId,
            title: e.title,
            category: e.category || 'General',
            dayNum: String(dateObj.getDate()),
            monthStr: months[dateObj.getMonth()],
            time: `${e.startTime || '10:00 AM'} - ${e.endTime || '12:00 PM'}`,
            startTime: e.startTime,
            endTime: e.endTime,
            venue: e.venue || 'Virtual',
            registered: effectiveRegisteredSet.has(e.eventId),
            speaker: e.organizer || 'Guest Speaker',
            description: e.description || '',
            eventDate: e.eventDate,
            organizer: e.organizer,
            createdByType: e.createdByType,
            status: e.status || 'UPCOMING',
            audience: e.audience || 'BOTH',
            maxParticipants: e.maxParticipants,
            registeredCount: e.registeredCount
          };
        });

        const uniqueEvents = [];
        const seenIds = new Set();
        for (const ev of mappedEvents) {
          if (ev.id && !seenIds.has(ev.id)) {
            seenIds.add(ev.id);
            uniqueEvents.push(ev);
          }
        }
        eventsRef.current = uniqueEvents;
        setEvents(uniqueEvents);
        return { success: true };
      } catch (err) {
        console.warn("Event fetch failed (preserving existing data):", err.message);
        return { success: false };
      }
    };

    // 3. Fetch Mentorships Sub-task
    const fetchMentorshipTask = async (currentMentors) => {
      try {
        const mentorshipsRes = await runSingleEndpointWithColdStartRetry(
          () => api.get('/mentorship/getall'),
          fetchSessionVersion
        );
        if (sessionVersionRef.current !== fetchSessionVersion) return { success: false };

        const allMentorships = mentorshipsRes.data || [];

        const userRequests = allMentorships.filter(m => {
          if (userRole === 'student') return String(m.studentId) === String(userId);
          if (userRole === 'alumni') return String(m.alumniId) === String(userId);
          return true;
        });

        const mentorList = currentMentors || mentorsRef.current || [];
        const formattedRequests = userRequests.map(r => {
          const m = mentorList.find(mt => String(mt.id) === String(r.alumniId)) || {};
          return {
            id: r.requestId,
            mentorId: r.alumniId,
            mentorName: r.alumni?.name || m.name || 'Alumni Mentor',
            role: r.alumni?.designation || m.role || 'Professional',
            company: r.alumni?.currentCompany || m.company || 'Enterprise',
            date: r.requestDate ? new Date(r.requestDate).toLocaleDateString() : 'N/A',
            status: r.status ? r.status.toUpperCase() : 'PENDING',
            studentId: r.studentId,
            studentName: r.student?.name || 'Student Name',
            topic: r.remarks || 'General Guidance',
            remarks: r.remarks,
            meetingDate: r.meetingDate,
            meetingLink: r.meetingLink
          };
        });

        setRequests(formattedRequests);
        setActiveMentorships(formattedRequests.filter(r => r.status === 'ACCEPTED'));
        setMeetingsHistory(formattedRequests.filter(r => (r.status || '').toUpperCase() === 'COMPLETED'));

        if (userRole === 'alumni') {
          const formattedAlumniRequests = allMentorships
            .filter(m => String(m.alumniId) === String(userId))
            .map(r => ({
              id: r.requestId,
              studentId: r.studentId,
              studentName: r.student?.name || 'Student Name',
              registerNumber: r.student?.registerNo || 'N/A',
              dept: r.student?.department || 'N/A',
              semester: r.student?.yearOfStudy ? `Year ${r.student.yearOfStudy}` : 'N/A',
              cgpa: r.student?.cgpa || 'N/A',
              matchPct: '95% MATCH',
              topic: r.remarks || 'General Guidance',
              careerGoal: r.student?.careerGoal || 'Seeking mentorship',
              skills: r.student?.skills ? r.student.skills.split(',').map(s => s.trim()) : [],
              status: r.status ? r.status.toUpperCase() : 'PENDING',
              requestDate: r.requestDate ? new Date(r.requestDate).toLocaleDateString() : 'N/A',
              completionDate: r.requestDate ? new Date(r.requestDate).toLocaleDateString() : 'N/A'
            }));
          setAlumniRequests(formattedAlumniRequests);
        }
        return { success: true };
      } catch (err) {
        console.warn('Mentorship fetch failed (preserving existing data):', err.message);
        return { success: false };
      }
    };

    // 4. Fetch Donations Sub-task
    const fetchDonationsTask = async () => {
      if (userRole !== 'alumni' || !userId) return { success: true };
      try {
        const donationsRes = await runSingleEndpointWithColdStartRetry(
          () => api.get(`/fundraising/donations/alumni/${userId}`),
          fetchSessionVersion
        );
        if (sessionVersionRef.current !== fetchSessionVersion) return { success: false };

        const list = donationsRes.data || [];
        const total = list.reduce((sum, d) => sum + (d.amount || 0), 0);
        setAlumniDonations(total);
        return { success: true };
      } catch (err) {
        console.warn("Donations fetch failed (preserving existing data):", err.message);
        return { success: false };
      }
    };

    // 5. Fetch Notifications Sub-task
    const fetchNotificationsTask = async () => {
      try {
        let studentPref = studentPrefRef.current;
        if (userRole === 'student' && userId) {
          try {
            const studentRes = await runSingleEndpointWithColdStartRetry(
              () => api.get(`/student/get/${userId}`),
              fetchSessionVersion
            );
            if (sessionVersionRef.current !== fetchSessionVersion) return { success: false };
            if (studentRes.data?.notificationPref) {
              studentPref = JSON.parse(studentRes.data.notificationPref);
              studentPrefRef.current = studentPref;
            }
          } catch (err) {
            console.warn("Student pref fetch failed (preserving cached prefs):", err.message);
          }
        }

        let notificationEndpoint = null;
        if (userRole === 'admin') {
          notificationEndpoint = '/admin/notifications';
        } else if ((userRole === 'student' || userRole === 'alumni') && userId) {
          notificationEndpoint = `/notification/user/${userRole.toUpperCase()}/${userId}`;
        }

        if (!notificationEndpoint) {
          return { success: false };
        }

        const notificationsRes = await runSingleEndpointWithColdStartRetry(
          () => api.get(notificationEndpoint),
          fetchSessionVersion
        );
        if (sessionVersionRef.current !== fetchSessionVersion) return { success: false };

        const list = notificationsRes.data || [];
        const mapNotification = n => ({
          id: n.notificationId,
          category: n.title || 'System',
          title: n.title || 'Notification',
          desc: n.message || '',
          time: n.notificationDate ? new Date(n.notificationDate).toLocaleDateString() : 'Just now',
          read: n.status === 'READ'
        });
        const myNotifications = list.filter(n => {
          const nType = n.userType ? String(n.userType).toUpperCase() : '';
          if (userRole === 'admin') {
            return nType === 'ADMIN';
          }
          const matchesUser = String(n.userId) === String(userId);
          const matchesRole = nType === userRole.toUpperCase();
          return matchesUser && matchesRole;
        }).map(mapNotification)
          .sort((a, b) => b.id - a.id);

        const filteredMyNotifications = myNotifications.filter(n => {
          if (userRole !== 'student' || !studentPref) return true;
          const allDisabled = studentPref.mentorship === false && studentPref.events === false && studentPref.career === false;
          if (allDisabled) return false;

          const titleLower = (n.title || '').toLowerCase();
          const descLower = (n.desc || '').toLowerCase();
          if (studentPref.mentorship === false && (titleLower.includes('mentorship') || titleLower.includes('session') || titleLower.includes('mentor') || descLower.includes('mentorship') || descLower.includes('session') || descLower.includes('mentor'))) {
            return false;
          }
          if (studentPref.events === false && (titleLower.includes('event') || titleLower.includes('webinar') || titleLower.includes('hackathon') || descLower.includes('event') || descLower.includes('webinar') || descLower.includes('hackathon'))) {
            return false;
          }
          if (studentPref.career === false && (titleLower.includes('career') || titleLower.includes('job') || titleLower.includes('internship') || descLower.includes('career') || descLower.includes('job') || descLower.includes('internship'))) {
            return false;
          }
          return true;
        });

        if (userRole === 'alumni') {
          setAlumniNotifications(myNotifications);
        } else if (userRole === 'student') {
          setStudentNotifications(filteredMyNotifications);
          setAlumniNotifications([]);
        } else {
          setAlumniNotifications(myNotifications);
        }
        return { success: true };
      } catch (err) {
        console.warn("Notifications fetch failed (preserving existing data):", err.message);
        return { success: false };
      }
    };

    // Execute sub-tasks in parallel via Promise.allSettled; each individual endpoint handles at most 1 cold-start retry
    await Promise.allSettled([
      fetchAlumniTask().then(r => fetchMentorshipTask(r?.mentors)),
      fetchEventsTask(),
      fetchDonationsTask(),
      fetchNotificationsTask()
    ]);

    if (sessionVersionRef.current === fetchSessionVersion) {
      lastFetchedAtRef.current = Date.now();
      setLoading(false);
    }
  }, [runSingleEndpointWithColdStartRetry]);

  const fetchBackendData = useCallback((options = {}) => {
    const force = typeof options === 'boolean' ? options : Boolean(options?.force);
    const auth = getAuthIdentity();
    if (!auth) {
      resetCacheAndState();
      return Promise.resolve({ skipped: true, reason: 'unauthenticated' });
    }

    if (lastUserKeyRef.current && lastUserKeyRef.current !== auth.userKey) {
      resetCacheAndState();
    }

    const now = Date.now();
    if (!force) {
      if (inFlightPromiseRef.current) {
        return inFlightPromiseRef.current;
      }
      if (rateLimitUntilRef.current > now) {
        return Promise.resolve({ skipped: true, reason: 'rate_limited' });
      }
      if (lastFetchedAtRef.current > 0 && now - lastFetchedAtRef.current < PASSIVE_REFRESH_COOLDOWN_MS) {
        return Promise.resolve({ skipped: true, reason: 'cooldown' });
      }
    } else {
      if (inFlightForcePromiseRef.current) {
        return inFlightForcePromiseRef.current;
      }
      if (inFlightPromiseRef.current) {
        const queuedVersion = sessionVersionRef.current;
        const queuedForce = inFlightPromiseRef.current
          .catch(() => null)
          .then(() => {
            if (sessionVersionRef.current !== queuedVersion) {
              return { skipped: true, reason: 'session_changed' };
            }
            const latestAuth = getAuthIdentity();
            if (!latestAuth) {
              resetCacheAndState();
              return { skipped: true, reason: 'unauthenticated' };
            }
            const p = executeBackendFetch(latestAuth).finally(() => {
              if (inFlightPromiseRef.current === p) {
                inFlightPromiseRef.current = null;
              }
            });
            inFlightPromiseRef.current = p;
            return p;
          })
          .finally(() => {
            if (inFlightForcePromiseRef.current === queuedForce) {
              inFlightForcePromiseRef.current = null;
            }
          });
        inFlightForcePromiseRef.current = queuedForce;
        return queuedForce;
      }
    }

    const runPromise = executeBackendFetch(auth).finally(() => {
      if (inFlightPromiseRef.current === runPromise) {
        inFlightPromiseRef.current = null;
      }
    });
    inFlightPromiseRef.current = runPromise;
    return runPromise;
  }, [executeBackendFetch, resetCacheAndState]);

  const markNotificationAsRead = async (notifId) => {
    try {
      const res = await api.get(`/notification/get/${notifId}`);
      const notifObj = res.data;
      if (notifObj && notifObj.status !== 'READ') {
        notifObj.status = 'READ';
        await api.put('/notification/update', notifObj);
        await fetchBackendData({ force: true });
      }
    } catch (err) {
      console.error('Error marking notification as read:', err);
    }
  };

  const markAllNotificationsAsRead = async (notifsList) => {
    try {
      const unread = (notifsList || []).filter(n => !n.read);
      for (const n of unread) {
        try {
          const res = await api.get(`/notification/get/${n.id}`);
          const notifObj = res.data;
          if (notifObj && notifObj.status !== 'READ') {
            notifObj.status = 'READ';
            await api.put('/notification/update', notifObj);
          }
        } catch (e) {
          console.error('Error updating notification:', e);
        }
      }
      await fetchBackendData({ force: true });
    } catch (err) {
      console.error('Error marking all notifications as read:', err);
    }
  };

  const setTheme = (val) => {
    if (!val) return;
    const normalized = val.toLowerCase();
    setThemeState(normalized);
    localStorage.setItem('alumniConnectTheme', normalized);
  };

  const setLanguage = (val) => {
    setLanguageState(val);
    localStorage.setItem('ac_language', val);
  };

  // Apply dark / light class to <html> element
  useEffect(() => {
    const root = document.documentElement;
    if (theme === 'dark') {
      root.setAttribute('data-theme', 'dark');
    } else {
      root.removeAttribute('data-theme');
    }
  }, [theme]);

  // Reset cached/in-flight state on logout or user change
  useEffect(() => {
    const handleAuthChange = (event) => {
      const action = event?.detail?.action;
      if (action === 'logout') {
        resetCacheAndState();
        return;
      }
      const nextAuth = getAuthIdentity();
      if (!nextAuth || (lastUserKeyRef.current && lastUserKeyRef.current !== nextAuth.userKey)) {
        resetCacheAndState();
      }
    };

    const handleStorageChange = (event) => {
      if (event.key === 'alumni_auth_token' || event.key === 'alumni_user_data') {
        handleAuthChange();
      }
    };

    window.addEventListener('alumni-auth-changed', handleAuthChange);
    window.addEventListener('storage', handleStorageChange);
    return () => {
      window.removeEventListener('alumni-auth-changed', handleAuthChange);
      window.removeEventListener('storage', handleStorageChange);
    };
  }, [resetCacheAndState]);

  // Load backend data immediately when authenticated on mount
  useEffect(() => {
    fetchBackendData();
  }, [fetchBackendData]);

  return (
    <AppContext.Provider value={{
      theme, setTheme,
      language, setLanguage,
      searchQuery, setSearchQuery,
      mentors, setMentors,
      events, setEvents,
      requests, setRequests,
      activeMentorships, setActiveMentorships,
      meetingsHistory, setMeetingsHistory,
      alumniNotifications, setAlumniNotifications,
      studentNotifications, setStudentNotifications,
      alumniRequests, setAlumniRequests,
      alumniDonations, setAlumniDonations,
      markNotificationAsRead,
      markAllNotificationsAsRead,
      translations,
      loading,
      refreshData: fetchBackendData
    }}>
      {children}
    </AppContext.Provider>
  );
};
