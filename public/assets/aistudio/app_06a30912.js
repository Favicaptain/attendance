// Main Application Logic

let dashboardChartInstance = null;
let pendingRegisterSession = null;
let dashboardCacheSignature = '';

/* CONFIG MANAGEMENT */
function getConfig() {
  const cfg = localStorage.getItem('app_config');
  return cfg ? JSON.parse(cfg) : null;
}

function saveConfig(config) {
  localStorage.setItem('app_config', JSON.stringify(config));
}

function calculateTermInfo(firstMondayStr) {
  if (!firstMondayStr) return { weekNum: 1, formattedDate: '' };
  const firstMonday = new Date(firstMondayStr + 'T00:00:00');
  const today = new Date();
  firstMonday.setHours(0, 0, 0, 0);
  const todayZero = new Date(today.getFullYear(), today.getMonth(), today.getDate());

  const diffTime = todayZero - firstMonday;
  const diffDays = Math.floor(diffTime / (1000 * 60 * 60 * 24));

  let weekNum = 1;
  if (diffDays >= 0) weekNum = Math.floor(diffDays / 7) + 1;

  const options = { weekday: 'long', year: 'numeric', month: 'short', day: 'numeric' };
  return {
    weekNum: weekNum,
    formattedDate: todayZero.toLocaleDateString('en-US', options)
  };
}

/* UI FUNCTIONS */
function hideSetupModal() {
  const modal = document.getElementById('setupModal');
  if (modal) {
    modal.classList.add('hidden');
    modal.style.display = 'none';
  }
}

function showSetupModal() {
  const modal = document.getElementById('setupModal');
  if (modal) {
    modal.classList.remove('hidden');
    modal.style.display = 'flex';
  }
}

/* ============================================================
 * ATTENDANCE MODE UI (Live / Sandbox pill + banner)
 * ============================================================ */

function ensureModeToggle() {
  const header = document.querySelector('.header');
  if (!header) return null;
  let pill = document.getElementById('attendanceModePill');
  if (pill) return pill;
  pill = document.createElement('button');
  pill.id = 'attendanceModePill';
  pill.className = 'attendance-mode-pill';
  pill.addEventListener('click', openAttendanceModeMenu);
  const avatar = document.getElementById('displayAvatar');
  if (avatar && avatar.parentNode === header) header.insertBefore(pill, avatar);
  else header.appendChild(pill);
  return pill;
}

function applyAttendanceModeUI() {
  const pill = ensureModeToggle();
  const mode = (typeof getAttendanceMode === 'function') ? getAttendanceMode() : 'live';
  const overlaySize = (typeof getSandboxOverlaySize === 'function') ? getSandboxOverlaySize() : 0;

  if (pill) {
    pill.classList.toggle('sandbox', mode === 'sandbox');
    const label = mode === 'sandbox'
      ? (overlaySize > 0 ? `Sandbox · ${overlaySize}` : 'Sandbox')
      : 'Live';
    pill.innerHTML = `<span class="mode-dot"></span> ${label}`;
    pill.title = mode === 'sandbox'
      ? 'Sandbox mode — simulated sessions, live data untouched.'
      : 'Live mode — attendance writes go to real records.';
  }
  document.body.dataset.attendanceMode = mode;

  const existing = document.getElementById('sandboxBanner');
  const dash = document.getElementById('view-dashboard');
  if (mode === 'sandbox' && dash && !existing) {
    const b = document.createElement('div');
    b.id = 'sandboxBanner';
    b.className = 'sandbox-banner';
    b.innerHTML = `🧪 <strong>Sandbox mode</strong> — simulated sessions only. Live records are untouched. Overlay: ${overlaySize} session${overlaySize === 1 ? '' : 's'}. <button onclick="openAttendanceModeMenu()" style="margin-left:auto;background:none;border:none;color:inherit;font-weight:700;cursor:pointer;text-decoration:underline;">Exit / Merge</button>`;
    const heading = dash.querySelector('.dashboard-section-heading');
    if (heading) heading.insertAdjacentElement('afterend', b);
    else dash.insertBefore(b, dash.firstChild);
  } else if (mode !== 'sandbox' && existing) {
    existing.remove();
  }
}

