import React, { useState, useEffect } from 'react';
import { message, Tag, Modal, Spin } from 'antd';
import {
  FiUsers, FiCalendar, FiVideo, FiMessageSquare, FiStar,
  FiClock, FiCheckCircle, FiRefreshCw, FiXCircle, FiCheck, FiArrowRight, FiCpu, FiZap, FiCheckSquare
} from 'react-icons/fi';
import { useNavigate, useLocation } from 'react-router-dom';
import { StudentLayout } from '../components/student/StudentLayout';
import { RequestMentorshipModal } from '../components/student/RequestMentorshipModal';
import { JoinMeetingModal } from '../components/student/JoinMeetingModal';
import { LeaveFeedbackModal } from '../components/student/LeaveFeedbackModal';
import { MentorshipChatModal } from '../components/common/MentorshipChatModal';
import { useAppContext } from '../context/AppContext';
import { authService } from '../services/authService';
import api from '../services/api';
import styles from './StudentMentorshipPage.module.css';

export const StudentMentorshipPage = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const [activeTab, setActiveTab] = useState((location.state && location.state.tab) || 'Available Mentors');
  const [requestFilter, setRequestFilter] = useState('ALL');
  const [selectedMentor, setSelectedMentor] = useState(null);
  const [isRequestModalOpen, setIsRequestModalOpen] = useState(false);
  const [activeSession, setActiveSession] = useState(null);
  const [isMeetingOpen, setIsMeetingOpen] = useState(false);
  const [feedbackSession, setFeedbackSession] = useState(null);
  const [chatSession, setChatSession] = useState(null);
  const [isChatOpen, setIsChatOpen] = useState(false);

  // AI Matching Recommendation State
  const [aiRecommendations, setAiRecommendations] = useState([]);
  const [loadingAi, setLoadingAi] = useState(false);
  const [hasSearchedAi, setHasSearchedAi] = useState(false);

  // Server-Side Paginated Mentors State
  const [pagedMentors, setPagedMentors] = useState([]);
  const [mentorPage, setMentorPage] = useState(0);
  const mentorPageSize = 12;
  const [mentorTotal, setMentorTotal] = useState(0);
  const [mentorTotalPages, setMentorTotalPages] = useState(0);
  const [mentorLoading, setMentorLoading] = useState(false);

  const {
    searchQuery,
    mentors,
    requests,
    activeMentorships,
    meetingsHistory,
    refreshData
  } = useAppContext();

  // ── Current Logged-in Student ──
  const currentUser = authService.getCurrentUser();
  const currentStudentId = currentUser ? (currentUser.studentId || currentUser.id || null) : null;

  // ── Fetch Server-Side Paginated Mentors ──
  const fetchPagedMentors = async (page = 0, search = searchQuery) => {
    setMentorLoading(true);
    try {
      const params = new URLSearchParams();
      params.append('page', page);
      params.append('size', mentorPageSize);
      if (search && search.trim()) {
        params.append('search', search.trim());
      }
      params.append('availableForMentorship', 'Yes');

      const res = await api.get(`/alumni/paged?${params.toString()}`);
      const data = res.data || {};
      const content = Array.isArray(data.content) ? data.content : [];

      const mapped = content.map(al => ({
        id: al.alumniId,
        name: al.name,
        role: al.designation || 'Alumni Mentor',
        company: al.currentCompany || 'Enterprise',
        experience: al.experience || 0,
        department: al.department || '',
        location: al.location || '',
        bio: `${al.designation || 'Alumni'} at ${al.currentCompany || 'Enterprise'} (${al.department || 'Alumni'})`,
        skills: (al.skills ? al.skills.split(',').map(s => s.trim()).filter(Boolean) : []),
        rating: '4.9',
        availableForMentorship: al.availableForMentorship || 'Yes',
        email: al.email,
        linkedin: al.linkedin
      }));

      setPagedMentors(mapped);
      setMentorPage(typeof data.currentPage === 'number' ? data.currentPage : page);
      setMentorTotal(typeof data.totalElements === 'number' ? data.totalElements : mapped.length);
      setMentorTotalPages(typeof data.totalPages === 'number' ? data.totalPages : Math.ceil((data.totalElements || mapped.length) / mentorPageSize));
    } catch (err) {
      console.error('Error fetching paged mentors:', err);
      // Graceful fallback from global mentors if server paged endpoint encounters error
      const filtered = (mentors || []).filter(m => {
        const avail = (m.availableForMentorship || '').toLowerCase();
        return avail === 'yes' || avail === 'true';
      });
      setPagedMentors(filtered.slice(0, mentorPageSize));
      setMentorTotal(filtered.length);
      setMentorTotalPages(Math.ceil(filtered.length / mentorPageSize));
    } finally {
      setMentorLoading(false);
    }
  };

  useEffect(() => {
    if (activeTab === 'Available Mentors') {
      fetchPagedMentors(0, searchQuery);
    }
  }, [activeTab, searchQuery]);

  const handlePageChange = (newPage) => {
    if (newPage < 0 || newPage >= mentorTotalPages || mentorLoading) return;
    setMentorPage(newPage);
    fetchPagedMentors(newPage, searchQuery);
  };

  useEffect(() => {
    if (location.state) {
      if (location.state.tab) {
        setActiveTab(location.state.tab);
      }
      if (location.state.openChat) {
        const mId = location.state.mentorshipId;
        const mText = (location.state.rawText || '').toLowerCase();

        let matchedSession = null;
        if (mId) {
          matchedSession = (activeMentorships || []).find(s => String(s.id || s.requestId) === String(mId))
            || (requests || []).find(r => String(r.id || r.requestId) === String(mId));
        }

        if (!matchedSession && mText) {
          matchedSession = (activeMentorships || []).find(s => mText.includes((s.mentorName || '').toLowerCase()))
            || (requests || []).find(r => mText.includes((r.mentorName || '').toLowerCase()));
        }

        if (!matchedSession && mId) {
          matchedSession = {
            id: mId,
            requestId: mId,
            mentorName: 'Mentorship Chat',
            status: 'ACCEPTED'
          };
        }

        if (!matchedSession && activeMentorships && activeMentorships.length > 0) {
          matchedSession = activeMentorships[0];
        }

        if (matchedSession) {
          setChatSession(matchedSession);
          setIsChatOpen(true);
        }
      }
    }
  }, [location.state, activeMentorships, requests]);

  const handleRequestClick = (mentor) => {
    if (!currentStudentId) {
      message.error('You must be logged in as a student to request mentorship.');
      return;
    }
    const avail = (mentor?.availableForMentorship || '').toLowerCase();
    if (avail !== 'yes' && avail !== 'true') {
      message.warning(`${mentor?.name || 'This mentor'} is not currently available for mentorship.`);
      return;
    }
    setSelectedMentor(mentor);
    setIsRequestModalOpen(true);
  };

  const handleFetchAiRecommendations = async () => {
    if (!currentStudentId) {
      message.error('Please log in as a student to receive AI recommendations.');
      return;
    }
    setLoadingAi(true);
    try {
      let recs = [];
      try {
        const res = await api.get(`/mentorship/ai/recommendations/${currentStudentId}`);
        if (res.data && Array.isArray(res.data.recommendations) && res.data.recommendations.length > 0) {
          recs = res.data.recommendations.slice(0, 5);
        }
      } catch (apiErr) {
        console.warn('Backend AI service call failed, proceeding to fallback matching:', apiErr);
      }

      // Local fallback matching if backend returns empty or fails (Top 5 max)
      if (recs.length === 0) {
        const candidateSource = (mentors && mentors.length > 0) ? mentors : pagedMentors;
        if (candidateSource && candidateSource.length > 0) {
          const studentSkills = (currentUser?.skills || '')
            .toLowerCase()
            .split(',')
            .map(s => s.trim())
            .filter(Boolean);
          const studentDept = (currentUser?.department || '').toLowerCase().trim();
          const studentGoal = (currentUser?.careerGoal || '').toLowerCase().trim();

          const candidateMentors = candidateSource.filter(m => {
            const avail = (m.availableForMentorship || '').toLowerCase();
            return avail === 'yes' || avail === 'true';
          });

          const scored = candidateMentors.map(m => {
            let score = 70;
            const reasons = [];

            // 1. Shared skills (+10 each, max +20)
            const mentorSkills = (m.skills || []).map(s => (s || '').toLowerCase().trim()).filter(Boolean);
            const matchedSkills = [];
            for (const sSkill of studentSkills) {
              for (const mSkill of mentorSkills) {
                if (sSkill.includes(mSkill) || mSkill.includes(sSkill)) {
                  if (!matchedSkills.includes(mSkill)) {
                    matchedSkills.push(mSkill);
                  }
                }
              }
            }

            if (matchedSkills.length > 0) {
              const skillBonus = Math.min(matchedSkills.length * 10, 20);
              score += skillBonus;
              const displaySkills = matchedSkills
                .map(s => s.charAt(0).toUpperCase() + s.slice(1))
                .join(', ');
              reasons.push(`Shared expertise in ${displaySkills}`);
            }

            // 2. Department match (+5)
            const mDept = (m.department || '').toLowerCase().trim();
            if (mDept && studentDept && (mDept.includes(studentDept) || studentDept.includes(mDept))) {
              score += 5;
              reasons.push(`Alumni from ${m.department} department`);
            }

            // 3. Career goal / role alignment (+5)
            const mRole = (m.role || '').toLowerCase().trim();
            if (studentGoal && mRole && (mRole.includes(studentGoal) || studentGoal.includes(mRole))) {
              score += 5;
              reasons.push('Aligned with your career goal');
            } else if (m.company && m.company !== 'Independent' && m.company !== 'N/A') {
              reasons.push(`Industry professional at ${m.company}`);
            }

            if (reasons.length === 0) {
              reasons.push('Verified alumni mentor open for guidance');
            }

            const finalScore = Math.min(score, 98);

            return {
              alumniId: m.id,
              name: m.name,
              designation: m.role || 'Alumni Mentor',
              company: m.company || 'Enterprise',
              department: m.department || 'Engineering',
              experience: m.experience || 2,
              matchScore: finalScore,
              reasons: reasons
            };
          });

          scored.sort((a, b) => b.matchScore - a.matchScore);
          recs = scored.slice(0, 5);
        }
      }

      setAiRecommendations(recs.slice(0, 5));
      setHasSearchedAi(true);
      if (recs.length > 0) {
        message.success(`Found ${recs.length} AI-recommended mentors for your career goals!`);
      } else {
        message.info('No suitable mentors are currently available. Please try again later.');
      }
    } catch (err) {
      console.error('Error in AI recommendations handler:', err);
      message.error('Unable to load AI mentor recommendations. Please check server connection.');
    } finally {
      setLoadingAi(false);
    }
  };

  const handleRequestSuccess = async (reqData) => {
    const mentor = (mentors || []).find(m => String(m.id) === String(reqData.mentorId))
      || (pagedMentors || []).find(m => String(m.id) === String(reqData.mentorId))
      || { id: reqData.mentorId, name: selectedMentor?.name };

    if (!mentor) {
      message.error('Mentor not found.');
      return;
    }
    if (!currentStudentId) {
      message.error('Student ID not found. Please log in again.');
      return;
    }

    try {
      const payload = {
        studentId: currentStudentId,
        alumniId: mentor.id,
        status: 'PENDING',
        remarks: `${reqData.topic || ''}: ${reqData.purpose || ''}`.trim().replace(/^:/, '').trim(),
        requestDate: new Date().toISOString().split('T')[0]
      };
      await api.post('/mentorship/add', payload);
      message.success(`Mentorship request submitted successfully to ${mentor.name || selectedMentor?.name || 'Alumni Mentor'}!`);
      await refreshData({ force: true });
      fetchPagedMentors(mentorPage, searchQuery);
    } catch (err) {
      console.error('Error creating mentorship request:', err);
      const errData = err.response?.data;
      const errorMsg = typeof errData === 'string' ? errData : 'Failed to send mentorship request. Please try again.';
      message.error(errorMsg);
    }
  };

  const handleRevokeRequestClick = (requestId, mentorName) => {
    if (!currentStudentId) {
      message.error('You must be logged in as a student.');
      return;
    }
    if (!requestId) {
      message.error('Request ID is missing. Cannot revoke.');
      return;
    }

    Modal.confirm({
      title: 'Cancel Mentorship Request?',
      content: `Are you sure you want to cancel your pending request to ${mentorName}?`,
      okText: 'Cancel Request',
      okType: 'danger',
      cancelText: 'Keep Request',
      okButtonProps: { style: { backgroundColor: '#ef4444', borderColor: '#ef4444' } },
      async onOk() {
        try {
          await api.put(`/mentorship/cancel/${requestId}?studentId=${currentStudentId}`);
          message.success('Mentorship request cancelled successfully.');
          await refreshData({ force: true });
        } catch (err) {
          console.error('Error cancelling mentorship request:', err);
          const errData = err.response?.data;
          const errorMsg = typeof errData === 'string' ? errData : 'Unable to cancel mentorship request. Please try again.';
          message.error(errorMsg);
        }
      }
    });
  };

  const handleRequestAgain = (req) => {
    const mentor = (mentors || []).find(m => String(m.id) === String(req.mentorId))
      || (pagedMentors || []).find(m => String(m.id) === String(req.mentorId))
      || {
        id: req.mentorId,
        name: req.mentorName,
        role: req.role,
        company: req.company
      };
    handleRequestClick(mentor);
  };

  // ── 2. Mentorship Requests Filter (CANCELLED strictly excluded) ──
  const nonCancelledRequests = (requests || []).filter(
    r => (r.status || '').toUpperCase() !== 'CANCELLED'
  );

  const filteredRequests = nonCancelledRequests
    .filter(r => {
      const st = (r.status || '').toUpperCase();
      if (requestFilter === 'PENDING') return st === 'PENDING';
      if (requestFilter === 'ACCEPTED') return st === 'ACCEPTED';
      if (requestFilter === 'HISTORY') return st === 'COMPLETED' || st === 'DECLINED' || st === 'REJECTED';
      return true; // ALL non-cancelled
    })
    .filter(r => {
      if (!searchQuery || searchQuery.trim() === '') return true;
      const q = searchQuery.toLowerCase();
      return (
        (r.mentorName || '').toLowerCase().includes(q) ||
        (r.role || '').toLowerCase().includes(q) ||
        (r.company || '').toLowerCase().includes(q) ||
        (r.topic || '').toLowerCase().includes(q)
      );
    })
    .sort((a, b) => {
      const statusPriority = { PENDING: 1, ACCEPTED: 2, COMPLETED: 3, DECLINED: 4, REJECTED: 4 };
      const pA = statusPriority[(a.status || '').toUpperCase()] || 5;
      const pB = statusPriority[(b.status || '').toUpperCase()] || 5;
      return pA - pB;
    });

  // ── 3. Active Mentorships Filter (Only ACCEPTED status) ──
  const filteredActive = (activeMentorships || [])
    .filter(s => (s.status || '').toUpperCase() === 'ACCEPTED')
    .filter(s => {
      if (!searchQuery || searchQuery.trim() === '') return true;
      const q = searchQuery.toLowerCase();
      return (
        (s.mentorName || '').toLowerCase().includes(q) ||
        (s.role || '').toLowerCase().includes(q) ||
        (s.company || '').toLowerCase().includes(q)
      );
    });

  // ── 4. Meeting History Filter (Only COMPLETED status) ──
  const filteredPast = (meetingsHistory || [])
    .filter(s => (s.status || '').toUpperCase() === 'COMPLETED')
    .filter(s => {
      if (!searchQuery || searchQuery.trim() === '') return true;
      const q = searchQuery.toLowerCase();
      return (
        (s.mentorName || '').toLowerCase().includes(q) ||
        (s.topic || '').toLowerCase().includes(q) ||
        (s.status || '').toLowerCase().includes(q)
      );
    });

  const getStatusColor = (status) => {
    const s = (status || '').toUpperCase();
    if (s === 'ACCEPTED') return 'green';
    if (s === 'REJECTED' || s === 'DECLINED') return 'red';
    if (s === 'COMPLETED') return 'blue';
    return 'gold'; // PENDING
  };

  return (
    <StudentLayout>
      <div className={styles.headerBar}>
        <div>
          <h1 className={styles.pageTitle}>Alumni Mentorship Network</h1>
          <p className={styles.pageSub}>Connect 1-on-1 with verified alumni mentors for career guidance and technical prep.</p>
        </div>
      </div>

      {/* Primary Tabs Row */}
      <div className={styles.tabRow}>
        {['Available Mentors', 'Mentorship Requests', 'Active Mentorships', 'Meeting History'].map(tab => (
          <button
            key={tab}
            className={`${styles.tabBtn} ${activeTab === tab ? styles.activeTabBtn : ''}`}
            onClick={() => setActiveTab(tab)}
          >
            {tab}
          </button>
        ))}
      </div>

      {/* ── 1. Available Mentors Tab ── */}
      {activeTab === 'Available Mentors' && (
        <>
          {/* ================================================== */}
          {/* AI MENTORSHIP MATCHING RECOMMENDATION SECTION     */}
          {/* ================================================== */}
          <div style={{
            backgroundColor: 'var(--ac-bg-card)',
            borderRadius: 16,
            border: '1px solid var(--ac-brand)',
            padding: 24,
            marginBottom: 32,
            boxShadow: '0 4px 20px rgba(27, 98, 212, 0.08)'
          }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 16, marginBottom: 16 }}>
              <div style={{ flex: '1 1 300px' }}>
                <h2 style={{ fontSize: 18, fontWeight: 800, color: 'var(--ac-text-primary)', margin: 0, display: 'flex', alignItems: 'center', gap: 8 }}>
                  <FiCpu color="var(--ac-brand)" size={22} /> AI Recommended Mentors (Top Matches)
                </h2>
                <p style={{ fontSize: 13.5, color: 'var(--ac-text-secondary)', margin: '4px 0 0 0' }}>
                  Machine-learning recommendations matching your career goals, technical skills, department, and course.
                </p>
              </div>

              <button
                className={styles.primaryBtn}
                disabled={loadingAi}
                onClick={handleFetchAiRecommendations}
                style={{
                  backgroundColor: 'var(--ac-brand)',
                  display: 'inline-flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  gap: 8,
                  height: 42,
                  width: '240px',
                  maxWidth: '100%',
                  flex: 'none',
                  padding: '0 20px',
                  fontSize: 14,
                  fontWeight: 700,
                  borderRadius: 10,
                  whiteSpace: 'nowrap'
                }}
              >
                {loadingAi ? <Spin size="small" /> : <FiZap size={16} />}
                {loadingAi ? 'Calculating Match Scores...' : 'Find Best Mentors'}
              </button>
            </div>

            {/* AI Results */}
            {loadingAi ? (
              <div style={{ textAlign: 'center', padding: '30px 0' }}>
                <Spin size="large" />
                <p style={{ marginTop: 12, color: 'var(--ac-text-secondary)', fontWeight: 600 }}>
                  Analyzing career goals and calculating TF-IDF skill cosine vectors...
                </p>
              </div>
            ) : hasSearchedAi && aiRecommendations.length > 0 ? (
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(min(100%, 300px), 1fr))', gap: 16, marginTop: 20 }}>
                {aiRecommendations.map((rec) => (
                  <div key={rec.alumniId} style={{
                    backgroundColor: 'var(--ac-bg-input)',
                    borderRadius: 12,
                    border: '1px solid var(--ac-border)',
                    padding: 18,
                    display: 'flex',
                    flexDirection: 'column',
                    justifyContent: 'space-between',
                    minWidth: 0
                  }}>
                    <div>
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', flexWrap: 'wrap', gap: 8, marginBottom: 10 }}>
                        <div>
                          <h4 style={{ fontSize: 16, fontWeight: 800, color: 'var(--ac-text-primary)', margin: 0 }}>
                            {rec.name}
                          </h4>
                          <p style={{ fontSize: 13, color: 'var(--ac-text-secondary)', margin: '2px 0 0 0' }}>
                            {rec.designation} {rec.company && rec.company !== 'N/A' ? `at ${rec.company}` : ''}
                          </p>
                          <p style={{ fontSize: 12, color: 'var(--ac-text-muted)', margin: '2px 0 0 0' }}>
                            {rec.department} • {rec.experience > 0 ? `${rec.experience} yrs exp` : 'Alumni'}
                          </p>
                        </div>

                        <Tag color="green" style={{ fontSize: 13, fontWeight: 800, padding: '4px 10px', borderRadius: 20 }}>
                          {rec.matchScore}% Match
                        </Tag>
                      </div>

                      {/* Matching Reasons List */}
                      <div style={{ marginTop: 12, marginBottom: 16, display: 'flex', flexDirection: 'column', gap: 6 }}>
                        {(rec.reasons || []).map((reason, rIdx) => (
                          <div key={rIdx} style={{ fontSize: 12.5, color: '#16a34a', fontWeight: 600, display: 'flex', alignItems: 'center', gap: 6 }}>
                            <FiCheck size={14} color="#16a34a" /> {reason}
                          </div>
                        ))}
                      </div>
                    </div>

                    <div style={{ display: 'flex', gap: 10, marginTop: 12, flexWrap: 'wrap' }}>
                      <button
                        className={styles.secondaryBtn}
                        style={{ flex: 1, height: 36, fontSize: 12.5 }}
                        onClick={() => {
                          const mentorObj = (mentors || []).find(m => String(m.id) === String(rec.alumniId))
                            || (pagedMentors || []).find(m => String(m.id) === String(rec.alumniId))
                            || {
                              id: rec.alumniId,
                              name: rec.name,
                              role: rec.designation,
                              company: rec.company,
                              department: rec.department
                            };
                          navigate(`/student/mentor/${rec.alumniId}`, { state: { mentor: mentorObj } });
                        }}
                      >
                        View Profile
                      </button>
                      <button
                        className={styles.primaryBtn}
                        style={{ flex: 1, height: 36, fontSize: 12.5 }}
                        onClick={() => {
                          const mentorObj = (mentors || []).find(m => String(m.id) === String(rec.alumniId))
                            || (pagedMentors || []).find(m => String(m.id) === String(rec.alumniId))
                            || {
                              id: rec.alumniId,
                              name: rec.name,
                              role: rec.designation,
                              company: rec.company,
                              department: rec.department
                            };
                          handleRequestClick(mentorObj);
                        }}
                      >
                        Request Mentorship
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            ) : hasSearchedAi && aiRecommendations.length === 0 ? (
              <p style={{ color: 'var(--ac-text-secondary)', margin: '16px 0 0 0', fontWeight: 500 }}>
                No suitable mentors are currently available. Please try again later.
              </p>
            ) : null}
          </div>

          {/* All Available Mentors Header & Pagination Controls */}
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 16, flexWrap: 'wrap', gap: 12 }}>
            <div>
              <h3 style={{ fontSize: 17, fontWeight: 800, color: 'var(--ac-text-primary)', margin: 0 }}>
                All Available Mentors
              </h3>
              {mentorTotal > 0 && (
                <span style={{ fontSize: 13, color: 'var(--ac-text-secondary)' }}>
                  Showing {mentorPage * mentorPageSize + 1}–{Math.min((mentorPage + 1) * mentorPageSize, mentorTotal)} of {mentorTotal} mentors
                </span>
              )}
            </div>

            {mentorTotalPages > 1 && (
              <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                <button
                  className={styles.secondaryBtn}
                  disabled={mentorPage === 0 || mentorLoading}
                  onClick={() => handlePageChange(mentorPage - 1)}
                  style={{ padding: '6px 14px', fontSize: 13, opacity: (mentorPage === 0 || mentorLoading) ? 0.5 : 1, cursor: (mentorPage === 0 || mentorLoading) ? 'not-allowed' : 'pointer' }}
                >
                  Previous
                </button>
                <span style={{ fontSize: 13, fontWeight: 600, color: 'var(--ac-text-primary)' }}>
                  Page {mentorPage + 1} of {mentorTotalPages}
                </span>
                <button
                  className={styles.secondaryBtn}
                  disabled={mentorPage >= mentorTotalPages - 1 || mentorLoading}
                  onClick={() => handlePageChange(mentorPage + 1)}
                  style={{ padding: '6px 14px', fontSize: 13, opacity: (mentorPage >= mentorTotalPages - 1 || mentorLoading) ? 0.5 : 1, cursor: (mentorPage >= mentorTotalPages - 1 || mentorLoading) ? 'not-allowed' : 'pointer' }}
                >
                  Next
                </button>
              </div>
            )}
          </div>

          {mentorLoading ? (
            <div style={{ textAlign: 'center', padding: '50px 0' }}>
              <Spin size="large" tip="Loading mentors page..." />
            </div>
          ) : pagedMentors.length > 0 ? (
            <>
              <div className={styles.mentorGrid}>
                {pagedMentors.map(mentor => (
                  <div key={mentor.id} className={styles.mentorCard}>
                    <div className={styles.mentorHeader}>
                      <div className={styles.avatarCircle}>
                        {(mentor.name || 'M').split(' ').map(n => n[0]).join('')}
                      </div>
                      <div>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                          <h3 className={styles.mentorName}>{mentor.name}</h3>
                        </div>
                        <p className={styles.mentorRole}>{mentor.role} at <strong>{mentor.company}</strong></p>
                        <div style={{ fontSize: 12, color: '#eab308', display: 'flex', alignItems: 'center', gap: 4, marginTop: 2 }}>
                          <FiStar /> {mentor.rating} / 5.0
                        </div>
                      </div>
                    </div>

                    <p className={styles.mentorBio}>{mentor.bio}</p>

                    <div className={styles.skillsRow}>
                      {(mentor.skills || []).map((s, idx) => (
                        <span key={idx} className={styles.skillTag}>{s}</span>
                      ))}
                    </div>

                    <div className={styles.cardFooter}>
                      <button
                        className={styles.secondaryBtn}
                        onClick={() => navigate(`/student/mentor/${mentor.id}`, { state: { mentor } })}
                      >
                        View Profile
                      </button>
                      <button
                        className={styles.primaryBtn}
                        onClick={() => handleRequestClick(mentor)}
                      >
                        Request Session
                      </button>
                    </div>
                  </div>
                ))}
              </div>

              {/* Bottom Pagination Controls */}
              {mentorTotalPages > 1 && (
                <div style={{ display: 'flex', justifyContent: 'center', alignItems: 'center', gap: 12, marginTop: 28, padding: '16px 0' }}>
                  <button
                    className={styles.secondaryBtn}
                    disabled={mentorPage === 0 || mentorLoading}
                    onClick={() => handlePageChange(mentorPage - 1)}
                    style={{ padding: '8px 18px', fontSize: 13, opacity: (mentorPage === 0 || mentorLoading) ? 0.5 : 1, cursor: (mentorPage === 0 || mentorLoading) ? 'not-allowed' : 'pointer' }}
                  >
                    ← Previous
                  </button>
                  <span style={{ fontSize: 13.5, fontWeight: 700, color: 'var(--ac-text-primary)' }}>
                    Page {mentorPage + 1} of {mentorTotalPages}
                  </span>
                  <button
                    className={styles.secondaryBtn}
                    disabled={mentorPage >= mentorTotalPages - 1 || mentorLoading}
                    onClick={() => handlePageChange(mentorPage + 1)}
                    style={{ padding: '8px 18px', fontSize: 13, opacity: (mentorPage >= mentorTotalPages - 1 || mentorLoading) ? 0.5 : 1, cursor: (mentorPage >= mentorTotalPages - 1 || mentorLoading) ? 'not-allowed' : 'pointer' }}
                  >
                    Next →
                  </button>
                </div>
              )}
            </>
          ) : (
            <div className={styles.emptyState}>
              <FiUsers size={48} className={styles.emptyIcon} />
              <h3>No mentors available</h3>
              <p>{searchQuery ? `No mentors match "${searchQuery}". Try a different keyword!` : 'No mentors are currently available for mentorship.'}</p>
            </div>
          )}
        </>
      )}

      {/* ── 2. Mentorship Requests Tab ── */}
      {activeTab === 'Mentorship Requests' && (
        <div>
          {/* Requests Status Sub-Filter Bar */}
          <div style={{ display: 'flex', gap: 8, marginBottom: 20, flexWrap: 'wrap' }}>
            {[
              { key: 'ALL', label: 'All Requests' },
              { key: 'PENDING', label: 'Pending' },
              { key: 'ACCEPTED', label: 'Accepted' },
              { key: 'HISTORY', label: 'History (Completed / Declined)' }
            ].map(f => (
              <button
                key={f.key}
                onClick={() => setRequestFilter(f.key)}
                style={{
                  padding: '6px 14px',
                  borderRadius: 20,
                  fontSize: 12.5,
                  fontWeight: 600,
                  border: requestFilter === f.key ? '1px solid #1b62d4' : '1px solid var(--ac-border)',
                  backgroundColor: requestFilter === f.key ? 'var(--ac-brand-bg)' : 'var(--ac-bg-card)',
                  color: requestFilter === f.key ? '#1b62d4' : 'var(--ac-text-secondary)',
                  cursor: 'pointer',
                  transition: 'all 0.2s ease'
                }}
              >
                {f.label}
              </button>
            ))}
          </div>

          {filteredRequests.length > 0 ? (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
              {filteredRequests.map(req => {
                const statusStr = (req.status || 'PENDING').toUpperCase();
                const statusColor = getStatusColor(statusStr);
                return (
                  <div key={req.id} className={styles.sessionCard}>
                    <div>
                      <h3 style={{ margin: '0 0 4px 0', fontSize: 16, color: 'var(--ac-text-primary)', fontWeight: 700 }}>
                        {req.mentorName || 'Alumni Mentor'}
                      </h3>
                      <p style={{ margin: '0 0 6px 0', fontSize: 13, color: 'var(--ac-text-secondary)' }}>
                        {req.role || 'Professional'} • <strong>{req.company || 'Company'}</strong>
                      </p>
                      <div style={{ display: 'flex', gap: 16, fontSize: 12, color: 'var(--ac-text-muted)', fontWeight: 500 }}>
                        <span><FiClock style={{ marginRight: 4 }} /> Requested: {req.date || 'N/A'}</span>
                        {req.topic && <span><strong>Topic:</strong> {req.topic}</span>}
                      </div>
                    </div>

                    <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                      <Tag color={statusColor} style={{ fontSize: 13, padding: '4px 12px', fontWeight: 700, borderRadius: 6 }}>
                        {statusStr}
                      </Tag>

                      {statusStr === 'PENDING' && (
                        <button
                          className={styles.secondaryBtn}
                          style={{ borderColor: '#ef4444', color: '#ef4444', flex: 'none', padding: '8px 16px', height: 'auto', fontSize: '12px' }}
                          onClick={() => handleRevokeRequestClick(req.id, req.mentorName)}
                        >
                          Cancel Request
                        </button>
                      )}

                      {statusStr === 'ACCEPTED' && (
                        <div style={{ display: 'flex', gap: 8 }}>
                          <button
                            className={styles.primaryBtn}
                            style={{ flex: 'none', padding: '8px 16px', height: 'auto', fontSize: '12px' }}
                            onClick={() => setActiveTab('Active Mentorships')}
                          >
                            View Mentorship →
                          </button>
                          <button
                            className={styles.secondaryBtn}
                            style={{ flex: 'none', padding: '8px 16px', height: 'auto', fontSize: '12px', borderColor: '#1b62d4', color: '#1b62d4', display: 'flex', alignItems: 'center', gap: 4 }}
                            onClick={() => {
                              setChatSession(req);
                              setIsChatOpen(true);
                            }}
                          >
                            <FiMessageSquare /> Chat with Mentor
                          </button>
                        </div>
                      )}

                      {(statusStr === 'DECLINED' || statusStr === 'REJECTED') && (
                        <button
                          className={styles.secondaryBtn}
                          style={{ flex: 'none', padding: '8px 16px', height: 'auto', fontSize: '12px', borderColor: '#1b62d4', color: '#1b62d4' }}
                          onClick={() => handleRequestAgain(req)}
                        >
                          Request Again
                        </button>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          ) : (
            <div className={styles.emptyState}>
              <FiCalendar size={48} className={styles.emptyIcon} />
              <h3>
                {requestFilter === 'PENDING'
                  ? 'No pending mentorship requests'
                  : requestFilter === 'ACCEPTED'
                  ? 'No accepted mentorship requests'
                  : requestFilter === 'HISTORY'
                  ? 'No completed or declined requests'
                  : 'No mentorship requests found'}
              </h3>
              <p>
                {requestFilter === 'ALL'
                  ? 'You have not sent any mentorship requests yet. Go to "Available Mentors" to get started.'
                  : `No requests match the "${requestFilter}" filter.`}
              </p>
            </div>
          )}
        </div>
      )}

      {/* ── 3. Active Mentorships Tab ── */}
      {activeTab === 'Active Mentorships' && (
        <div>
          {filteredActive.length > 0 ? (
            filteredActive.map(session => (
              <div key={session.id} className={styles.sessionCard}>
                <div>
                  <h3 style={{ margin: '0 0 4px 0', fontSize: 16, color: 'var(--ac-text-primary)', fontWeight: 700 }}>
                    {session.mentorName}
                  </h3>
                  <p style={{ margin: '0 0 6px 0', fontSize: 13, color: 'var(--ac-text-secondary)' }}>
                    {session.role} • <strong>{session.company}</strong>
                  </p>
                  <div style={{ display: 'flex', gap: 16, fontSize: 12.5, color: 'var(--ac-text-muted)', marginTop: 8 }}>
                    <span><strong>Start Date:</strong> {session.startDate || session.date || 'N/A'}</span>
                    {session.nextMeeting && (
                      <span style={{ color: 'var(--ac-brand)', fontWeight: 600 }}>
                        <strong>Next Meeting:</strong> {session.nextMeeting}
                      </span>
                    )}
                  </div>
                </div>

                <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                  <Tag color="green" style={{ fontSize: 12, padding: '4px 12px', fontWeight: 700, borderRadius: 6 }}>
                    ACTIVE
                  </Tag>
                  <button
                    className={styles.primaryBtn}
                    style={{ flex: 'none', padding: '10px 20px', display: 'flex', alignItems: 'center', gap: 8 }}
                    onClick={() => {
                      setActiveSession(session);
                      setIsMeetingOpen(true);
                    }}
                  >
                    <FiVideo /> Join Live Call
                  </button>
                  <button
                    className={styles.secondaryBtn}
                    style={{ flex: 'none', padding: '10px 20px', display: 'flex', alignItems: 'center', gap: 8, borderColor: '#1b62d4', color: '#1b62d4' }}
                    onClick={() => {
                      setChatSession(session);
                      setIsChatOpen(true);
                    }}
                  >
                    <FiMessageSquare /> Chat with Mentor
                  </button>
                </div>
              </div>
            ))
          ) : (
            <div className={styles.emptyState}>
              <FiCalendar size={48} className={styles.emptyIcon} />
              <h3>No active mentorships yet</h3>
              <p>Once a mentor accepts your request, it will appear here.</p>
            </div>
          )}
        </div>
      )}

      {/* ── 4. Meeting History Tab ── */}
      {activeTab === 'Meeting History' && (
        <div>
          {filteredPast.length > 0 ? (
            filteredPast.map(history => (
              <div key={history.id} className={styles.sessionCard}>
                <div>
                  <h3 style={{ margin: '0 0 4px 0', fontSize: 16, color: 'var(--ac-text-primary)', fontWeight: 700 }}>
                    {history.mentorName}
                  </h3>
                  <p style={{ margin: '0 0 6px 0', fontSize: 13, color: 'var(--ac-text-secondary)' }}>
                    <strong>Session Topic:</strong> {history.topic || 'General Guidance'} • {history.date || 'N/A'}
                  </p>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 12.5, color: '#22c55e', fontWeight: 600, marginTop: 6 }}>
                    <FiCheckCircle /> COMPLETED
                  </div>
                </div>

                <button
                  className={styles.secondaryBtn}
                  style={{ flex: 'none', padding: '8px 16px', display: 'flex', alignItems: 'center', gap: 6 }}
                  onClick={() => setFeedbackSession(history)}
                >
                  <FiMessageSquare /> Leave Feedback
                </button>
              </div>
            ))
          ) : (
            <div className={styles.emptyState}>
              <FiCalendar size={48} className={styles.emptyIcon} />
              <h3>No completed mentorship sessions yet</h3>
              <p>Completed mentorship sessions and meeting history will appear here.</p>
            </div>
          )}
        </div>
      )}

      {/* Request Mentorship Modal */}
      <RequestMentorshipModal
        visible={isRequestModalOpen}
        mentor={selectedMentor}
        onClose={() => setIsRequestModalOpen(false)}
        onRequestSuccess={handleRequestSuccess}
      />

      {/* Live Video Meeting Modal */}
      <JoinMeetingModal
        visible={isMeetingOpen}
        session={activeSession}
        onClose={() => setIsMeetingOpen(false)}
        onFinishSession={(session) => {
          setFeedbackSession(session);
        }}
      />

      {/* Post Session Feedback Modal */}
      <LeaveFeedbackModal
        visible={!!feedbackSession}
        session={feedbackSession}
        onClose={() => setFeedbackSession(null)}
      />

      {/* Mentorship Chat Modal */}
      <MentorshipChatModal
        visible={isChatOpen}
        onClose={() => {
          setIsChatOpen(false);
          setChatSession(null);
        }}
        mentorship={chatSession}
        currentUser={{
          userId: currentStudentId,
          userType: 'STUDENT'
        }}
      />
    </StudentLayout>
  );
};
