// Reports Page Logic

let reportsState = {
  view: 'termly',
  weekData: [],
  termData: null,
  selectedWeek: 1,
  dailyDate: '',
  dailySort: 'name',
  termlySort: 'rate',
  weeklySort: 'rate',
  dateRange: { start: '', end: '' },
  chartInstance: null,
  cachedSignature: '',
  holidaySet: new Set()
};

function computeReportsSignature(attendance, students, holidayCount) {
  const aKeys = attendance.map(a => a.key).sort().join(',');
  const sIds = students.map(s => s.id).sort((a, b) => a - b).join(',');
  return `${attendance.length}|${students.length}|${holidayCount}|${aKeys}|${sIds}`;
}

function isWeekendDateReport(dateStr) {
  if (!dateStr) return false;
  const d = new Date(dateStr + 'T00:00:00');
  if (isNaN(d.getTime())) return false;
  const day = d.getDay();
  return day === 0 || day === 6;
}

function getWeekdaysInRange(startIso, endIso, holidaySet) {
  const days = [];
  if (!startIso || !endIso) return days;
  const cursor = new Date(startIso + 'T00:00:00');
  const end = new Date(endIso + 'T00:00:00');
  if (isNaN(cursor.getTime()) || isNaN(end.getTime())) return days;
  while (cursor <= end) {
    const ds = toLocalIso(cursor);
    if (!isWeekendDateReport(ds) && !holidaySet.has(ds)) days.push(ds);
    cursor.setDate(cursor.getDate() + 1);
  }
  return days;
}

/* ---- Daily-status display helpers ---- */

function dailyStatusClass(status) {
  if (status === 'present') return 'present';
  if (status === 'absent') return 'absent';
  if (status === 'holiday') return 'holiday';
  return 'unmarked';
}

function dailyStatusLetter(status) {
  if (status === 'present') return 'P';
  if (status === 'absent') return 'A';
  if (status === 'holiday') return 'H';
  return '·';
}

function dailyStatusLabel(status) {
  if (status === 'present') return 'Present';
  if (status === 'absent') return 'Absent';
  if (status === 'holiday') return 'Holiday';
  return 'Not marked';
}

function dailyStatusLetterCSV(status) {
  if (status === 'present') return 'P';
  if (status === 'absent') return 'A';
  if (status === 'holiday') return 'H';
  return '-';
}

function dayHeaderLabelShort(iso) {
  if (!iso) return '';
  const d = new Date(iso + 'T00:00:00');
  if (isNaN(d.getTime())) return iso;
  const names = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
  return `${names[d.getDay()]} ${d.getDate()}`;
}

function dayHeaderLabelLong(iso) {
  if (!iso) return '';
  const d = new Date(iso + 'T00:00:00');
  if (isNaN(d.getTime())) return iso;
  const names = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
  const months = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  return `${names[d.getDay()]} ${d.getDate()} ${months[d.getMonth()]}`;
}

function isSandboxReportsMode() {
  return (typeof getAttendanceMode === 'function' && getAttendanceMode() === 'sandbox');
}

async function initReportsPage() {
  showLoading();
  const container = document.getElementById('reports-content');
  if (container) showSkeleton(container, 'chart');

  const students = await getStoreData('students');
  const attendance = await getStoreData('attendance');
  const holidays = await getStoreData('holidays') || [];
  const config = getConfig();

  reportsState.termData = { students, attendance, config };
  reportsState.holidaySet = new Set(holidays.map(h => h.date).filter(Boolean));
  reportsState.weekData = calculateWeeklyData(attendance, config, students);
  reportsState.dailyDate = todayIso();
  reportsState.dailySort = 'name';
  reportsState.termlySort = 'rate';
  reportsState.weeklySort = 'rate';

  if (config && config.firstMonday) {
    const termStart = new Date(config.firstMonday + 'T00:00:00');
    const termEnd = new Date(termStart);
    termEnd.setDate(termEnd.getDate() + (config.numWeeks * 7) - 1);
    reportsState.dateRange.start = toLocalIso(termStart);
    reportsState.dateRange.end = toLocalIso(termEnd);
  }

  reportsState.cachedSignature = computeReportsSignature(attendance, students, reportsState.holidaySet.size);

  renderReportsPage();
  hideLoading();
}

function calculateWeeklyData(attendance, config, students = []) {
  if (!config || !config.firstMonday) return [];

  const weeks = [];
  const firstMonday = new Date(config.firstMonday + 'T00:00:00');
  const numWeeks = config.numWeeks || 12;
  const holidaySet = reportsState.holidaySet;

  const nameMap = {}, genderMap = {};
  students.forEach(s => {
    nameMap[s.id] = s.name;
    genderMap[s.id] = s.gender;
  });

  for (let w = 1; w <= numWeeks; w++) {
    const weekStart = new Date(firstMonday);
    weekStart.setDate(weekStart.getDate() + (w - 1) * 7);
    const weekEnd = new Date(weekStart);
    weekEnd.setDate(weekEnd.getDate() + 4);

    const weekStartIso = toLocalIso(weekStart);
    const weekEndIso = toLocalIso(weekEnd);

    const dayIsos = [];
    for (let d = 0; d < 5; d++) {
      const date = new Date(weekStart);
      date.setDate(date.getDate() + d);
      dayIsos.push(toLocalIso(date));
    }

    const weekdays = dayIsos.filter(ds => !holidaySet.has(ds));

    const weekRecords = [];
    weekdays.forEach(ds => {
      const am = attendance.find(a => a.key === `${ds}_AM`);
      const pm = attendance.find(a => a.key === `${ds}_PM`);
      if (am) weekRecords.push(am);
      if (pm) weekRecords.push(pm);
    });

    let totalPresent = 0, totalAbsent = 0, totalStudents = 0;
    const studentStats = {};

    students.forEach(s => {
      if (s.archived) return;
      studentStats[s.id] = {
        present: 0,
        absent: 0,
        total: 0,
        name: nameMap[s.id] || s.name || 'Unknown',
        gender: genderMap[s.id] || s.gender || ''
      };
    });

    const dailyByStudent = {};
    students.forEach(s => {
      if (s.archived) return;
      dailyByStudent[String(s.id)] = {};
    });

    dayIsos.forEach(ds => {
      const isHolidayDay = holidaySet.has(ds);
      const amRec = isHolidayDay ? null : attendance.find(a => a.key === `${ds}_AM`);
      const pmRec = isHolidayDay ? null : attendance.find(a => a.key === `${ds}_PM`);

      students.forEach(s => {
        if (s.archived) return;
        let amStatus = 'unmarked';
        let pmStatus = 'unmarked';

        if (isHolidayDay) {
          amStatus = 'holiday';
          pmStatus = 'holiday';
        } else if (s.joinedDate && s.joinedDate > ds) {
          amStatus = 'absent';
          pmStatus = 'absent';
        } else {
          if (amRec?.records?.[s.id]) amStatus = amRec.records[s.id];
          if (pmRec?.records?.[s.id]) pmStatus = pmRec.records[s.id];
        }

        dailyByStudent[String(s.id)][ds] = { am: amStatus, pm: pmStatus };
      });
    });

    weekdays.forEach(ds => {
      const amRec = attendance.find(a => a.key === `${ds}_AM`);
      const pmRec = attendance.find(a => a.key === `${ds}_PM`);

      students.forEach(s => {
        if (s.archived) return;
        const stats = studentStats[s.id];

        if (s.joinedDate && s.joinedDate > ds) {
          stats.absent += 2;
          stats.total += 2;
          totalAbsent += 2;
          totalStudents += 2;
          return;
        }

        const amStatus = amRec?.records?.[s.id];
        const pmStatus = pmRec?.records?.[s.id];

        if (amStatus === 'present') { stats.present++; totalPresent++; }
        else if (amStatus === 'absent') { stats.absent++; totalAbsent++; }
        if (amStatus !== undefined) { stats.total++; totalStudents++; }

        if (pmStatus === 'present') { stats.present++; totalPresent++; }
        else if (pmStatus === 'absent') { stats.absent++; totalAbsent++; }
        if (pmStatus !== undefined) { stats.total++; totalStudents++; }
      });
    });

    const weekRate = totalStudents > 0 ? (totalPresent / totalStudents) * 100 : 0;
    const uniqueDays = new Set(weekRecords.map(r => r.date)).size;

    weeks.push({
      week: w,
      startDate: weekStartIso,
      endDate: weekEndIso,
      daysMarked: uniqueDays,
      totalStudents,
      totalPresent,
      totalAbsent,
      rate: weekRate,
      records: weekRecords,
      studentStats,
      dayIsos,
      dailyByStudent
    });
  }

  return weeks;
}