async function openAttendanceModeMenu() {
  const mode = getAttendanceMode();
  const overlaySize = getSandboxOverlaySize();

  if (mode === 'live') {
    const choice = await appChoice(
      'Enter Sandbox mode to simulate future attendance. Live records will not be changed while sandbox is active.',
      [
        { label: 'Enter Sandbox', value: 'enter', style: 'primary' }
      ],
      { title: 'Sandbox', cancelText: 'Cancel' }
    );
    if (choice === 'enter') {
      enterSandboxMode();
      applyAttendanceModeUI();
      await refreshUI();
      showToast('Sandbox mode enabled — nothing is saved to live data', 'info');
    }
    return;
  }

  const choice = await appChoice(
    `You have ${overlaySize} simulated session${overlaySize === 1 ? '' : 's'} in sandbox.\n\nWhat would you like to do?`,
    [
      { label: 'Merge into live', value: 'merge', style: 'primary' },
      { label: 'Discard and exit', value: 'discard', style: 'danger' },
      { label: 'Stay in sandbox', value: 'stay', style: 'secondary' }
    ],
    { title: 'Exit Sandbox', cancelText: null }
  );
  if (!choice || choice === 'stay') return;

  if (choice === 'merge') {
    if (overlaySize === 0) {
      discardSandbox();
      applyAttendanceModeUI();
      await refreshUI();
      showToast('Sandbox was empty — exited', 'info');
      return;
    }
    const ok = await appConfirm(
      `Merge ${overlaySize} sandbox session${overlaySize === 1 ? '' : 's'} into live attendance? Existing live entries for the same date/session will be overwritten.`,
      { title: 'Merge into live', confirmText: 'Merge', danger: false }
    );
    if (!ok) return;
    showLoading();
    const { merged, failed } = await mergeSandboxToLive();
    hideLoading();
    applyAttendanceModeUI();
    await refreshUI();
    showToast(
      failed > 0
        ? `Merged ${merged} session${merged === 1 ? '' : 's'} (${failed} failed)`
        : `Merged ${merged} session${merged === 1 ? '' : 's'} into live attendance`,
      failed > 0 ? 'warn' : 'success'
    );
    return;
  }

  discardSandbox();
  applyAttendanceModeUI();
  await refreshUI();
  showToast('Sandbox discarded — live data unchanged', 'info');
}

function updateHeaderAndProfileInputs() {
  const cfg = getConfig();
  if (!cfg) return;

  const cal = calculateTermInfo(cfg.firstMonday);
  const displaySchoolName = document.getElementById('displaySchoolName');
  const displayClassName = document.getElementById('displayClassName');
  const displayTermInfo = document.getElementById('displayTermInfo');
  const displayAvatar = document.getElementById('displayAvatar');

  if (displaySchoolName) displaySchoolName.textContent = cfg.schoolName;
  if (displayClassName) displayClassName.textContent = cfg.className;
  if (displayTermInfo) displayTermInfo.textContent = `${cfg.term} • Week ${cal.weekNum} • ${cal.formattedDate}`;

  const initials = cfg.teacherName.split(' ').map(n => n[0]).join('').substring(0, 2).toUpperCase();
  if (displayAvatar) displayAvatar.textContent = initials || 'TR';

  const profSchoolName = document.getElementById('profSchoolName');
  const profTeacherName = document.getElementById('profTeacherName');
  const profClassName = document.getElementById('profClassName');
  const profFirstMonday = document.getElementById('profFirstMonday');
  const profTermSelect = document.getElementById('profTermSelect');
  const profNumWeeks = document.getElementById('profNumWeeks');

  if (profSchoolName) profSchoolName.value = cfg.schoolName;
  if (profTeacherName) profTeacherName.value = cfg.teacherName;
  if (profClassName) profClassName.value = cfg.className;
  if (profFirstMonday) profFirstMonday.value = cfg.firstMonday;
  if (profTermSelect) profTermSelect.value = cfg.term;
  if (profNumWeeks) profNumWeeks.value = cfg.numWeeks;

  applyAttendanceModeUI();
}

