import React, { useState, useEffect } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';
import { Tag, Button, message, Modal, Spin } from 'antd';
import { FiUsers, FiCheck, FiX, FiEye, FiClock, FiCalendar, FiVideo, FiMessageSquare } from 'react-icons/fi';
import { AlumniLayout } from '../components/alumni/AlumniLayout';
import { MentorshipChatModal } from '../components/common/MentorshipChatModal';
import { useAppContext } from '../context/AppContext';
import { authService } from '../services/authService';
import api from '../services/api';

export const AlumniMentorshipPage = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const { alumniRequests: requests, refreshData, loading } = useAppContext();

  const [activeTab, setActiveTab] = useState('PENDING');
  const [chatSession, setChatSession] = useState(null);
  const [isChatOpen, setIsChatOpen] = useState(false);

  const currentUser = authService.getCurrentUser();
  const currentAlumniId = currentUser ? (currentUser.alumniId || currentUser.id || null) : null;

  // Re-sync mentorship requests on mount
  useEffect(() => {
    refreshData();
  }, [refreshData]);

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
          matchedSession = (requests || []).find(r => String(r.id || r.requestId) === String(mId));
        }
        if (!matchedSession && mText) {
          matchedSession = (requests || []).find(r => mText.includes((r.studentName || '').toLowerCase()));
        }
        if (!matchedSession && mId) {
          matchedSession = {
            id: mId,
            requestId: mId,
            studentName: 'Student Chat',
            status: 'ACCEPTED'
          };
        }
        if (!matchedSession && requests && requests.length > 0) {
          matchedSession = requests.find(r => r.status === 'ACCEPTED') || requests[0];
        }

        if (matchedSession) {
          setActiveTab('ACCEPTED');
          setChatSession(matchedSession);
          setIsChatOpen(true);
        }
      }
    }
  }, [location.state, requests]);

  // Helper: post a notification to auth-service
  const createNotification = async (userId, userType, title, msg) => {
    try {
      await api.post('/notification/add', {
        userId,
        userType,
        title,
        message: msg,
        notificationDate: new Date().toISOString(),
        status: 'UNREAD'
      });
    } catch (err) {
      console.warn('Notification creation failed (non-critical):', err);
    }
  };

  const handleAccept = async (req) => {
    const alumni = authService.getCurrentUser();
    if (!alumni) return;
    try {
      await api.put(`/mentorship/accept/${req.id}?alumniId=${alumni.alumniId}`);
      message.success(`Mentorship request from ${req.studentName} accepted!`);
      // Notify the student
      await createNotification(
        req.studentId,
        'STUDENT',
        'Mentorship Request Accepted',
        `Your mentorship request to ${alumni.name || 'an alumni'} was accepted! You can now begin your sessions.`
      );
      await refreshData({ force: true });
    } catch (err) {
      console.error('Error accepting request:', err);
      const errorMsg = err.response?.data || 'Failed to accept mentorship request.';
      message.error(errorMsg);
    }
  };

  const handleDecline = (req) => {
    const alumni = authService.getCurrentUser();
    if (!alumni) return;
    Modal.confirm({
      title: `Decline Mentorship Request from "${req.studentName}"?`,
      content: 'The student will be notified that you are currently unavailable for this session.',
      okText: 'Decline Request',
      okType: 'danger',
      async onOk() {
        try {
          await api.put(`/mentorship/reject/${req.id}?alumniId=${alumni.alumniId}`);
          message.info(`Request from ${req.studentName} declined.`);
          // Notify the student
          await createNotification(
            req.studentId,
            'STUDENT',
            'Mentorship Request Declined',
            `Your mentorship request to ${alumni.name || 'an alumni'} was not accepted at this time.`
          );
          await refreshData({ force: true });
        } catch (err) {
          console.error('Error declining request:', err);
          const errorMsg = err.response?.data || 'Failed to decline mentorship request.';
          message.error(errorMsg);
        }
      }
    });
  };

  const handleComplete = async (req) => {
    const alumni = authService.getCurrentUser();
    if (!alumni?.alumniId) {
      message.error('Alumni profile not found. Please log in again.');
      return;
    }
    try {
      await api.put(`/mentorship/complete/${req.id}?alumniId=${alumni.alumniId}`);
      message.success(`Mentorship session with ${req.studentName} marked as Completed!`);
      await refreshData({ force: true });
    } catch (err) {
      console.error('Error completing session:', err);
      const errorMsg = err.response?.data || 'Failed to mark mentorship request as completed.';
      message.error(errorMsg);
    }
  };

  const handleJoinVideoSession = async (req) => {
    const alumni = authService.getCurrentUser();
    if (!alumni?.alumniId) {
      message.error('Alumni session missing. Please log in again.');
      return;
    }
    try {
      const res = await api.get(`/mentorship/join/${req.id}?userId=${alumni.alumniId}&userType=ALUMNI`);
      const link = res.data?.meetingLink || (typeof res.data === 'string' ? res.data : null);
      if (link) {
        message.success('Opening authenticated 8x8 JaaS video session in a new tab...');
        window.open(link, '_blank');
      } else {
        message.error('Video session link is not available.');
      }
    } catch (err) {
      console.error('Error joining video session:', err);
      const errData = err.response?.data;
      const errorMsg = typeof errData === 'string'
        ? errData
        : (errData?.message || 'You are not authorized to join this mentorship session.');
      message.error(errorMsg);
    }
  };

  const handleViewStudentProfile = (req) => {
    if (!req?.studentId) {
      message.warning('Student profile ID is unavailable for this mentorship request.');
      return;
    }
    navigate(`/alumni/student/${req.studentId}`, { state: { student: req } });
  };

  // All status comparisons use UPPERCASE (data is normalised in AppContext)
  const getFilteredRequests = () => {
    if (activeTab === 'PENDING') return requests.filter(r => r.status === 'PENDING');
    if (activeTab === 'ACCEPTED') return requests.filter(r => r.status === 'ACCEPTED');
    return requests.filter(r => r.status === 'COMPLETED' || r.status === 'REJECTED');
  };

  const filteredRequests = getFilteredRequests();

  return (
    <AlumniLayout>
      {/* Title Header */}
      <div style={{ marginBottom: 24 }}>
        <h1 style={{ fontSize: 24, fontWeight: 800, color: 'var(--ac-text-primary)', margin: '0 0 4px 0' }}>Mentorship Hub</h1>
        <p style={{ fontSize: 13.5, color: 'var(--ac-text-secondary)', margin: 0 }}>
          Manage your active student matches, review pending requests, or browse past connections.
        </p>
      </div>

      {/* Tab Switcher Header */}
      <div style={{ display: 'flex', gap: 10, marginBottom: 24, borderBottom: '1px solid var(--ac-border)', paddingBottom: 12, flexWrap: 'wrap' }}>
        {[
          { id: 'PENDING', label: 'Pending Requests', count: requests.filter(r => r.status === 'PENDING').length },
          { id: 'ACCEPTED', label: 'Accepted / Active Mentorships', count: requests.filter(r => r.status === 'ACCEPTED').length },
          { id: 'History', label: 'Past History', count: requests.filter(r => r.status === 'COMPLETED' || r.status === 'REJECTED').length }
        ].map(tab => (
          <button
            key={tab.id}
            onClick={() => setActiveTab(tab.id)}
            style={{
              padding: '8px 18px',
              borderRadius: 8,
              border: activeTab === tab.id ? '1px solid var(--ac-brand)' : '1px solid var(--ac-border)',
              backgroundColor: activeTab === tab.id ? 'var(--ac-brand)' : 'var(--ac-bg-card)',
              color: activeTab === tab.id ? '#ffffff' : 'var(--ac-text-primary)',
              fontWeight: 600,
              cursor: 'pointer',
              fontSize: 13.5,
              display: 'flex',
              alignItems: 'center',
              gap: 8,
              transition: 'all 0.2s ease'
            }}
          >
            {tab.label}
            <span style={{
              fontSize: 11,
              fontWeight: 700,
              backgroundColor: activeTab === tab.id ? 'rgba(255, 255, 255, 0.25)' : 'var(--ac-bg-input)',
              color: activeTab === tab.id ? '#ffffff' : 'var(--ac-text-secondary)',
              padding: '2px 6px',
              borderRadius: 10
            }}>
              {tab.count}
            </span>
          </button>
        ))}
      </div>

      {/* Render Requests Lists / Cards */}
      {loading && requests.length === 0 ? (
        <div style={{ backgroundColor: 'var(--ac-bg-card)', borderRadius: 16, border: '1px solid var(--ac-border)', padding: 48, textAlign: 'center' }}>
          <Spin size="large" />
          <p style={{ marginTop: 16, fontSize: 13.5, color: 'var(--ac-text-secondary)' }}>Loading mentorship requests...</p>
        </div>
      ) : filteredRequests.length === 0 ? (
        <div style={{ backgroundColor: 'var(--ac-bg-card)', borderRadius: 16, border: '1px solid var(--ac-border)', padding: 48, textAlign: 'center', color: 'var(--ac-text-secondary)' }}>
          <FiUsers size={48} color="var(--ac-text-muted)" style={{ marginBottom: 16 }} />
          <h3 style={{ fontSize: 16, color: 'var(--ac-text-primary)', margin: '0 0 4px 0' }}>No records found</h3>
          <p style={{ fontSize: 13.5, margin: 0 }}>
            There are currently no items under the {activeTab === 'PENDING' ? 'Pending Requests' : activeTab === 'ACCEPTED' ? 'Accepted / Active Mentorships' : 'Past History'} section.
          </p>
        </div>
      ) : (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(min(100%, 360px), 1fr))', gap: 24 }}>
          {filteredRequests.map(req => (
            <div key={req.id} style={{
              backgroundColor: 'var(--ac-bg-card)',
              borderRadius: 16,
              border: '1px solid var(--ac-border)',
              padding: 24,
              display: 'flex',
              flexDirection: 'column',
              justifyContent: 'space-between',
              boxShadow: '0 2px 8px rgba(0,0,0,0.02)',
              minWidth: 0
            }}>
              <div>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 12 }}>
                  <span style={{
                    background: 'linear-gradient(135deg, #1b62d4, #3b82f6)',
                    color: '#ffffff',
                    fontSize: 11,
                    fontWeight: 700,
                    padding: '3px 10px',
                    borderRadius: 20,
                    letterSpacing: 0.5
                  }}>
                    {req.matchPct}
                  </span>
                  {/* Null-safe status display */}
                  <Tag
                    color={
                      req.status === 'ACCEPTED' ? 'success' :
                      req.status === 'PENDING' ? 'warning' :
                      req.status === 'REJECTED' ? 'error' : 'default'
                    }
                    style={{ fontWeight: 700 }}
                  >
                    {req.status || 'PENDING'}
                  </Tag>
                </div>

                {/* Student Header */}
                <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginBottom: 14 }}>
                  <div style={{
                    width: 44, height: 44, borderRadius: '50%',
                    backgroundColor: 'var(--ac-bg-input)', border: '1px solid var(--ac-border)',
                    color: 'var(--ac-text-primary)', fontWeight: 800,
                    display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: 16
                  }}>
                    {(req.studentName || 'S').split(' ').map(n => n[0]).join('')}
                  </div>
                  <div>
                    <h3 style={{ fontSize: 17, fontWeight: 800, color: 'var(--ac-text-primary)', margin: 0 }}>{req.studentName}</h3>
                    <div style={{ fontSize: 12, color: 'var(--ac-text-secondary)' }}>{req.registerNumber} • {req.dept} ({req.semester})</div>
                  </div>
                </div>

                {/* Requested Topic & Date */}
                <div style={{ padding: 12, backgroundColor: 'var(--ac-bg-input)', borderRadius: 10, border: '1px solid var(--ac-border)', marginBottom: 14 }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                    <span style={{ fontSize: 11, fontWeight: 700, color: 'var(--ac-text-muted)', textTransform: 'uppercase' }}>Requested Topic</span>
                    <span style={{ fontSize: 11, color: 'var(--ac-text-secondary)', display: 'flex', alignItems: 'center' }}><FiClock style={{ marginRight: 4 }} />{req.requestDate}</span>
                  </div>
                  <p style={{ margin: '4px 0 0 0', fontSize: 13.5, fontWeight: 700, color: 'var(--ac-text-primary)' }}>{req.topic}</p>
                </div>

                {/* Career Goal */}
                <p style={{ fontSize: 13, color: 'var(--ac-text-secondary)', margin: '0 0 14px 0', lineHeight: 1.5 }}>
                  <strong>Career Goal:</strong> {req.careerGoal}
                </p>

                {/* Skill Badges */}
                <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, marginBottom: 16 }}>
                  {req.skills.map((s, idx) => (
                    <span key={idx} style={{ fontSize: 11, fontWeight: 600, backgroundColor: 'var(--ac-bg-input)', border: '1px solid var(--ac-border)', color: 'var(--ac-text-primary)', padding: '3px 8px', borderRadius: 6 }}>
                      {s}
                    </span>
                  ))}
                </div>
              </div>

              {/* Action Buttons */}
              <div style={{ paddingTop: 16, borderTop: '1px solid var(--ac-border)', marginTop: 16 }}>
                {req.status === 'ACCEPTED' ? (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 10, width: '100%' }}>
                    <Button
                      type="default"
                      icon={<FiEye />}
                      style={{ fontWeight: 600, height: 38, width: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                      onClick={() => handleViewStudentProfile(req)}
                    >
                      View Profile
                    </Button>
                    <Button
                      type="primary"
                      icon={<FiVideo />}
                      style={{ backgroundColor: '#2563eb', borderColor: '#2563eb', fontWeight: 600, height: 38, width: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                      onClick={() => handleJoinVideoSession(req)}
                    >
                      Join Video Session
                    </Button>
                    <Button
                      type="default"
                      icon={<FiMessageSquare />}
                      style={{ fontWeight: 600, height: 38, width: '100%', borderColor: '#1b62d4', color: '#1b62d4', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                      onClick={() => {
                        setChatSession(req);
                        setIsChatOpen(true);
                      }}
                    >
                      Chat with Student
                    </Button>
                    <Button
                      type="default"
                      icon={<FiCheck />}
                      style={{ fontWeight: 600, height: 38, width: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                      onClick={() => handleComplete(req)}
                    >
                      Complete Session
                    </Button>
                  </div>
                ) : req.status === 'PENDING' ? (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 10, width: '100%' }}>
                    <Button
                      type="default"
                      icon={<FiEye />}
                      style={{ fontWeight: 600, height: 38, width: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                      onClick={() => handleViewStudentProfile(req)}
                    >
                      View Profile
                    </Button>
                    <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8, width: '100%' }}>
                      <Button
                        type="primary"
                        icon={<FiCheck />}
                        style={{ backgroundColor: '#16a34a', borderColor: '#16a34a', fontWeight: 600, height: 38, width: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                        onClick={() => handleAccept(req)}
                      >
                        Accept
                      </Button>
                      <Button
                        type="primary"
                        danger
                        icon={<FiX />}
                        style={{ fontWeight: 600, height: 38, width: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                        onClick={() => handleDecline(req)}
                      >
                        Decline
                      </Button>
                    </div>
                  </div>
                ) : (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 10, width: '100%' }}>
                    <Button
                      type="default"
                      icon={<FiEye />}
                      style={{ fontWeight: 600, height: 38, width: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                      onClick={() => handleViewStudentProfile(req)}
                    >
                      View Profile
                    </Button>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 12, color: 'var(--ac-text-secondary)', justifyContent: 'center', marginTop: 4 }}>
                      <FiCalendar /> <span>{req.status === 'COMPLETED' ? `Completed: ${req.completionDate}` : 'Request Declined'}</span>
                    </div>
                  </div>
                )}
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Mentorship Chat Modal */}
      <MentorshipChatModal
        visible={isChatOpen}
        onClose={() => {
          setIsChatOpen(false);
          setChatSession(null);
        }}
        mentorship={chatSession}
        currentUser={{
          userId: currentAlumniId,
          userType: 'ALUMNI'
        }}
      />
    </AlumniLayout>
  );
};