function filterAttendanceByDateRange(attendance, start, end) {
  if (!start || !end) return attendance;
  return attendance.filter(r => r.date >= start && r.date <= end);
}

function getWeekNumber(dateStr, config) {
  if (!config || !config.firstMonday) return null;
  const firstMonday = new Date(config.firstMonday + 'T00:00:00');
  const date = new Date(dateStr + 'T00:00:00');
  const diffDays = Math.floor((date - firstMonday) / (1000 * 60 * 60 * 24));
  if (diffDays < 0) return null;
  const weekNum = Math.floor(diffDays / 7) + 1;
  const numWeeks = config.numWeeks || 12;
  return weekNum > numWeeks ? null : weekNum;
}

function getWeeklyDailySummary(week) {
  const dayNames = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday'];
  const days = [];
  let weekTotalAM = 0, weekTotalPM = 0, weekTotalAll = 0;

  for (let d = 0; d < 5; d++) {
    const dayDate = new Date(week.startDate + 'T00:00:00');
    dayDate.setDate(dayDate.getDate() + d);
    const dateStr = toLocalIso(dayDate);
    const am = week.records.find(r => r.key === `${dateStr}_AM`);
    const pm = week.records.find(r => r.key === `${dateStr}_PM`);
    const amPresent = am ? Object.values(am.records || {}).filter(v => v === 'present').length : 0;
    const pmPresent = pm ? Object.values(pm.records || {}).filter(v => v === 'present').length : 0;
    const totalDay = amPresent + pmPresent;
    weekTotalAM += amPresent;
    weekTotalPM += pmPresent;
    weekTotalAll += totalDay;
    days.push({ day: dayNames[d], am: amPresent, pm: pmPresent, total: totalDay });
  }
  return { days, weekTotalAM, weekTotalPM, weekTotalAll };
}

function renderReportsPage() {
  const container = document.getElementById('reports-content');
  if (!container) return;

  const { view, weekData, termData, selectedWeek } = reportsState;
  if (!termData || !termData.config) {
    container.innerHTML = `
      <div class="reports-container">
        <div class="empty-state">
          <div class="empty-title">No data available</div>
          <div class="empty-subtitle">Please configure your class settings first</div>
        </div>
      </div>`;
    return;
  }

  const students = termData.students;
  const attendance = termData.attendance;
  const config = termData.config;
  const holidaySet = reportsState.holidaySet;

  let filteredAttendance = attendance;
  if (view === 'termly') {
    filteredAttendance = filterAttendanceByDateRange(attendance, reportsState.dateRange.start, reportsState.dateRange.end);
  }

  let termPresent = 0, termAbsent = 0, termTotal = 0;
  const studentTermStats = {};
  students.forEach(s => {
    if (s.archived) return;
    studentTermStats[s.id] = { name: s.name, gender: s.gender, present: 0, absent: 0, total: 0, rate: 0 };
  });

  filteredAttendance.forEach(record => {
    Object.entries(record.records || {}).forEach(([stdId, status]) => {
      if (studentTermStats[stdId]) {
        studentTermStats[stdId].total++;
        termTotal++;
        if (status === 'present') { studentTermStats[stdId].present++; termPresent++; }
        else if (status === 'absent') { studentTermStats[stdId].absent++; termAbsent++; }
      }
    });
  });

  if (view === 'termly') {
    const termDays = getWeekdaysInRange(reportsState.dateRange.start, reportsState.dateRange.end, holidaySet);
    const markedDatesByStudent = {};
    filteredAttendance.forEach(record => {
      if (!record.records) return;
      Object.keys(record.records).forEach(stdId => {
        if (!markedDatesByStudent[stdId]) markedDatesByStudent[stdId] = new Set();
        markedDatesByStudent[stdId].add(record.date);
      });
    });

    students.forEach(s => {
      if (s.archived) return;
      if (!s.joinedDate) return;
      const stats = studentTermStats[s.id];
      if (!stats) return;
      const marked = markedDatesByStudent[s.id] || new Set();
      let preJoinCount = 0;
      termDays.forEach(d => {
        if (s.joinedDate > d && !marked.has(d)) preJoinCount++;
      });
      if (preJoinCount > 0) {
        const sessions = preJoinCount * 2;
        stats.absent += sessions;
        stats.total += sessions;
        termAbsent += sessions;
        termTotal += sessions;
      }
    });
  }

  Object.values(studentTermStats).forEach(stats => {
    if (stats.total > 0) stats.rate = (stats.present / stats.total) * 100;
  });

  const termRate = termTotal > 0 ? (termPresent / termTotal) * 100 : 0;
  const totalSessions = filteredAttendance.length;
  const uniqueDates = new Set(filteredAttendance.map(r => r.date).filter(Boolean));
  const totalDays = uniqueDates.size;

  const sandboxBadge = isSandboxReportsMode() ? ' · 🧪 Sandbox' : '';
  const sandboxBanner = isSandboxReportsMode() ? `
    <div class="sandbox-banner" style="margin-bottom:12px;">
      🧪 <strong>Sandbox mode</strong> — reports reflect simulated attendance only.
    </div>` : '';

  container.innerHTML = `
    <div class="reports-container">
      ${sandboxBanner}
      <div class="reports-header">
        <div>
          <div class="reports-title">Attendance Reports</div>
          <div class="reports-subtitle">${escapeHtml(config.className)} · ${escapeHtml(config.term)}${sandboxBadge}</div>
        </div>
        <div class="reports-view-toggle">
          <button class="view-btn ${view === 'termly' ? 'active' : ''}" onclick="switchReportsView('termly')">Termly</button>
          <button class="view-btn ${view === 'weekly' ? 'active' : ''}" onclick="switchReportsView('weekly')">Weekly</button>
          <button class="view-btn ${view === 'daily' ? 'active' : ''}" onclick="switchReportsView('daily')">Daily</button>
        </div>
      </div>

      <div class="report-action-bar">
        <button onclick="exportReport('csv')" class="btn-secondary">Export CSV</button>
        <button onclick="exportReport('json')" class="btn-secondary">Export JSON</button>
        <button onclick="openShareMenu()" class="btn-secondary">Share</button>
        <button onclick="printCurrentReport()" class="btn-secondary">Print</button>
        <button onclick="openImportAttendance()" class="btn-secondary">Import Attendance</button>
      </div>

      ${view === 'termly' ? renderTermlyReport(termData, studentTermStats, termRate, totalDays, totalSessions, filteredAttendance) :
        view === 'weekly' ? renderWeeklyReport(weekData, selectedWeek) :
        renderDailyReport(termData, studentTermStats, attendance)}
    </div>
  `;
}