function computeDashboardSignature(students, attendance) {
  const ids = students.map(s => s.id).sort((a, b) => a - b).join(',');
  const recs = attendance
    .map(a => {
      const inner = Object.entries(a.records || {})
        .map(([k, v]) => `${k}:${v}`)
        .sort()
        .join('|');
      return `${a.key}=${inner}`;
    })
    .sort()
    .join(',');
  return `${students.length}|${attendance.length}|${ids}|${recs}`;
}

/* RENDER DASHBOARD */
async function renderDashboard(force = false) {
  const students = await getStoreData('students');
  const attendance = await getStoreData('attendance');

  if (typeof applyAttendanceModeUI === 'function') applyAttendanceModeUI();

  const sig = computeDashboardSignature(students, attendance);
  if (!force && sig === dashboardCacheSignature) {
    updateTodayAtAGlance(students, attendance);
    return;
  }
  dashboardCacheSignature = sig;

  const activeStudents = students.filter(s => !s.archived);

  const todayISO = todayIso();
  const amKey = `${todayISO}_AM`;
  const pmKey = `${todayISO}_PM`;
  const amRecord = attendance.find(a => a.key === amKey);
  const pmRecord = attendance.find(a => a.key === pmKey);

  const morningStatusText = document.getElementById('morningStatusText');
  const morningDesc = document.getElementById('morningDesc');
  const afternoonStatusText = document.getElementById('afternoonStatusText');
  const afternoonDesc = document.getElementById('afternoonDesc');

  if (amRecord) {
    if (morningStatusText) morningStatusText.textContent = 'Morning Register Marked';
    if (morningDesc) morningDesc.textContent = `${Object.keys(amRecord.records || {}).length} students recorded.`;
  } else {
    if (morningStatusText) morningStatusText.textContent = 'Morning Register Pending';
    if (morningDesc) morningDesc.textContent = "Take attendance for today's morning session.";
  }

  if (pmRecord) {
    if (afternoonStatusText) afternoonStatusText.textContent = 'Afternoon Register Marked';
    if (afternoonDesc) afternoonDesc.textContent = `${Object.keys(pmRecord.records || {}).length} students recorded.`;
  } else {
    if (afternoonStatusText) afternoonStatusText.textContent = 'Afternoon Register Pending';
    if (afternoonDesc) afternoonDesc.textContent = "Take attendance for today's afternoon session.";
  }

  const morningBtn = document.getElementById('morningRegisterBtn');
  const afternoonBtn = document.getElementById('afternoonRegisterBtn');

  if (morningBtn) {
    if (amRecord) {
      morningBtn.textContent = 'Morning Register Taken';
      morningBtn.style.background = 'rgba(255,255,255,0.35)';
    } else {
      morningBtn.textContent = 'Take Morning Register';
      morningBtn.style.background = 'rgba(255,255,255,0.25)';
    }
  }

  if (afternoonBtn) {
    if (pmRecord) {
      afternoonBtn.textContent = 'Afternoon Register Taken';
      afternoonBtn.style.background = 'rgba(255,255,255,0.35)';
    } else {
      afternoonBtn.textContent = 'Take Afternoon Register';
      afternoonBtn.style.background = 'rgba(255,255,255,0.25)';
    }
  }

  let totalPossible = 0, totalPresent = 0;
  const studentStats = {};
  activeStudents.forEach(s => {
    studentStats[s.id] = { name: s.name, gender: s.gender, present: 0, total: 0 };
  });

  let morningPresent = 0, morningTotal = 0;
  let afternoonPresent = 0, afternoonTotal = 0;

  attendance.forEach(session => {
    const sessionType = session.session || (session.key && session.key.includes('_AM') ? 'AM' : 'PM');

    const filteredRecords = {};
    Object.entries(session.records || {}).forEach(([stdId, status]) => {
      const numericId = parseInt(stdId, 10);
      if (studentStats[numericId]) {
        filteredRecords[stdId] = status;
        studentStats[numericId].total++;
        totalPossible++;
        if (status === 'present' || status === 'P') {
          studentStats[numericId].present++;
          totalPresent++;
        }
      }
    });

    const presentCount = Object.values(filteredRecords).filter(v => v === 'present' || v === 'P').length;
    const totalCount = Object.keys(filteredRecords).length;

    if (sessionType === 'AM') {
      morningPresent += presentCount;
      morningTotal += totalCount;
    } else if (sessionType === 'PM') {
      afternoonPresent += presentCount;
      afternoonTotal += totalCount;
    }
  });

  const termAvg = totalPossible > 0 ? ((totalPresent / totalPossible) * 100).toFixed(1) : '0.0';
  const dashTermAvg = document.getElementById('dashTermAvg');
  const dashDaysMarked = document.getElementById('dashDaysMarked');

  if (dashTermAvg) dashTermAvg.textContent = `${termAvg}%`;
  if (dashDaysMarked) dashDaysMarked.textContent = attendance.length;

  let defaultersCount = 0, perfectCount = 0;
  const attentionContainer = document.getElementById('dashAttentionList');
  if (attentionContainer) {
    attentionContainer.innerHTML = '';

    Object.values(studentStats).forEach(st => {
      if (st.total > 0) {
        const pct = (st.present / st.total) * 100;
        if (pct < 60) {
          defaultersCount++;
          const item = document.createElement('div');
          item.className = 'student-item';
          item.innerHTML = `<div><strong>${escapeHtml(st.name)}</strong> (${escapeHtml(st.gender)})</div><div style="color:var(--danger);font-weight:700">${pct.toFixed(0)}%</div>`;
          attentionContainer.appendChild(item);
        }
        if (pct === 100) perfectCount++;
      }
    });

    if (defaultersCount === 0) attentionContainer.innerHTML = '<p class="empty-msg">No students need attention.</p>';
  }

  const dashDefaulters = document.getElementById('dashDefaulters');
  const dashPerfect = document.getElementById('dashPerfect');
  if (dashDefaulters) dashDefaulters.textContent = defaultersCount;
  if (dashPerfect) dashPerfect.textContent = perfectCount;

  const morningRate = morningTotal > 0 ? (morningPresent / morningTotal) * 100 : 0;
  const afternoonRate = afternoonTotal > 0 ? (afternoonPresent / afternoonTotal) * 100 : 0;

  const statsGrid = document.querySelector('.stats-grid');
  if (statsGrid) {
    let sessionCard = document.getElementById('sessionAttendanceCard');
    if (!sessionCard) {
      sessionCard = document.createElement('div');
      sessionCard.id = 'sessionAttendanceCard';
      sessionCard.className = 'card';
      statsGrid.insertAdjacentElement('afterend', sessionCard);
    }
    sessionCard.innerHTML = `
      <div class="section-title">Session Attendance</div>
      <div style="display:grid;grid-template-columns:1fr 1fr;gap:12px;">
        <div style="text-align:center;padding:8px;background:var(--bg-main);border-radius:12px;">
          <div style="font-size:24px;font-weight:700;color:var(--primary);">${morningPresent}</div>
          <div style="font-size:12px;color:var(--text-muted);">Morning Present</div>
          <div style="font-size:12px;color:var(--text-muted);">(${morningRate.toFixed(1)}%)</div>
        </div>
        <div style="text-align:center;padding:8px;background:var(--bg-main);border-radius:12px;">
          <div style="font-size:24px;font-weight:700;color:var(--primary);">${afternoonPresent}</div>
          <div style="font-size:12px;color:var(--text-muted);">Afternoon Present</div>
          <div style="font-size:12px;color:var(--text-muted);">(${afternoonRate.toFixed(1)}%)</div>
        </div>
      </div>
    `;
  }

  updateTodayAtAGlance(students, attendance);
  renderDashboardChart(attendance, getConfig(), activeStudents);
}

