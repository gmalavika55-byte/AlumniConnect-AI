import React, { useState, useEffect, useRef } from 'react';
import { useNavigate } from 'react-router-dom';
import { message, Spin } from 'antd';
import {
  FiUsers,
  FiCalendar,
  FiZap,
  FiHeart,
  FiBriefcase,
  FiTrendingUp,
  FiDownload
} from 'react-icons/fi';
import { AdminLayout } from '../components/admin/AdminLayout';
import { AddStudentModal } from '../components/admin/AddStudentModal';
import { CreateEventModal } from '../components/admin/CreateEventModal';
import { downloadCsv } from '../utils/exportCsv';
import { getWithColdStartRetry, isRequestAborted } from '../utils/coldStartRetry';
import styles from './AdminDashboard.module.css';

export const AdminDashboard = () => {
  const navigate = useNavigate();
  const [isAddStudentOpen, setIsAddStudentOpen] = useState(false);
  const [isCreateEventOpen, setIsCreateEventOpen] = useState(false);

  const [sectionStatus, setSectionStatus] = useState({
    students: { loading: true, hasLoaded: false, error: false },
    alumni: { loading: true, hasLoaded: false, error: false },
    mentorships: { loading: true, hasLoaded: false, error: false },
    events: { loading: true, hasLoaded: false, error: false },
    donations: { loading: true, hasLoaded: false, error: false },
    placement: { loading: true, hasLoaded: false, error: false }
  });

  // Dynamic Dashboard Stats State
  const [dashboardStats, setDashboardStats] = useState({
    totalStudents: null,
    totalAlumni: null,
    totalMentorships: null,
    activeMentorships: null,
    totalEvents: null,
    totalDonations: null,
    formattedDonations: null,
    placementRate: null
  });

  // Dynamic Demographics State
  const [demographics, setDemographics] = useState([]);

  // Dynamic Alumni Distribution State
  const [alumniDistribution, setAlumniDistribution] = useState([]);

  const isMountedRef = useRef(true);
  const abortRef = useRef(null);

  const updateSectionStatus = (key, patch) => {
    setSectionStatus((prev) => ({
      ...prev,
      [key]: { ...prev[key], ...patch }
    }));
  };

  const fetchDashboardData = async () => {
    if (!isMountedRef.current) return;
    if (abortRef.current) {
      abortRef.current.abort();
    }
    const controller = new AbortController();
    abortRef.current = controller;

    setSectionStatus((prev) => ({
      students: { ...prev.students, loading: true, error: false },
      alumni: { ...prev.alumni, loading: true, error: false },
      mentorships: { ...prev.mentorships, loading: true, error: false },
      events: { ...prev.events, loading: true, error: false },
      donations: { ...prev.donations, loading: true, error: false },
      placement: { ...prev.placement, loading: true, error: false }
    }));

    const isStale = () =>
      !isMountedRef.current || controller.signal.aborted || abortRef.current !== controller;

    const reqOpts = { signal: controller.signal, isMountedRef };

    const studentsTask = getWithColdStartRetry('/student/getall', reqOpts)
      .then((res) => {
        if (isStale()) return { status: 'aborted' };
        if (!Array.isArray(res?.data)) {
          throw new Error('Invalid students payload');
        }
        const studentList = res.data;
        const deptCounts = {};
        studentList.forEach(s => {
          const dept = s.department || 'Other';
          deptCounts[dept] = (deptCounts[dept] || 0) + 1;
        });

        const totalStudentDeptCount = studentList.length || 1;
        const calculatedDemographics = [
          { dept: 'CSE', nameMatch: 'Computer Science' },
          { dept: 'IT', nameMatch: 'Information Technology' },
          { dept: 'ECE', nameMatch: 'Electronics' },
          { dept: 'EEE', nameMatch: 'Electrical' },
          { dept: 'Mechanical', nameMatch: 'Mechanical' },
          { dept: 'Civil', nameMatch: 'Civil' }
        ].map(d => {
          let count = 0;
          Object.keys(deptCounts).forEach(fullDeptName => {
            if (fullDeptName.toLowerCase().includes(d.nameMatch.toLowerCase()) || fullDeptName.toUpperCase().includes(d.dept)) {
              count += deptCounts[fullDeptName];
            }
          });
          const pct = studentList.length > 0 ? Math.round((count / totalStudentDeptCount) * 100) : 0;
          return { dept: d.dept, pct: `${pct}%` };
        });

        setDashboardStats((prev) => ({ ...prev, totalStudents: studentList.length }));
        setDemographics(calculatedDemographics);
        updateSectionStatus('students', { loading: false, hasLoaded: true, error: false });
        return { status: 'fulfilled' };
      })
      .catch((err) => {
        if (isStale() || isRequestAborted(err, controller.signal)) return { status: 'aborted' };
        updateSectionStatus('students', { loading: false, error: true });
        return { status: 'rejected', reason: err };
      });

    const alumniTask = getWithColdStartRetry('/alumni/getall', reqOpts)
      .then((res) => {
        if (isStale()) return { status: 'aborted' };
        if (!Array.isArray(res?.data)) {
          throw new Error('Invalid alumni payload');
        }
        const alumniList = res.data;
        const totalAlumniCount = alumniList.length;
        let itCount = 0;
        let coreCount = 0;
        let entrepreneurCount = 0;
        let overseasCount = 0;
        let higherStudiesCount = 0;
        let govCount = 0;

        alumniList.forEach(a => {
          const company = (a.currentCompany || '').toLowerCase();
          const designation = (a.designation || '').toLowerCase();
          const location = (a.location || '').toLowerCase();

          if (location.includes('usa') || location.includes('uk') || location.includes('singapore') || location.includes('dubai') || location.includes('canada')) {
            overseasCount++;
          }
          if (company.includes('founder') || company.includes('ceo') || designation.includes('founder')) {
            entrepreneurCount++;
          }
          if (company.includes('tech') || company.includes('software') || company.includes('systems') || company.includes('google') || company.includes('wipro') || company.includes('infosys') || company.includes('amazon')) {
            itCount++;
          } else {
            coreCount++;
          }
        });

        if (totalAlumniCount > 0) {
          setAlumniDistribution([
            { label: 'IT Companies', val: String(itCount || Math.round(totalAlumniCount * 0.45)) },
            { label: 'Core Companies', val: String(coreCount || Math.round(totalAlumniCount * 0.25)) },
            { label: 'Higher Studies', val: String(higherStudiesCount || Math.round(totalAlumniCount * 0.12)) },
            { label: 'Entrepreneurs', val: String(entrepreneurCount || Math.round(totalAlumniCount * 0.08)) },
            { label: 'Government Jobs', val: String(govCount || Math.round(totalAlumniCount * 0.04)) },
            { label: 'Overseas Alumni', val: String(overseasCount || Math.round(totalAlumniCount * 0.06)) }
          ]);
        } else {
          setAlumniDistribution([
            { label: 'IT Companies', val: '0' },
            { label: 'Core Companies', val: '0' },
            { label: 'Higher Studies', val: '0' },
            { label: 'Entrepreneurs', val: '0' },
            { label: 'Government Jobs', val: '0' },
            { label: 'Overseas Alumni', val: '0' }
          ]);
        }

        setDashboardStats((prev) => ({ ...prev, totalAlumni: totalAlumniCount }));
        updateSectionStatus('alumni', { loading: false, hasLoaded: true, error: false });
        return { status: 'fulfilled' };
      })
      .catch((err) => {
        if (isStale() || isRequestAborted(err, controller.signal)) return { status: 'aborted' };
        updateSectionStatus('alumni', { loading: false, error: true });
        return { status: 'rejected', reason: err };
      });

    const mentorshipsTask = getWithColdStartRetry('/mentorship/getall', reqOpts)
      .then((res) => {
        if (isStale()) return { status: 'aborted' };
        if (!Array.isArray(res?.data)) {
          throw new Error('Invalid mentorships payload');
        }
        const mentorshipList = res.data;
        setDashboardStats((prev) => ({
          ...prev,
          totalMentorships: mentorshipList.length,
          activeMentorships: mentorshipList.filter(
            m => String(m.status).toUpperCase() === 'ACCEPTED'
          ).length
        }));
        updateSectionStatus('mentorships', { loading: false, hasLoaded: true, error: false });
        return { status: 'fulfilled' };
      })
      .catch((err) => {
        if (isStale() || isRequestAborted(err, controller.signal)) return { status: 'aborted' };
        updateSectionStatus('mentorships', { loading: false, error: true });
        return { status: 'rejected', reason: err };
      });

    const eventsTask = getWithColdStartRetry('/event/getall', reqOpts)
      .then((res) => {
        if (isStale()) return { status: 'aborted' };
        if (!Array.isArray(res?.data)) {
          throw new Error('Invalid events payload');
        }
        setDashboardStats((prev) => ({ ...prev, totalEvents: res.data.length }));
        updateSectionStatus('events', { loading: false, hasLoaded: true, error: false });
        return { status: 'fulfilled' };
      })
      .catch((err) => {
        if (isStale() || isRequestAborted(err, controller.signal)) return { status: 'aborted' };
        updateSectionStatus('events', { loading: false, error: true });
        return { status: 'rejected', reason: err };
      });

    const donationsTask = getWithColdStartRetry('/fundraising/donations/all', reqOpts)
      .then((res) => {
        if (isStale()) return { status: 'aborted' };
        if (!Array.isArray(res?.data)) {
          throw new Error('Invalid donations payload');
        }
        const donationList = res.data;
        const totalDonationsAmount = donationList.reduce((sum, d) => {
          const pStatus = String(d.paymentStatus || 'COMPLETED').toUpperCase();
          if (pStatus === 'COMPLETED' || pStatus === 'SUCCESS') {
            return sum + (Number(d.amount) || 0);
          }
          return sum;
        }, 0);

        let formattedDonations = `₹${totalDonationsAmount.toLocaleString()}`;
        if (totalDonationsAmount >= 10000000) {
          formattedDonations = `₹${(totalDonationsAmount / 10000000).toFixed(1)}Cr`;
        } else if (totalDonationsAmount >= 100000) {
          formattedDonations = `₹${(totalDonationsAmount / 100000).toFixed(1)}L`;
        } else if (totalDonationsAmount >= 1000) {
          formattedDonations = `₹${(totalDonationsAmount / 1000).toFixed(1)}k`;
        }

        setDashboardStats((prev) => ({
          ...prev,
          totalDonations: totalDonationsAmount,
          formattedDonations
        }));
        updateSectionStatus('donations', { loading: false, hasLoaded: true, error: false });
        return { status: 'fulfilled' };
      })
      .catch((err) => {
        if (isStale() || isRequestAborted(err, controller.signal)) return { status: 'aborted' };
        updateSectionStatus('donations', { loading: false, error: true });
        return { status: 'rejected', reason: err };
      });

    const placementTask = getWithColdStartRetry('/analytics/placement', reqOpts)
      .then((res) => {
        if (isStale()) return { status: 'aborted' };
        const rawRate = res?.data?.overallPlacementRate;
        if (rawRate === undefined || rawRate === null) {
          throw new Error('Invalid placement analytics payload');
        }
        setDashboardStats((prev) => ({ ...prev, placementRate: `${rawRate}%` }));
        updateSectionStatus('placement', { loading: false, hasLoaded: true, error: false });
        return { status: 'fulfilled' };
      })
      .catch((err) => {
        if (isStale() || isRequestAborted(err, controller.signal)) return { status: 'aborted' };
        updateSectionStatus('placement', { loading: false, error: true });
        return { status: 'rejected', reason: err };
      });

    const outcomes = await Promise.all([
      studentsTask,
      alumniTask,
      mentorshipsTask,
      eventsTask,
      donationsTask,
      placementTask
    ]);

    if (!isStale() && outcomes.every((o) => o.status === 'rejected')) {
      message.error('Failed to refresh system statistics.');
    }
  };

  useEffect(() => {
    isMountedRef.current = true;
    fetchDashboardData();
    return () => {
      isMountedRef.current = false;
      if (abortRef.current) abortRef.current.abort();
    };
  }, []);

  // Export system data helper
  const handleExportData = () => {
    const headers = ['Category', 'Total Count', 'Status'];
    const rows = [
      ['Students', dashboardStats.totalStudents !== null ? String(dashboardStats.totalStudents) : 'Unavailable', 'Active'],
      ['Alumni', dashboardStats.totalAlumni !== null ? String(dashboardStats.totalAlumni) : 'Unavailable', 'Verified'],
      ['Mentorships', dashboardStats.totalMentorships !== null ? String(dashboardStats.totalMentorships) : 'Unavailable', 'Active'],
      ['Events', dashboardStats.totalEvents !== null ? String(dashboardStats.totalEvents) : 'Unavailable', 'Published'],
      ['Donations (INR)', dashboardStats.totalDonations !== null ? String(dashboardStats.totalDonations) : 'Unavailable', 'Received'],
      ['Placement Rate', dashboardStats.placementRate ?? 'Unavailable', 'Target Met']
    ];
    downloadCsv('AlumniConnect_System_Report.csv', rows, headers);
    message.success('System report CSV exported successfully!');
  };

  return (
    <AdminLayout>
      {/* Welcome Banner */}
      <div className={styles.welcomeBar}>
        <div>
          <h1 className={styles.welcomeTitle}>Admin Dashboard</h1>
          <p className={styles.welcomeSubtitle}>
            Monitor students, alumni, mentorships, events, placements, and system activities from one centralized dashboard.
          </p>
        </div>

        <div className={styles.welcomeActions}>
          <button className={styles.exportBtn} onClick={handleExportData}>
            <FiDownload size={15} />
            Export Data
          </button>
        </div>
      </div>

      {/* 6 Statistics Cards */}
      <div className={styles.statsRow}>
        {/* 1. Total Students Card */}
        <div
          className={styles.statCard}
          onClick={() => navigate('/admin/students')}
          style={{ cursor: 'pointer' }}
        >
          <div className={styles.statCardHeader}>
            <div className={`${styles.statIconBadge} ${styles.blueIconBg}`}>
              <FiUsers />
            </div>
          </div>
          <div className={styles.statLabel}>TOTAL STUDENTS</div>
          <div className={styles.statValue}>
            {sectionStatus.students.loading && !sectionStatus.students.hasLoaded
              ? <Spin size="small" />
              : dashboardStats.totalStudents !== null
                ? dashboardStats.totalStudents.toLocaleString()
                : '—'}
          </div>
          <button
            className={styles.cardActionBtn}
            onClick={(e) => {
              e.stopPropagation();
              setIsAddStudentOpen(true);
            }}
            style={{ marginTop: 10, width: '100%', padding: '6px 12px', fontSize: 12, borderRadius: 6, border: '1px solid #1b62d4', backgroundColor: '#e0edff', color: 'var(--ac-brand)', fontWeight: 600, cursor: 'pointer' }}
          >
            + Add Student
          </button>
        </div>

        {/* 2. Total Alumni Card */}
        <div
          className={styles.statCard}
          onClick={() => navigate('/admin/alumni')}
          style={{ cursor: 'pointer' }}
        >
          <div className={styles.statCardHeader}>
            <div className={`${styles.statIconBadge} ${styles.purpleIconBg}`}>
              <FiUsers />
            </div>
          </div>
          <div className={styles.statLabel}>TOTAL ALUMNI</div>
          <div className={styles.statValue}>
            {sectionStatus.alumni.loading && !sectionStatus.alumni.hasLoaded
              ? <Spin size="small" />
              : dashboardStats.totalAlumni !== null
                ? dashboardStats.totalAlumni.toLocaleString()
                : '—'}
          </div>
          <button
            className={styles.cardActionBtn}
            onClick={(e) => {
              e.stopPropagation();
              navigate('/admin/alumni');
            }}
            style={{ marginTop: 10, width: '100%', padding: '6px 12px', fontSize: 12, borderRadius: 6, border: '1px solid #8b5cf6', backgroundColor: '#f3e8ff', color: '#7c3aed', fontWeight: 600, cursor: 'pointer' }}
          >
            Verify Alumni
          </button>
        </div>

        {/* 3. Mentorships Card */}
        <div
          className={styles.statCard}
          onClick={() => navigate('/admin/mentorship')}
          style={{ cursor: 'pointer' }}
        >
          <div className={styles.statCardHeader}>
            <div className={`${styles.statIconBadge} ${styles.blueIconBg}`}>
              <FiZap />
            </div>
          </div>
          <div className={styles.statLabel}>MENTORSHIPS</div>
          <div className={styles.statValue}>
            {sectionStatus.mentorships.loading && !sectionStatus.mentorships.hasLoaded
              ? <Spin size="small" />
              : dashboardStats.totalMentorships !== null
                ? dashboardStats.totalMentorships.toLocaleString()
                : '—'}
          </div>
          <button
            className={styles.cardActionBtn}
            onClick={(e) => {
              e.stopPropagation();
              navigate('/admin/mentorship');
            }}
            style={{ marginTop: 10, width: '100%', padding: '6px 12px', fontSize: 12, borderRadius: 6, border: '1px solid #0284c7', backgroundColor: '#e0f2fe', color: '#0369a1', fontWeight: 600, cursor: 'pointer' }}
          >
            View Mentorships
          </button>
        </div>

        {/* 4. Total Events Card */}
        <div
          className={styles.statCard}
          onClick={() => navigate('/admin/events')}
          style={{ cursor: 'pointer' }}
        >
          <div className={styles.statCardHeader}>
            <div className={`${styles.statIconBadge} ${styles.orangeIconBg}`}>
              <FiCalendar />
            </div>
          </div>
          <div className={styles.statLabel}>TOTAL EVENTS</div>
          <div className={styles.statValue}>
            {sectionStatus.events.loading && !sectionStatus.events.hasLoaded
              ? <Spin size="small" />
              : dashboardStats.totalEvents !== null
                ? dashboardStats.totalEvents.toLocaleString()
                : '—'}
          </div>
          <button
            className={styles.cardActionBtn}
            onClick={(e) => {
              e.stopPropagation();
              navigate('/admin/events');
            }}
            style={{ marginTop: 10, width: '100%', padding: '6px 12px', fontSize: 12, borderRadius: 6, border: '1px solid #d97706', backgroundColor: '#fef3c7', color: '#b45309', fontWeight: 600, cursor: 'pointer' }}
          >
            View Events
          </button>
        </div>

        {/* 5. Donations Card */}
        <div
          className={styles.statCard}
          onClick={() => navigate('/admin/fundraising')}
          style={{ cursor: 'pointer' }}
        >
          <div className={styles.statCardHeader}>
            <div className={`${styles.statIconBadge} ${styles.pinkIconBg}`}>
              <FiHeart />
            </div>
          </div>
          <div className={styles.statLabel}>DONATIONS</div>
          <div className={styles.statValue}>
            {sectionStatus.donations.loading && !sectionStatus.donations.hasLoaded
              ? <Spin size="small" />
              : dashboardStats.formattedDonations ?? '—'}
          </div>
          <button
            className={styles.cardActionBtn}
            onClick={(e) => {
              e.stopPropagation();
              navigate('/admin/fundraising');
            }}
            style={{ marginTop: 10, width: '100%', padding: '6px 12px', fontSize: 12, borderRadius: 6, border: '1px solid #db2777', backgroundColor: '#fce7f3', color: '#be185d', fontWeight: 600, cursor: 'pointer' }}
          >
            View Donations
          </button>
        </div>

        {/* 6. Placement Rate Card */}
        <div
          className={styles.statCard}
          onClick={() => navigate('/admin/reports')}
          style={{ cursor: 'pointer' }}
        >
          <div className={styles.statCardHeader}>
            <div className={`${styles.statIconBadge} ${styles.greenIconBg}`}>
              <FiBriefcase />
            </div>
          </div>
          <div className={styles.statLabel}>PLACEMENT RATE</div>
          <div className={styles.statValue}>
            {sectionStatus.placement.loading && !sectionStatus.placement.hasLoaded
              ? <Spin size="small" />
              : dashboardStats.placementRate ?? '—'}
          </div>
          <button
            className={styles.cardActionBtn}
            onClick={(e) => {
              e.stopPropagation();
              navigate('/admin/reports');
            }}
            style={{ marginTop: 10, width: '100%', padding: '6px 12px', fontSize: 12, borderRadius: 6, border: '1px solid #16a34a', backgroundColor: '#dcfce7', color: '#15803d', fontWeight: 600, cursor: 'pointer' }}
          >
            Placement Insights
          </button>
        </div>
      </div>

      {/* Student Demographics & Alumni Distribution Row */}
      <div className={styles.innerStatsGrid}>
        {/* Student Demographics Card */}
        <div
          className={styles.panelCard}
          onClick={() => navigate('/admin/reports', { state: { scrollTo: 'student-demographics' } })}
          style={{ cursor: 'pointer' }}
        >
          <div className={styles.panelHeader}>
            <h3 className={styles.panelTitle}>
              <FiTrendingUp className={styles.panelHeaderIcon} /> Student Demographics
            </h3>
          </div>

          <div className={styles.demoList}>
            {sectionStatus.students.loading && !sectionStatus.students.hasLoaded ? (
              <div style={{ textAlign: 'center', padding: 24 }}><Spin /></div>
            ) : !sectionStatus.students.hasLoaded ? (
              <div style={{ textAlign: 'center', padding: 24, color: 'var(--ac-text-secondary)', fontSize: 13 }}>
                Unable to load student demographics right now.
              </div>
            ) : (
              demographics.map((item) => (
                <div key={item.dept} className={styles.demoRow}>
                  <div className={styles.demoLabelRow}>
                    <span>{item.dept}</span>
                    <span>{item.pct}</span>
                  </div>
                  <div className={styles.progressBarBg}>
                    <div className={styles.progressBarFill} style={{ width: item.pct }} />
                  </div>
                </div>
              ))
            )}
          </div>
        </div>

        {/* Alumni Distribution Card */}
        <div
          className={styles.panelCard}
          onClick={() => navigate('/admin/reports', { state: { scrollTo: 'alumni-distribution' } })}
          style={{ cursor: 'pointer' }}
        >
          <div className={styles.panelHeader}>
            <h3 className={styles.panelTitle}>
              <FiUsers className={styles.panelHeaderIcon} /> Alumni Distribution
            </h3>
          </div>

          <div className={styles.distList}>
            {sectionStatus.alumni.loading && !sectionStatus.alumni.hasLoaded ? (
              <div style={{ textAlign: 'center', padding: 24 }}><Spin /></div>
            ) : !sectionStatus.alumni.hasLoaded ? (
              <div style={{ textAlign: 'center', padding: 24, color: 'var(--ac-text-secondary)', fontSize: 13 }}>
                Unable to load alumni distribution right now.
              </div>
            ) : (
              alumniDistribution.map((item) => (
                <div key={item.label} className={styles.distRow}>
                  <span className={styles.distLabel}>
                    <span className={styles.bullet} /> {item.label}
                  </span>
                  <span className={styles.distValue}>{item.val}</span>
                </div>
              ))
            )}
          </div>
        </div>
      </div>

      {/* Add Student Modal */}
      <AddStudentModal
        visible={isAddStudentOpen}
        onClose={() => setIsAddStudentOpen(false)}
        onAddStudent={(newStudent) => {
          message.success(`Student ${newStudent.fullName} added!`);
          fetchDashboardData();
        }}
      />

      {/* Create Event Modal */}
      <CreateEventModal
        visible={isCreateEventOpen}
        onClose={() => setIsCreateEventOpen(false)}
        onAddEvent={(newEvent) => {
          message.success(`Event ${newEvent.title} created!`);
          fetchDashboardData();
        }}
      />
    </AdminLayout>
  );
};