function renderTermlyReport(termData, studentStats, termRate, totalDays, totalSessions, filteredAttendance) {
  const students = termData.students;
  const sortBy = reportsState.termlySort;

  let ranked = Object.values(studentStats).map(s => ({
    ...s,
    rate: s.total > 0 ? (s.present / s.total) * 100 : 0
  }));

  if (sortBy === 'name') ranked.sort((a, b) => a.name.localeCompare(b.name));
  else if (sortBy === 'gender') ranked.sort((a, b) => {
    const gA = genderSortRank(a.gender), gB = genderSortRank(b.gender);
    if (gA !== gB) return gA - gB;
    return a.name.localeCompare(b.name);
  });
  else ranked.sort((a, b) => b.rate - a.rate);

  const defaulters = ranked.filter(s => s.total > 0 && s.rate < 60);
  const perfect = ranked.filter(s => s.total > 0 && s.rate === 100);
  const attendanceByGender = ranked.reduce((totals, student) => {
    const gender = normalizeGender(student.gender);
    if (gender === 'male') totals.boys += student.present;
    else if (gender === 'female') totals.girls += student.present;
    totals.total += student.present;
    return totals;
  }, { boys: 0, girls: 0, total: 0 });

  const withRecords = Object.values(studentStats).filter(s => s.total > 0);
  const classAvg = withRecords.length > 0
    ? (withRecords.reduce((sum, s) => sum + (s.present / s.total) * 100, 0) / withRecords.length)
    : 0;

  const activeStudents = students.filter(s => !s.archived);

  return `
    <div class="termly-report">
      <div class="date-range-selector">
        <div><label for="startDate">Start Date:</label>
          <input type="date" id="startDate" value="${reportsState.dateRange.start}" onchange="updateDateRange('start', this.value)"></div>
        <div><label for="endDate">End Date:</label>
          <input type="date" id="endDate" value="${reportsState.dateRange.end}" onchange="updateDateRange('end', this.value)"></div>
      </div>

      <div class="report-summary-grid">
        <div class="report-summary-card"><div class="summary-value" style="color:var(--primary)">${termRate.toFixed(1)}%</div><div class="summary-label">Term Average</div></div>
        <div class="report-summary-card"><div class="summary-value">${totalDays}</div><div class="summary-label">Days Marked</div></div>
        <div class="report-summary-card"><div class="summary-value" style="color:var(--present)">${totalSessions}</div><div class="summary-label">Sessions</div></div>
        <div class="report-summary-card"><div class="summary-value" style="color:var(--absent)">${defaulters.length}</div><div class="summary-label">Below 60%</div></div>
      </div>

      <div class="report-section">
        <h4 class="report-section-title">Attendance Sessions by Gender</h4>
        <p class="attendance-total-note">The grand total includes all active students. Each present morning or afternoon session counts once within the selected date range.</p>
        <div class="attendance-total-grid">
          <div class="report-summary-card"><div class="summary-value" style="color:var(--primary)">${attendanceByGender.boys}</div><div class="summary-label">Boys attended</div></div>
          <div class="report-summary-card"><div class="summary-value" style="color:#EC4899">${attendanceByGender.girls}</div><div class="summary-label">Girls attended</div></div>
          <div class="report-summary-card attendance-grand-total"><div class="summary-value">${attendanceByGender.total}</div><div class="summary-label">Grand total</div></div>
        </div>
      </div>

      <div class="report-section">
        <h4 class="report-section-title">Class Performance</h4>
        <div class="report-card">
          <div class="stat-row"><span class="stat-label">Class Average</span>
            <span class="stat-value" style="color:var(--primary)">${classAvg.toFixed(1)}%</span></div>
          <div class="stat-row"><span class="stat-label">Students on Roll</span><span class="stat-value">${activeStudents.length}</span></div>
          <div class="stat-row"><span class="stat-label">Perfect Attendance</span><span class="stat-value" style="color:var(--present)">${perfect.length}</span></div>
          <div class="stat-row"><span class="stat-label">At Risk (&lt;60%)</span><span class="stat-value" style="color:var(--absent)">${defaulters.length}</span></div>
        </div>
      </div>

      <div class="report-section">
        <div class="section-header-row">
          <h4 class="report-section-title" style="margin:0;">Student Rankings</h4>
          <div class="sort-selector">
            <label for="termlySort">Sort by:</label>
            <select id="termlySort" onchange="setTermlySort(this.value)">
              <option value="name" ${sortBy === 'name' ? 'selected' : ''}>Name (A-Z)</option>
              <option value="gender" ${sortBy === 'gender' ? 'selected' : ''}>Gender (M then F)</option>
              <option value="rate" ${sortBy === 'rate' ? 'selected' : ''}>Attendance Rate (High-Low)</option>
            </select>
          </div>
        </div>
        <div class="report-card" style="padding:0;overflow:hidden;">
          <div class="ranking-header"><span>#</span><span>Name</span><span>Sessions Present</span><span>Rate</span></div>
          ${ranked.map((s, i) => {
            const rc = s.total === 0 ? 'var(--text-muted)'
                     : s.rate < 60 ? 'var(--absent)'
                     : s.rate < 85 ? 'var(--late)'
                     : 'var(--present)';
            const display = s.total > 0 ? `${s.rate.toFixed(1)}%` : '—';
            return `<div class="ranking-row ${i % 2 === 0 ? 'even' : ''}">
              <span class="rank-number">${i + 1}</span>
              <span class="rank-name">${escapeHtml(s.name)}</span>
              <span class="rank-present-count">${s.total > 0 ? s.present : '—'}</span>
              <span class="rank-rate" style="color:${rc}">${display}</span>
            </div>`;
          }).join('')}
        </div>
      </div>
    </div>
  `;
}