function updateTodayAtAGlance(students, attendance) {
  const gridSide = document.querySelector('.grid-side');
  if (!gridSide) return;

  let card = document.getElementById('todayAtAGlance');
  if (!card) {
    card = document.createElement('div');
    card.id = 'todayAtAGlance';
    card.className = 'card';
    gridSide.insertBefore(card, gridSide.firstChild);
  }

  const todayISO = todayIso();
  const todayLabel = new Date(todayISO + 'T00:00:00').toLocaleDateString('en-US', {
    weekday: 'long', month: 'short', day: 'numeric'
  });

  const amRecord = attendance.find(a => a.key === `${todayISO}_AM`);
  const pmRecord = attendance.find(a => a.key === `${todayISO}_PM`);

  const activeStudents = students.filter(s => !s.archived);
  const activeIds = new Set(activeStudents.map(s => s.id));

  function summarise(record) {
    if (!record) return { taken: false, present: 0, absent: 0, total: 0 };
    let present = 0, absent = 0, total = 0;
    Object.entries(record.records || {}).forEach(([stdId, v]) => {
      if (!activeIds.has(parseInt(stdId, 10))) return;
      total++;
      if (v === 'present') present++;
      else if (v === 'absent') absent++;
    });
    return { taken: true, present, absent, total };
  }

  const am = summarise(amRecord);
  const pm = summarise(pmRecord);

  const hour = new Date().getHours();
  const currentSession = hour < 12 ? 'AM' : 'PM';
  const currentTaken = currentSession === 'AM' ? am.taken : pm.taken;

  card.innerHTML = `
    <div class="section-title">Today at a Glance</div>
    <div style="font-size:12px;color:var(--text-muted);margin-bottom:10px;">${todayLabel}</div>

    <div class="glance-row">
      <div class="glance-session ${am.taken ? 'done' : 'pending'}">
        <div class="glance-tag">AM</div>
        ${am.taken
          ? `<div class="glance-line">${am.present} present</div>
             <div class="glance-line muted">${am.absent} absent</div>`
          : `<div class="glance-line pending-text">Pending</div>`}
      </div>
      <div class="glance-session ${pm.taken ? 'done' : 'pending'}">
        <div class="glance-tag">PM</div>
        ${pm.taken
          ? `<div class="glance-line">${pm.present} present</div>
             <div class="glance-line muted">${pm.absent} absent</div>`
          : `<div class="glance-line pending-text">Pending</div>`}
      </div>
    </div>

    <div style="margin-top:12px;font-size:12px;color:var(--text-muted);">
      ${activeStudents.length} active students
    </div>

    ${!currentTaken
      ? `<button class="btn-primary" style="margin-top:12px;background:var(--primary);color:#fff;" onclick="openRegisterWithSession('${currentSession}')">
           Open ${currentSession} Register
         </button>`
      : `<button class="btn-secondary" style="margin-top:12px;width:100%;" onclick="openRegisterWithSession('${currentSession}')">
           Review ${currentSession} Register
         </button>`}
  `;
}

function renderDashboardChart(attendance, config, activeStudentsOverride) {
  if (typeof Chart === 'undefined') return;
  const canvas = document.getElementById('dashboardChart');
  if (!canvas) return;

  const activeStudents = activeStudentsOverride
    || (window.__activeStudentsCache || []);
  const data = computeWeeklyRates(attendance, config, activeStudents);
  if (dashboardChartInstance) dashboardChartInstance.destroy();

  if (!data.labels.length) {
    canvas.style.display = 'none';
    return;
  }
  canvas.style.display = 'block';

  dashboardChartInstance = new Chart(canvas, {
    type: 'bar',
    data: {
      labels: data.labels,
      datasets: [{
        label: 'Attendance Rate (%)',
        data: data.rates,
        backgroundColor: 'rgba(0, 122, 255, 0.6)',
        borderColor: 'rgba(0, 122, 255, 1)',
        borderWidth: 1,
        borderRadius: 6,
        barPercentage: 0.75,
        categoryPercentage: 0.8
      }]
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      plugins: { legend: { display: false } },
      scales: {
        y: { beginAtZero: true, max: 100, ticks: { stepSize: 25 } },
        x: { ticks: { maxRotation: 45, minRotation: 45, font: { size: 10 } } }
      }
    }
  });
}

function computeWeeklyRates(attendance, config, activeStudents) {
  if (!config || !config.firstMonday) return { labels: [], rates: [] };

  const firstMonday = new Date(config.firstMonday + 'T00:00:00');
  const today = new Date();
  today.setHours(0, 0, 0, 0);

  const diffDays = Math.floor((today - firstMonday) / (1000 * 60 * 60 * 24));
  if (diffDays < 0) return { labels: [], rates: [] };

  const currentWeek = Math.floor(diffDays / 7) + 1;
  const numWeeks = config.numWeeks || 12;

  const maxWeek = Math.min(currentWeek, numWeeks);
  const minWeek = Math.max(1, maxWeek - 5);

  const activeIds = new Set((activeStudents || []).map(s => String(s.id)));

  const labels = [];
  const rates = [];

  for (let w = minWeek; w <= maxWeek; w++) {
    const weekStart = new Date(firstMonday);
    weekStart.setDate(weekStart.getDate() + (w - 1) * 7);
    const weekEnd = new Date(weekStart);
    weekEnd.setDate(weekEnd.getDate() + 4);

    const weekRecords = attendance.filter(r => {
      if (!r.date) return false;
      const date = new Date(r.date + 'T00:00:00');
      return date >= weekStart && date <= weekEnd;
    });

    let present = 0, total = 0;
    weekRecords.forEach(r => {
      Object.entries(r.records || {}).forEach(([stdId, status]) => {
        if (activeIds.size > 0 && !activeIds.has(String(stdId))) return;
        total++;
        if (status === 'present' || status === 'P') present++;
      });
    });
    const rate = total > 0 ? (present / total) * 100 : 0;
    labels.push(`Wk ${w}`);
    rates.push(parseFloat(rate.toFixed(1)));
  }

  return { labels, rates };
}