function renderWeeklyReport(weekData, selectedWeek) {
  const week = weekData.find(w => w.week === selectedWeek) || weekData[0];
  if (!week) return `<div class="empty-state">No weekly data available</div>`;

  const sortBy = reportsState.weeklySort;
  let studentRanks = Object.entries(week.studentStats || {}).map(([id, stats]) => ({
    id,
    ...stats,
    rate: stats.total > 0 ? (stats.present / stats.total) * 100 : 0
  }));

  if (sortBy === 'name') studentRanks.sort((a, b) => a.name.localeCompare(b.name));
  else if (sortBy === 'gender') studentRanks.sort((a, b) => {
    const gA = genderSortRank(a.gender), gB = genderSortRank(b.gender);
    if (gA !== gB) return gA - gB;
    return a.name.localeCompare(b.name);
  });
  else studentRanks.sort((a, b) => b.rate - a.rate);

  const daily = getWeeklyDailySummary(week);
  const dayIsos = week.dayIsos || [];

  return `
    <div class="weekly-report">
      <div class="week-selector">
        ${weekData.map(w => `<button class="week-btn ${w.week === selectedWeek ? 'active' : ''}" onclick="selectWeek(${w.week})">Week ${w.week}</button>`).join('')}
      </div>

      <div class="chart-container">
        <div class="report-card"><canvas id="weeklyChart" height="100"></canvas></div>
      </div>

      <div class="report-summary-grid">
        <div class="report-summary-card"><div class="summary-value" style="color:var(--primary)">${week.rate.toFixed(1)}%</div><div class="summary-label">Week ${week.week} Average</div></div>
        <div class="report-summary-card"><div class="summary-value">${week.daysMarked}</div><div class="summary-label">Days Marked</div></div>
        <div class="report-summary-card"><div class="summary-value" style="color:var(--present)">${week.totalPresent}</div><div class="summary-label">Present</div></div>
        <div class="report-summary-card"><div class="summary-value" style="color:var(--absent)">${week.totalAbsent}</div><div class="summary-label">Absent</div></div>
      </div>

      <div class="report-section">
        <h4 class="report-section-title">Daily Present Summary</h4>
        <div class="report-card" style="padding:0;overflow-x:auto;">
          <table class="day-summary-table">
            <thead><tr><th>Day</th><th>AM Present</th><th>PM Present</th><th>Total Present</th></tr></thead>
            <tbody>
              ${daily.days.map(d => `<tr><td>${d.day}</td><td>${d.am}</td><td>${d.pm}</td><td>${d.total}</td></tr>`).join('')}
              <tr class="week-total-row">
                <td><strong>Weekly Total</strong></td>
                <td><strong>${daily.weekTotalAM}</strong></td>
                <td><strong>${daily.weekTotalPM}</strong></td>
                <td><strong>${daily.weekTotalAll}</strong></td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>

      <div class="report-section">
        <div class="section-header-row">
          <div>
            <h4 class="report-section-title" style="margin:0;">Student Daily Attendance — Week ${week.week}</h4>
            <div class="section-subtitle">${week.startDate} → ${week.endDate} · ${studentRanks.length} students</div>
          </div>
          <div class="section-controls">
            <div class="sort-selector">
              <label for="weeklySort">Sort:</label>
              <select id="weeklySort" onchange="setWeeklySort(this.value)">
                <option value="name" ${sortBy === 'name' ? 'selected' : ''}>Name (A-Z)</option>
                <option value="gender" ${sortBy === 'gender' ? 'selected' : ''}>Gender (M then F)</option>
                <option value="rate" ${sortBy === 'rate' ? 'selected' : ''}>Rate (High-Low)</option>
              </select>
            </div>
          </div>
        </div>

        <div class="report-card weekly-daily-card">
          <div class="weekly-daily-table">
            <div class="ranking-header">
              <span class="col-num">#</span>
              <span class="col-name">Name</span>
              ${dayIsos.map(ds => `<span class="day-header">${dayHeaderLabelShort(ds)}</span>`).join('')}
              <span class="col-present">Present</span>
              <span class="col-rate">Rate</span>
            </div>
            ${studentRanks.map((s, i) => {
              const rc = s.total === 0 ? 'var(--text-muted)'
                       : s.rate < 60 ? 'var(--absent)'
                       : s.rate < 85 ? 'var(--late)'
                       : 'var(--present)';
              const display = s.total > 0 ? `${s.rate.toFixed(1)}%` : '—';
              const studentDaily = week.dailyByStudent?.[String(s.id)] || {};
              return `<div class="ranking-row ${i % 2 === 0 ? 'even' : ''}">
                <span class="col-num">${i + 1}</span>
                <span class="col-name rank-name" title="${escapeHtml(s.name)}">${escapeHtml(s.name)}</span>
                ${dayIsos.map(ds => {
                  const cell = studentDaily[ds] || { am: 'unmarked', pm: 'unmarked' };
                  return `<span class="day-cell">
                    <span class="session-mini ${dailyStatusClass(cell.am)}" title="AM ${dayHeaderLabelLong(ds)} — ${dailyStatusLabel(cell.am)}">${dailyStatusLetter(cell.am)}</span>
                    <span class="session-mini ${dailyStatusClass(cell.pm)}" title="PM ${dayHeaderLabelLong(ds)} — ${dailyStatusLabel(cell.pm)}">${dailyStatusLetter(cell.pm)}</span>
                  </span>`;
                }).join('')}
                <span class="col-present rank-present">${s.present}/${s.total}</span>
                <span class="col-rate rank-rate" style="color:${rc}">${display}</span>
              </div>`;
            }).join('')}
          </div>
        </div>

        <div class="daily-legend">
          <span><span class="session-mini present">P</span> Present</span>
          <span><span class="session-mini absent">A</span> Absent</span>
          <span><span class="session-mini unmarked">·</span> Not marked</span>
          <span><span class="session-mini holiday">H</span> Holiday</span>
          <span class="legend-note">AM on the left · PM on the right</span>
        </div>
      </div>
    </div>
  `;
}

function renderDailyReport(termData, studentStats, attendance) {
  const { dailyDate, dailySort } = reportsState;
  const students = termData.students;

  const amRecord = attendance.find(a => a.key === `${dailyDate}_AM`);
  const pmRecord = attendance.find(a => a.key === `${dailyDate}_PM`);
  const amRecords = amRecord?.records || {};
  const pmRecords = pmRecord?.records || {};

  const eligible = students.filter(s => !s.archived);

  function statusFor(student, session) {
    const recs = session === 'AM' ? amRecords : pmRecords;
    if (student.joinedDate && student.joinedDate > dailyDate) return 'absent';
    return recs[student.id] || '—';
  }

  let amPresent = 0, amAbsent = 0, pmPresent = 0, pmAbsent = 0;
  eligible.forEach(s => {
    const am = statusFor(s, 'AM');
    const pm = statusFor(s, 'PM');
    if (am === 'present') amPresent++;
    else if (am === 'absent') amAbsent++;
    if (pm === 'present') pmPresent++;
    else if (pm === 'absent') pmAbsent++;
  });

  const totalMarked = amPresent + amAbsent + pmPresent + pmAbsent;
  const totalPresent = amPresent + pmPresent;
  const dayPercent = totalMarked > 0 ? (totalPresent / totalMarked) * 100 : 0;

  let studentList = eligible.map(student => {
    const stats = studentStats[student.id] || { rate: 0, total: 0 };
    return {
      id: student.id,
      name: student.name,
      gender: student.gender,
      joinedDate: student.joinedDate || '',
      amStatus: statusFor(student, 'AM'),
      pmStatus: statusFor(student, 'PM'),
      rate: stats.rate || 0,
      total: stats.total || 0
    };
  });

  if (dailySort === 'name') studentList.sort((a, b) => a.name.localeCompare(b.name));
  else if (dailySort === 'gender') studentList.sort((a, b) => {
    const gA = genderSortRank(a.gender), gB = genderSortRank(b.gender);
    if (gA !== gB) return gA - gB;
    return a.name.localeCompare(b.name);
  });
  else studentList.sort((a, b) => b.rate - a.rate);

  return `
    <div class="daily-report">
      <div class="report-section" style="margin-bottom:16px;">
        <label style="font-size:14px;font-weight:600;">Select Date:</label>
        <input type="date" value="${dailyDate}" onchange="updateDailyDate(this.value)" style="margin-left:8px;padding:6px 10px;border:1px solid var(--border-subtle);border-radius:8px;">
      </div>

      <div class="report-summary-grid">
        <div class="report-summary-card"><div class="summary-value" style="color:var(--primary)">${amPresent}</div><div class="summary-label">AM Present</div></div>
        <div class="report-summary-card"><div class="summary-value" style="color:var(--absent)">${amAbsent}</div><div class="summary-label">AM Absent</div></div>
        <div class="report-summary-card"><div class="summary-value" style="color:var(--primary)">${pmPresent}</div><div class="summary-label">PM Present</div></div>
        <div class="report-summary-card"><div class="summary-value" style="color:var(--absent)">${pmAbsent}</div><div class="summary-label">PM Absent</div></div>
      </div>

      <div class="day-rate-card">
        <span class="rate-label">Day Attendance Rate:</span>
        <span class="rate-value" style="color:${dayPercent < 60 ? 'var(--absent)' : dayPercent < 85 ? 'var(--late)' : 'var(--present)'};">${dayPercent.toFixed(1)}%</span>
      </div>

      <div class="sort-selector">
        <label for="dailySort">Sort by:</label>
        <select id="dailySort" onchange="updateDailySort(this.value)">
          <option value="name" ${dailySort === 'name' ? 'selected' : ''}>Name (A-Z)</option>
          <option value="gender" ${dailySort === 'gender' ? 'selected' : ''}>Gender (M then F)</option>
          <option value="rate" ${dailySort === 'rate' ? 'selected' : ''}>Attendance Rate (High-Low)</option>
        </select>
      </div>

      <div class="report-section daily-student-list">
        <h4 class="report-section-title">Student Attendance</h4>
        <div class="report-card" style="padding:0;overflow:hidden;">
          <div class="ranking-header"><span>Name</span><span>AM</span><span>PM</span><span>Rate</span></div>
          ${studentList.map((s, i) => {
            const amC = s.amStatus === 'present' ? 'var(--present)' : s.amStatus === 'absent' ? 'var(--absent)' : 'var(--text-muted)';
            const pmC = s.pmStatus === 'present' ? 'var(--present)' : s.pmStatus === 'absent' ? 'var(--absent)' : 'var(--text-muted)';
            const rC = s.total === 0 ? 'var(--text-muted)'
                     : s.rate < 60 ? 'var(--absent)'
                     : s.rate < 85 ? 'var(--late)'
                     : 'var(--present)';
            const display = s.total > 0 ? `${s.rate.toFixed(1)}%` : '—';
            const isPreJoin = s.joinedDate && s.joinedDate > dailyDate;
            return `<div class="ranking-row ${i % 2 === 0 ? 'even' : ''}">
              <span class="rank-name">
                ${escapeHtml(s.name)}
                ${isPreJoin ? `<span class="pre-join-note"> · Joined ${escapeHtml(s.joinedDate)}</span>` : ''}
              </span>
              <span style="color:${amC};font-weight:700;">${s.amStatus === '—' ? '—' : s.amStatus}</span>
              <span style="color:${pmC};font-weight:700;">${s.pmStatus === '—' ? '—' : s.pmStatus}</span>
              <span class="rank-rate" style="color:${rC}">${display}</span>
            </div>`;
          }).join('')}
        </div>
      </div>
    </div>
  `;
}

/* ============ WEEKLY DAILY ANALYSIS (CSV) ============ */

function buildWeeklyDailyAnalysisCSV(week, sortedStats, dayIsos) {
  const cfg = reportsState.termData?.config || {};
  const escapeCsv = (s) => `"${String(s == null ? '' : s).replace(/"/g, '""')}"`;

  const lines = [];

  lines.push('Weekly Attendance Analysis');
  lines.push(`Week,${week.week}`);
  lines.push(`Period,${escapeCsv(week.startDate)} to ${escapeCsv(week.endDate)}`);
  lines.push(`Class,${escapeCsv(cfg.className || '')}`);
  lines.push(`Term,${escapeCsv(cfg.term || '')}`);
  lines.push('');

  lines.push('Daily Attendance Matrix');
  const header = ['Name', 'Gender'];
  dayIsos.forEach(ds => {
    const label = dayHeaderLabelShort(ds);
    header.push(`${label} AM`);
    header.push(`${label} PM`);
  });
  header.push('Present', 'Absent', 'Total', 'Rate %');
  lines.push(header.join(','));

  sortedStats.forEach(st => {
    const row = [escapeCsv(st.name || 'Unknown'), normalizeGender(st.gender)];
    const studentDaily = week.dailyByStudent?.[String(st.id)] || {};
    dayIsos.forEach(ds => {
      const cell = studentDaily[ds] || { am: 'unmarked', pm: 'unmarked' };
      row.push(dailyStatusLetterCSV(cell.am));
      row.push(dailyStatusLetterCSV(cell.pm));
    });
    const rate = st.total > 0 ? ((st.present / st.total) * 100).toFixed(1) : '0.0';
    row.push(st.present, st.absent, st.total, rate);
    lines.push(row.join(','));
  });

  const daily = getWeeklyDailySummary(week);
  lines.push('');
  lines.push('Daily Present Summary');
  lines.push('Day,AM Present,PM Present,Total Present');
  daily.days.forEach(d => {
    lines.push(`${d.day},${d.am},${d.pm},${d.total}`);
  });
  lines.push(`Week Total,${daily.weekTotalAM},${daily.weekTotalPM},${daily.weekTotalAll}`);

  return lines.join('\n');
}

/* ============ EXPORTS ============ */