/* NAVIGATION with lazy loading */
const loadedScripts = new Set();

function loadScript(src) {
  return new Promise((resolve, reject) => {
    if (loadedScripts.has(src)) { resolve(); return; }
    const script = document.createElement('script');
    script.src = src;
    script.onload = () => { loadedScripts.add(src); resolve(); };
    script.onerror = reject;
    document.body.appendChild(script);
  });
}

window.switchTab = async function (target) {
  console.log('Switching to tab:', target);

  if (target === 'register' && !window.initRegisterPage) {
    showLoading();
    await loadScript('register.js');
    hideLoading();
  } else if (target === 'students' && !window.initStudentsPage) {
    showLoading();
    await loadScript('students.js');
    hideLoading();
  } else if (target === 'holiday' && !window.initHolidaysPage) {
    showLoading();
    await loadScript('holidays.js');
    hideLoading();
  } else if (target === 'reports' && !window.initReportsPage) {
    showLoading();
    await loadScript('reports.js');
    hideLoading();
  } else if (target === 'profile' && !window.initProfilePage) {
    showLoading();
    await loadScript('profile.js');
    hideLoading();
  }

  document.querySelectorAll('.nav-item').forEach(nav => nav.classList.remove('active'));
  const activeNav = document.querySelector(`.nav-item[data-target="${target}"]`);
  if (activeNav) activeNav.classList.add('active');

  document.querySelectorAll('.app-view').forEach(view => view.classList.remove('active'));
  const targetView = document.getElementById(`view-${target}`);
  if (targetView) {
    targetView.classList.add('active');
  } else {
    console.warn('View not found:', target);
    return;
  }

  if (target === 'dashboard') await renderDashboard();
  if (target === 'register' && typeof initRegisterPage === 'function') await initRegisterPage();
  if (target === 'students' && typeof initStudentsPage === 'function') await initStudentsPage();
  if (target === 'holiday' && typeof initHolidaysPage === 'function') await initHolidaysPage();
  if (target === 'reports' && typeof initReportsPage === 'function') await initReportsPage();
  if (target === 'profile' && typeof initProfilePage === 'function') await initProfilePage();
};

window.openRegisterWithSession = async function (session) {
  pendingRegisterSession = (session === 'AM' || session === 'PM') ? session : null;
  if (typeof window.switchTab === 'function') await window.switchTab('register');
};

window.consumePendingRegisterSession = function () {
  const s = pendingRegisterSession;
  pendingRegisterSession = null;
  return s;
};

async function refreshUI() {
  updateHeaderAndProfileInputs();
  await renderDashboard(true);
}