function buildExportData(format) {
  const { view, termData, weekData, selectedWeek, dailyDate } = reportsState;
  if (!termData) return null;

  let data, filename;
  const now = todayIso();

  if (view === 'termly') {
    const config = termData.config;
    const numWeeks = config.numWeeks || 12;
    const holidaySet = reportsState.holidaySet;

    const students = sortStudentsByGenderThenName(
      termData.students.filter(s => !s.archived)
    );
    const filteredAttendance = filterAttendanceByDateRange(termData.attendance, reportsState.dateRange.start, reportsState.dateRange.end);

    const termDays = getWeekdaysInRange(reportsState.dateRange.start, reportsState.dateRange.end, holidaySet);
    const markedDatesByStudent = {};
    filteredAttendance.forEach(record => {
      if (!record.records) return;
      Object.keys(record.records).forEach(stdId => {
        if (!markedDatesByStudent[stdId]) markedDatesByStudent[stdId] = new Set();
        markedDatesByStudent[stdId].add(record.date);
      });
    });

    const weeklyCounts = {};
    students.forEach(s => {
      weeklyCounts[s.id] = { name: s.name, gender: s.gender, admissionNo: s.admissionNo || '', weeks: {}, total: 0, absent: 0, present: 0 };
      for (let w = 1; w <= numWeeks; w++) weeklyCounts[s.id].weeks[w] = 0;
    });

    filteredAttendance.forEach(record => {
      const weekNum = getWeekNumber(record.date, config);
      if (!weekNum) return;
      Object.entries(record.records || {}).forEach(([stdId, status]) => {
        if (!weeklyCounts[stdId]) return;
        if (status === 'present') {
          weeklyCounts[stdId].weeks[weekNum] = (weeklyCounts[stdId].weeks[weekNum] || 0) + 1;
          weeklyCounts[stdId].total++;
          weeklyCounts[stdId].present++;
        } else if (status === 'absent') {
          weeklyCounts[stdId].absent++;
          weeklyCounts[stdId].total++;
        }
      });
    });

    students.forEach(s => {
      if (!s.joinedDate) return;
      const marked = markedDatesByStudent[s.id] || new Set();
      termDays.forEach(d => {
        if (s.joinedDate > d && !marked.has(d)) {
          weeklyCounts[s.id].absent += 2;
          weeklyCounts[s.id].total += 2;
        }
      });
    });

    if (format === 'csv') {
      let header = 'Name,Gender,Admission No';
      for (let w = 1; w <= numWeeks; w++) header += `,Week ${w}`;
      header += ',Sessions Present,Total Marked,Total Absent\n';
      let csv = header;
      students.forEach(s => {
        const info = weeklyCounts[s.id] || { weeks: {}, total: 0, absent: 0, present: 0 };
        let row = `"${s.name}","${normalizeGender(s.gender)}","${s.admissionNo || ''}"`;
        for (let w = 1; w <= numWeeks; w++) row += `,${info.weeks[w] || 0}`;
        row += `,${info.present},${info.total},${info.absent}\n`;
        csv += row;
      });
      data = csv;
      filename = `termly_weekly_breakdown_${now}.csv`;
    } else {
      const reportData = students.map(s => {
        const info = weeklyCounts[s.id] || { weeks: {}, total: 0, absent: 0, present: 0 };
        const weeksObj = {};
        for (let w = 1; w <= numWeeks; w++) weeksObj[`week${w}`] = info.weeks[w] || 0;
        return {
          name: s.name,
          gender: normalizeGender(s.gender),
          admissionNo: s.admissionNo || '',
          joinedDate: s.joinedDate || '',
          weeklyPresent: weeksObj,
          sessionsPresent: info.present,
          totalMarked: info.total,
          totalAbsent: info.absent
        };
      });
      data = JSON.stringify(reportData, null, 2);
      filename = `termly_weekly_breakdown_${now}.json`;
    }
  } else if (view === 'weekly') {
    const week = weekData.find(w => w.week === selectedWeek);
    if (!week) return null;

    const dayIsos = week.dayIsos || [];
    const sortBy = reportsState.weeklySort;

    let sortedStats = Object.entries(week.studentStats || {}).map(([id, stats]) => ({
      id,
      ...stats,
      rate: stats.total > 0 ? (stats.present / stats.total) * 100 : 0
    }));

    if (sortBy === 'name') sortedStats.sort((a, b) => a.name.localeCompare(b.name));
    else if (sortBy === 'gender') sortedStats.sort((a, b) => {
      const gA = genderSortRank(a.gender), gB = genderSortRank(b.gender);
      if (gA !== gB) return gA - gB;
      return a.name.localeCompare(b.name);
    });
    else sortedStats.sort((a, b) => b.rate - a.rate);

    if (format === 'csv') {
      data = buildWeeklyDailyAnalysisCSV(week, sortedStats, dayIsos);
      filename = `weekly_daily_analysis_week${week.week}_${now}.csv`;
    } else {
      const cfg = reportsState.termData?.config || {};
      const dailySummary = getWeeklyDailySummary(week);
      const studentsExport = sortedStats.map(st => {
        const studentDaily = week.dailyByStudent?.[String(st.id)] || {};
        const dailyObj = {};
        dayIsos.forEach(ds => {
          const cell = studentDaily[ds] || { am: 'unmarked', pm: 'unmarked' };
          dailyObj[ds] = {
            am: cell.am,
            pm: cell.pm,
            dayLabel: dayHeaderLabelLong(ds)
          };
        });
        return {
          name: st.name || 'Unknown',
          gender: normalizeGender(st.gender),
          present: st.present,
          absent: st.absent,
          total: st.total,
          rate: st.total > 0 ? parseFloat(((st.present / st.total) * 100).toFixed(1)) : 0,
          daily: dailyObj
        };
      });
      data = JSON.stringify({
        week: week.week,
        startDate: week.startDate,
        endDate: week.endDate,
        className: cfg.className || '',
        term: cfg.term || '',
        days: dayIsos.map(ds => ({ iso: ds, label: dayHeaderLabelLong(ds) })),
        students: studentsExport,
        dailySummary
      }, null, 2);
      filename = `weekly_daily_analysis_week${week.week}_${now}.json`;
    }
  } else if (view === 'daily') {
    const amRecord = termData.attendance.find(a => a.key === `${dailyDate}_AM`);
    const pmRecord = termData.attendance.find(a => a.key === `${dailyDate}_PM`);
    const amRecords = amRecord?.records || {};
    const pmRecords = pmRecord?.records || {};

    const students = sortStudentsByGenderThenName(
      termData.students.filter(s => !s.archived)
    );

    function statusForExport(s, session) {
      if (s.joinedDate && s.joinedDate > dailyDate) return 'absent';
      const recs = session === 'AM' ? amRecords : pmRecords;
      return recs[s.id] || '—';
    }

    if (format === 'csv') {
      let csv = 'Name,Gender,AM,PM\n';
      students.forEach(s => {
        csv += `"${s.name}","${normalizeGender(s.gender)}","${statusForExport(s, 'AM')}","${statusForExport(s, 'PM')}"\n`;
      });
      data = csv;
      filename = `daily_report_${dailyDate}.csv`;
    } else {
      const reportData = students.map(s => ({
        name: s.name,
        gender: normalizeGender(s.gender),
        am: statusForExport(s, 'AM'),
        pm: statusForExport(s, 'PM')
      }));
      data = JSON.stringify(reportData, null, 2);
      filename = `daily_report_${dailyDate}.json`;
    }
  }

  return { data, filename };
}

function exportReport(format) {
  const payload = buildExportData(format);
  if (!payload) return;
  const mimeType = format === 'csv' ? 'text/csv' : 'application/json';
  downloadFile(payload.filename, payload.data, mimeType);
}

async function openShareMenu() {
  const choice = await appChoice('Share as:', [
    { label: 'File (CSV)', value: '1', style: 'primary' },
    { label: 'File (JSON)', value: '2', style: 'secondary' },
    { label: 'Text summary', value: '3', style: 'secondary' }
  ], { title: 'Share', cancelText: 'Cancel' });
  if (!choice) return;

  const { view, termData, weekData, selectedWeek } = reportsState;
  if (!termData) return;

  if (choice === '3') {
    let text = `Attendance Summary\n`;
    text += `${termData.config.className} · ${termData.config.term}\n\n`;
    if (view === 'termly') {
      text += `Term-wide report\n`;
    } else if (view === 'weekly') {
      const week = weekData.find(w => w.week === selectedWeek);
      if (week) {
        const daily = getWeeklyDailySummary(week);
        text += `Week ${week.week} (${week.startDate} to ${week.endDate})\n`;
        text += `Average: ${week.rate.toFixed(1)}%\n`;
        text += `Present: ${week.totalPresent}, Absent: ${week.totalAbsent}\n\n`;
        text += 'Daily present:\n';
        daily.days.forEach(d => { text += `${d.day}: AM ${d.am}, PM ${d.pm} → ${d.total}\n`; });
      }
    } else if (view === 'daily') {
      text += `Daily report for ${reportsState.dailyDate}\n`;
    }
    const ok = await shareContent('attendance_summary.txt', text, 'text/plain', false);
    if (ok) showToast('Shared', 'success');
    return;
  }

  const format = choice === '2' ? 'json' : 'csv';
  const payload = buildExportData(format);
  if (!payload) return;
  const mimeType = format === 'csv' ? 'text/csv' : 'application/json';
  const ok = await shareContent(payload.filename, payload.data, mimeType, true);
  if (ok) showToast('Shared', 'success');
}

function printCurrentReport() {
  const container = document.getElementById('reports-content');
  if (!container) return;

  const inner = container.querySelector('.reports-container');
  if (!inner) return;

  const html = `<!DOCTYPE html>
<html><head>
<meta charset="utf-8">
<title>Attendance Report</title>
<style>
  body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; padding: 20px; color: #1C1C1E; }
  h1 { font-size: 20px; margin-bottom: 4px; }
  h4 { font-size: 14px; margin: 16px 0 8px; }
  .report-summary-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; margin-bottom: 16px; }
  .report-summary-card { border: 1px solid #ddd; border-radius: 8px; padding: 10px; text-align: center; }
  .summary-value { font-size: 20px; font-weight: 700; }
  .summary-label { font-size: 11px; color: #666; }
  .report-card { border: 1px solid #ddd; border-radius: 8px; padding: 12px; margin-bottom: 12px; }
  .stat-row { display: flex; justify-content: space-between; padding: 6px 0; border-bottom: 1px solid #eee; }
  .ranking-header { display: grid; grid-template-columns: 40px 1fr 80px; padding: 8px; background: #f4f4f4; font-size: 11px; font-weight: 700; }
  .ranking-row { display: grid; grid-template-columns: 40px 1fr 80px; padding: 8px; font-size: 12px; align-items: center; }
  .ranking-row.even { background: #f9f9f9; }
  .termly-report .ranking-header, .termly-report .ranking-row { grid-template-columns: 40px 1fr 110px 80px; }
  .termly-report .ranking-header > span:nth-child(3), .termly-report .rank-present-count { text-align: right; }
  .weekly-student-table .ranking-header, .weekly-student-table .ranking-row { grid-template-columns: 40px 1fr 80px 80px; }
  .weekly-daily-table .ranking-header, .weekly-daily-table .ranking-row { grid-template-columns: 30px 160px repeat(5, 76px) 70px 70px; min-width: 780px; align-items: center; }
  .daily-student-list .ranking-header, .daily-student-list .ranking-row { grid-template-columns: 1fr 100px 100px 80px; }
  .day-summary-table { width: 100%; border-collapse: collapse; font-size: 12px; }
  .day-summary-table th, .day-summary-table td { padding: 8px; border-bottom: 1px solid #eee; text-align: left; }
  .week-total-row { background: #f4f4f4; }
  .day-cell { display: flex; gap: 2px; justify-content: center; align-items: center; }
  .session-mini { display: inline-flex; align-items: center; justify-content: center; width: 22px; height: 22px; border-radius: 4px; font-size: 10px; font-weight: 800; background: #eee; color: #666; }
  .session-mini.present { background: #E8F9ED; color: #34C759; }
  .session-mini.absent { background: #FFEBEA; color: #FF3B30; }
  .session-mini.holiday { background: #eee; color: #666; }
  .daily-legend { display: flex; gap: 16px; flex-wrap: wrap; padding: 10px 4px 0; font-size: 11px; color: #666; align-items: center; }
  .daily-legend > span { display: inline-flex; align-items: center; gap: 6px; }
  .daily-legend .session-mini { width: 18px; height: 18px; font-size: 9px; }
  .sort-selector, .view-btn, .btn-secondary, .date-range-selector, .report-action-bar, .reports-view-toggle, .reports-header button, .section-controls { display: none !important; }
  .sandbox-banner { border: 1px solid #F59E0B; background: #FEF3C7; color: #92400E; padding: 8px 12px; border-radius: 8px; margin-bottom: 12px; font-size: 12px; }
</style>
</head><body>
<h1>Attendance Report</h1>
<p style="color:#666;font-size:12px;">${new Date().toLocaleString()}</p>
${inner.innerHTML}
</body></html>`;

  printHtml(html);
}