/* FORM HANDLERS */
function handleFirstSetup(e) {
  e.preventDefault();
  const firstMonday = document.getElementById('firstMonday').value;
  const numWeeks = document.getElementById('numWeeks').value;
  const error = validateTermConfig({ firstMonday, numWeeks });
  if (error) {
    showToast(error, 'error');
    return;
  }
  const config = {
    schoolName: document.getElementById('schoolName').value.trim(),
    teacherName: document.getElementById('teacherName').value.trim(),
    className: document.getElementById('className').value.trim(),
    firstMonday,
    term: document.getElementById('termSelect').value,
    numWeeks: parseInt(numWeeks, 10)
  };
  saveConfig(config);
  hideSetupModal();
  refreshUI();
}

/* BACKUP REMINDER */
async function checkBackupReminder() {
  const lastBackup = localStorage.getItem('lastBackupDate');
  const cfg = getConfig();
  if (!cfg) return;

  const students = await getStoreData('students') || [];
  const attendance = await getStoreData('attendance') || [];
  if (students.length === 0 && attendance.length === 0) return;

  if (!lastBackup) {
    showToast('Tip: Back up your data from Profile → Backup Data.', 'info');
    return;
  }

  const daysSince = (Date.now() - new Date(lastBackup).getTime()) / (1000 * 60 * 60 * 24);
  if (daysSince >= 7) {
    showToast('It has been over 7 days since your last backup. Please back up your data.', 'warn');
  }
}

/* FATAL ERROR SCREEN */
function showFatalError(message) {
  const container = document.getElementById('appRoot') || document.body;
  container.innerHTML = `
    <div class="fatal-error">
      <svg width="48" height="48" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5">
        <circle cx="12" cy="12" r="10"/>
        <line x1="12" y1="8" x2="12" y2="12"/>
        <line x1="12" y1="16" x2="12.01" y2="16"/>
      </svg>
      <h2>App cannot start</h2>
      <p>${escapeHtml(message || 'Unknown error')}</p>
      <p class="fatal-hint">This app requires a modern browser with IndexedDB support.</p>
    </div>
  `;
}

/* INITIALIZATION */
window.addEventListener('DOMContentLoaded', async () => {
  console.log('DOM loaded, initializing app...');

  try {
    await initDB();
  } catch (err) {
    console.error('[app] initDB failed:', err);
    // One retry — a VersionError or blocked open can succeed after the
    // other connection is released.
    try {
      await new Promise(r => setTimeout(r, 250));
      await initDB();
    } catch (err2) {
      console.error('[app] initDB retry failed:', err2);
      showFatalError('IndexedDB could not be opened: ' + (err2 && err2.message ? err2.message : err2));
      return;
    }
  }

  await migrateFromLocalStorageIfNeeded();

  const sweep = await sweepOrphanAttendance();
  if (sweep.orphans > 0 || sweep.migrated > 0) {
    const parts = [];
    if (sweep.orphans > 0) parts.push(`${sweep.orphans} orphaned entr${sweep.orphans === 1 ? 'y' : 'ies'}`);
    if (sweep.migrated > 0) parts.push(`${sweep.migrated} legacy status${sweep.migrated === 1 ? '' : 'es'}`);
    showToast('Cleaned up ' + parts.join(' and ') + '.', 'info');
  }

  injectNavbar('dashboard');

  const cfg = getConfig();
  if (!cfg) {
    showSetupModal();
  } else {
    hideSetupModal();
    await refreshUI();
  }

  applyAttendanceModeUI();
  window.addEventListener('attendance-mode-changed', () => applyAttendanceModeUI());

  // Warn if the user closes/reloads with unsaved sandbox sessions.
  window.addEventListener('beforeunload', (e) => {
    if (getAttendanceMode() === 'sandbox' && getSandboxOverlaySize() > 0) {
      e.preventDefault();
      e.returnValue = '';
      return '';
    }
  });

  const setupForm = document.getElementById('setupForm');
  if (setupForm) setupForm.addEventListener('submit', handleFirstSetup);

  checkBackupReminder();
});

window.renderDashboard = renderDashboard;
window.refreshUI = refreshUI;
window.renderDashboardChart = renderDashboardChart;
window.openAttendanceModeMenu = openAttendanceModeMenu;
window.applyAttendanceModeUI = applyAttendanceModeUI;