function openImportAttendance() {
  const input = document.createElement('input');
  input.type = 'file';
  input.accept = '.csv';
  input.onchange = async (e) => {
    const file = e.target.files[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = async (ev) => { await processAttendanceCSV(ev.target.result); };
    reader.readAsText(file);
  };
  input.click();
}

async function processAttendanceCSV(text) {
  const lines = parseCSVSimple(text);
  if (lines.length < 2) { showToast('CSV must contain a header and one row.', 'warn'); return; }

  const headers = lines[0].map(h => h.toLowerCase().trim());
  const dateIdx = headers.findIndex(h => h === 'date');
  const sessionIdx = headers.findIndex(h => h === 'session');
  const nameIdx = headers.findIndex(h => h === 'studentname' || h === 'student_name' || h === 'name');
  const statusIdx = headers.findIndex(h => h === 'status');

  if (dateIdx === -1 || sessionIdx === -1 || nameIdx === -1 || statusIdx === -1) {
    showToast('CSV must have: date, session, studentName, status', 'error');
    return;
  }

  const config = getConfig();
  const students = reportsState.termData.students;
  const attendance = await getStoreData('attendance') || [];

  const studentByName = {};
  students.forEach(s => { studentByName[s.name.toLowerCase()] = s; });

  let skippedOutOfTerm = 0;
  const unknownNames = new Set();
  const rawRows = [];

  for (let i = 1; i < lines.length; i++) {
    const values = lines[i];
    const date = values[dateIdx] ? values[dateIdx].trim() : '';
    const session = (values[sessionIdx] || '').trim().toUpperCase();
    const studentName = (values[nameIdx] || '').trim();
    const status = (values[statusIdx] || '').trim().toLowerCase();

    if (!date || !session || !studentName || !status) continue;
    if (session !== 'AM' && session !== 'PM') continue;
    if (status !== 'present' && status !== 'absent') continue;

    if (config && config.firstMonday) {
      const firstMonday = new Date(config.firstMonday + 'T00:00:00');
      const numWeeks = config.numWeeks || 12;
      const lastTermDay = new Date(firstMonday);
      lastTermDay.setDate(lastTermDay.getDate() + numWeeks * 7 - 1);
      const rowDate = new Date(date + 'T00:00:00');
      if (rowDate < firstMonday || rowDate > lastTermDay) { skippedOutOfTerm++; continue; }
    }

    rawRows.push({ date, session, studentName, status });

    if (!studentByName[studentName.toLowerCase()]) {
      unknownNames.add(studentName);
    }
  }

  if (!rawRows.length) {
    showToast(`No valid rows found. ${skippedOutOfTerm} skipped (outside term).`, 'warn');
    return;
  }

  if (unknownNames.size > 0) {
    const uniqueUnknown = [...unknownNames];
    const preview = uniqueUnknown.slice(0, 5).join('\n') + (uniqueUnknown.length > 5 ? '\n...' : '');
    const answer = await appChoice(
      `Found ${uniqueUnknown.length} unknown student name${uniqueUnknown.length === 1 ? '' : 's'} in the CSV:\n\n${preview}\n\nHow should we handle them?`,
      [
        { label: 'Create as new students', value: 'create', style: 'primary' },
        { label: 'Skip those rows', value: 'skip', style: 'secondary' }
      ],
      { title: 'Unknown students', cancelText: 'Cancel' }
    );
    if (answer === null) return;
    if (answer === 'create') {
      const earliestByName = {};
      rawRows.forEach(r => {
        const key = r.studentName.toLowerCase();
        if (!earliestByName[key] || r.date < earliestByName[key]) earliestByName[key] = r.date;
      });

      for (const name of uniqueUnknown) {
        const key = name.toLowerCase();
        const joined = earliestByName[key] || todayIso();
        await saveStoreData('students', {
          name,
          gender: 'M',
          admissionNo: '',
          joinedDate: joined,
          archived: false,
          archivedDate: ''
        });
      }

      const refreshed = await getStoreData('students') || [];
      refreshed.forEach(s => { studentByName[s.name.toLowerCase()] = s; });

      showToast(`Created ${uniqueUnknown.length} new student(s). Update their details later.`, 'info');
    }
  }

  const rows = [];
  let droppedUnknown = 0;
  for (const r of rawRows) {
    const student = studentByName[r.studentName.toLowerCase()];
    if (!student) { droppedUnknown++; continue; }
    rows.push({ date: r.date, session: r.session, studentId: student.id, status: r.status });
  }

  if (!rows.length) {
    showToast(`No rows could be matched to students. ${skippedOutOfTerm} skipped (outside term).`, 'warn');
    return;
  }

  const conflicts = [];
  for (const r of rows) {
    const key = `${r.date}_${r.session}`;
    const existing = attendance.find(a => a.key === key);
    if (existing && existing.records && existing.records[r.studentId] !== undefined) {
      conflicts.push(r);
    }
  }

  let overwrite = true;
  if (conflicts.length) {
    const answer = await appChoice(
      `${conflicts.length} row${conflicts.length === 1 ? '' : 's'} conflict with existing entries. How should we handle them?`,
      [
        { label: 'Overwrite', value: 'overwrite', style: 'primary' },
        { label: 'Skip conflicting', value: 'skip', style: 'secondary' }
      ],
      { title: 'Conflicts found', cancelText: 'Cancel' }
    );
    if (answer === null) return;
    overwrite = answer === 'overwrite';
  }

  showLoading();
  const merged = {};
  rows.forEach(r => {
    const key = `${r.date}_${r.session}`;
    if (!merged[key]) merged[key] = {};
    merged[key][r.studentId] = r.status;
  });

  for (const [key, records] of Object.entries(merged)) {
    const [date, session] = key.split('_');
    const existing = attendance.find(a => a.key === key);
    let combined = { ...(existing?.records || {}) };
    for (const [stdId, status] of Object.entries(records)) {
      if (existing?.records?.[stdId] !== undefined && !overwrite) continue;
      combined[stdId] = status;
    }
    await saveStoreData('attendance', { key, date, session, records: combined });
  }

  hideLoading();

  let msg = `Imported ${rows.length} attendance entr${rows.length === 1 ? 'y' : 'ies'}.`;
  if (skippedOutOfTerm > 0) msg += ` ${skippedOutOfTerm} skipped (outside term).`;
  if (droppedUnknown > 0) msg += ` ${droppedUnknown} skipped (unknown students).`;
  showToast(msg, 'success');

  await initReportsPage();
  if (typeof renderDashboard === 'function') renderDashboard(true);
}

function parseCSVSimple(text) {
  const lines = [];
  let currentLine = [];
  let currentField = '';
  let inQuotes = false;
  for (let i = 0; i < text.length; i++) {
    const char = text[i];
    const nextChar = text[i + 1];
    if (char === '"') {
      if (inQuotes && nextChar === '"') { currentField += '"'; i++; }
      else inQuotes = !inQuotes;
    } else if (char === ',' && !inQuotes) {
      currentLine.push(currentField.trim());
      currentField = '';
    } else if (char === '\n' && !inQuotes) {
      currentLine.push(currentField.trim());
      if (currentLine.some(f => f.length > 0)) lines.push(currentLine);
      currentLine = [];
      currentField = '';
    } else if (char === '\r' && !inQuotes) {
      continue;
    } else {
      currentField += char;
    }
  }
  if (currentField || currentLine.length > 0) {
    currentLine.push(currentField.trim());
    if (currentLine.some(f => f.length > 0)) lines.push(currentLine);
  }
  return lines;
}

function updateDateRange(type, value) {
  if (type === 'start') reportsState.dateRange.start = value;
  if (type === 'end') reportsState.dateRange.end = value;
  renderReportsPage();
}

function setTermlySort(sort) { reportsState.termlySort = sort; renderReportsPage(); }
function setWeeklySort(sort) { reportsState.weeklySort = sort; renderReportsPage(); }
function switchReportsView(view) {
  reportsState.view = view;
  renderReportsPage();
  if (view === 'weekly') setTimeout(renderWeeklyChart, 100);
}

function selectWeek(week) {
  reportsState.selectedWeek = week;
  renderReportsPage();
  setTimeout(renderWeeklyChart, 100);
}

function renderWeeklyChart() {
  const canvas = document.getElementById('weeklyChart');
  if (!canvas || typeof Chart === 'undefined') return;
  const ctx = canvas.getContext('2d');
  if (reportsState.chartInstance) reportsState.chartInstance.destroy();

  const allWeeks = reportsState.weekData;
  const shown = allWeeks.slice(-6);

  reportsState.chartInstance = new Chart(ctx, {
    type: 'bar',
    data: {
      labels: shown.map(w => `Wk ${w.week}`),
      datasets: [{
        label: 'Attendance Rate (%)',
        data: shown.map(w => w.rate.toFixed(1)),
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
      plugins: { legend: { display: false } },
      scales: {
        y: { beginAtZero: true, max: 100, ticks: { stepSize: 25 } },
        x: { ticks: { maxRotation: 45, minRotation: 45, font: { size: 10 } } }
      }
    }
  });
}

function updateDailyDate(date) { reportsState.dailyDate = date; renderReportsPage(); }
function updateDailySort(sort) { reportsState.dailySort = sort; renderReportsPage(); }
function setupReportsListeners() {}

window.initReportsPage = initReportsPage;
window.switchReportsView = switchReportsView;
window.selectWeek = selectWeek;
window.updateDailyDate = updateDailyDate;
window.updateDailySort = updateDailySort;
window.updateDateRange = updateDateRange;
window.setTermlySort = setTermlySort;
window.setWeeklySort = setWeeklySort;
window.exportReport = exportReport;
window.openShareMenu = openShareMenu;
window.printCurrentReport = printCurrentReport;
window.openImportAttendance = openImportAttendance;
window.renderWeeklyChart = renderWeeklyChart;