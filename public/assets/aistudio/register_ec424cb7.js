// Register Page Logic
(function () {
  let registerState = {
    selectedDate: '',
    selectedSession: 'AM',
    draft: {},
    query: '',
    students: [],
    records: [],
    days: [],
    holidays: [],
    lastBulkAction: null,
    lastBulkActionDraft: null,
    termStarted: true,
    termStartIso: '',
    termEndIso: ''
  };

  function isHoliday(dateStr) {
    if (!dateStr) return false;
    return registerState.holidays.some(h => h.date === dateStr);
  }

  function isWithinTerm(dateStr) {
    if (!registerState.termStartIso || !registerState.termEndIso) return true;
    return dateStr >= registerState.termStartIso && dateStr <= registerState.termEndIso;
  }

  function isWeekend(dateStr) {
    if (!dateStr) return false;
    const d = new Date(dateStr + 'T00:00:00');
    if (isNaN(d.getTime())) return false;
    const day = d.getDay();
    return day === 0 || day === 6;
  }

  function genderRank(gender) {
    if (!gender) return 2;
    const g = String(gender).trim().toLowerCase();
    if (g === 'm' || g === 'male' || g === 'boy' || g === 'b') return 0;
    if (g === 'f' || g === 'female' || g === 'girl' || g === 'g') return 1;
    return 2;
  }

  function sortStudentsByGenderThenName(list) {
    return [...list].sort((a, b) => {
      const gA = genderRank(a.gender);
      const gB = genderRank(b.gender);
      if (gA !== gB) return gA - gB;
      return (a.name || '').localeCompare(b.name || '');
    });
  }

  function dayInfo(dateStr) {
    if (!dateStr) return { dayName: 'Mon', day: 1, isWeekend: false };
    const d = new Date(dateStr + 'T00:00:00');
    if (isNaN(d.getTime())) return { dayName: 'Mon', day: 1, isWeekend: false };
    const days = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
    return {
      dayName: days[d.getDay()] || 'Mon',
      day: d.getDate() || 1,
      isWeekend: d.getDay() === 0 || d.getDay() === 6
    };
  }

  function generateTermDays() {
    const cfg = getConfig();
    const days = [];
    const today = new Date();
    today.setHours(0, 0, 0, 0);

    if (!cfg || !cfg.firstMonday) {
      for (let i = 11; i >= 0; i--) {
        const d = new Date(today);
        d.setDate(d.getDate() - i);
        days.push(toLocalIso(d));
      }
      return days;
    }

    const firstMonday = new Date(cfg.firstMonday + 'T00:00:00');
    const numWeeks = cfg.numWeeks || 12;
    const lastTermDay = new Date(firstMonday);
    lastTermDay.setDate(lastTermDay.getDate() + numWeeks * 7 - 1);

    if (today < firstMonday) return [];
    const end = today > lastTermDay ? lastTermDay : today;

    const cursor = new Date(firstMonday);
    while (cursor <= end) {
      days.push(toLocalIso(cursor));
      cursor.setDate(cursor.getDate() + 1);
    }
    return days;
  }

  function generateTermDaysForSelection() {
    const cfg = getConfig();
    const days = [];
    const today = new Date();
    today.setHours(0, 0, 0, 0);
    const sandbox = (typeof isSandboxMode === 'function' && isSandboxMode());

    if (!cfg || !cfg.firstMonday) {
      for (let i = 11; i >= 0; i--) {
        const d = new Date(today);
        d.setDate(d.getDate() - i);
        days.push(toLocalIso(d));
      }
      return days;
    }

    const firstMonday = new Date(cfg.firstMonday + 'T00:00:00');
    const numWeeks = cfg.numWeeks || 12;
    const lastTermDay = new Date(firstMonday);
    lastTermDay.setDate(lastTermDay.getDate() + numWeeks * 7 - 1);

    if (today < firstMonday && !sandbox) return [];

    const end = sandbox ? lastTermDay : (today > lastTermDay ? lastTermDay : today);
    const start = firstMonday;

    const cursor = new Date(start);
    while (cursor <= end) {
      days.push(toLocalIso(cursor));
      cursor.setDate(cursor.getDate() + 1);
    }
    return days;
  }

  function getDisplayedStudents() {
    return sortStudentsByGenderThenName(
      (registerState.students || []).filter(s => !s.archived)
    );
  }

  function getApplicableStudents() {
    const { students, selectedDate } = registerState;
    return sortStudentsByGenderThenName(
      (students || []).filter(s => {
        if (s.archived) return false;
        if (s.joinedDate && s.joinedDate > selectedDate) return false;
        return true;
      })
    );
  }

  function buildDraftForDateSession(date, session) {
    const key = `${date}_${session}`;
    const saved = registerState.records.find(r => r.key === key)?.records || {};
    const draft = { ...saved };

    (registerState.students || []).forEach(s => {
      if (s.archived) return;
      if (s.joinedDate && s.joinedDate > date && draft[s.id] === undefined) {
        draft[s.id] = 'absent';
      }
    });

    return draft;
  }

  function recordsEqual(a, b) {
    const A = a || {};
    const B = b || {};
    const keysA = Object.keys(A).sort();
    const keysB = Object.keys(B).sort();
    if (keysA.length !== keysB.length) return false;
    for (let i = 0; i < keysA.length; i++) {
      if (keysA[i] !== keysB[i]) return false;
      if (A[keysA[i]] !== B[keysB[i]]) return false;
    }
    return true;
  }

  function findNearestMarkableDate(targetIso) {
    const cfg = getConfig();
    if (!cfg || !cfg.firstMonday) return targetIso;

    const firstMonday = new Date(cfg.firstMonday + 'T00:00:00');
    const numWeeks = cfg.numWeeks || 12;
    const lastTermDay = new Date(firstMonday);
    lastTermDay.setDate(lastTermDay.getDate() + numWeeks * 7 - 1);
    const firstIso = cfg.firstMonday;
    const lastIso = toLocalIso(lastTermDay);

    let iso = targetIso;
    if (iso > lastIso) iso = lastIso;
    if (iso < firstIso) iso = firstIso;

    const holidaySet = new Set(registerState.holidays.map(h => h.date).filter(Boolean));

    let d = new Date(iso + 'T00:00:00');
    let guard = 0;
    while (guard++ < 400) {
      const ds = toLocalIso(d);
      if (ds < firstIso) return null;
      if (!isWeekend(ds) && !holidaySet.has(ds)) return ds;
      d.setDate(d.getDate() - 1);
    }
    return null;
  }

  async function initRegisterPage() {
    showLoading();
    registerState.students = await getStoreData('students') || [];
    registerState.records = await getStoreData('attendance') || [];
    registerState.holidays = await getStoreData('holidays') || [];

    const cfg = getConfig();
    const today = new Date();
    today.setHours(0, 0, 0, 0);

    const sandbox = (typeof isSandboxMode === 'function' && isSandboxMode());

    if (cfg && cfg.firstMonday) {
      const firstMonday = new Date(cfg.firstMonday + 'T00:00:00');
      const numWeeks = cfg.numWeeks || 12;
      const lastTermDay = new Date(firstMonday);
      lastTermDay.setDate(lastTermDay.getDate() + numWeeks * 7 - 1);

      registerState.termStartIso = cfg.firstMonday;
      registerState.termEndIso = toLocalIso(lastTermDay);

      if (today < firstMonday && !sandbox) {
        registerState.termStarted = false;
        registerState.days = [];
        registerState.selectedDate = '';
      } else {
        registerState.termStarted = true;
        registerState.days = generateTermDaysForSelection();
        const target = today > lastTermDay ? lastTermDay : today;
        const iso = toLocalIso(target);
        registerState.selectedDate = findNearestMarkableDate(iso) || iso;
      }
    } else {
      registerState.termStarted = false;
      registerState.days = [];
      registerState.selectedDate = '';
    }

    const pendingSession = (typeof window.consumePendingRegisterSession === 'function')
      ? window.consumePendingRegisterSession() : null;
    registerState.selectedSession = (pendingSession === 'AM' || pendingSession === 'PM') ? pendingSession : 'AM';

    if (registerState.selectedDate) {
      registerState.draft = buildDraftForDateSession(registerState.selectedDate, registerState.selectedSession);
    } else {
      registerState.draft = {};
    }

    registerState.lastBulkAction = null;
    registerState.lastBulkActionDraft = null;

    renderRegister();
    setupRegisterListenersOnce();
    hideLoading();
  }

  function hasAmForDate(date) {
    if (!date) return false;
    const rec = registerState.records.find(r => r.key === `${date}_AM`);
    if (!rec || !rec.records) return false;
    return Object.keys(rec.records).length > 0;
  }

  function renderRegister() {
    const container = document.getElementById('register-content');
    if (!container) return;

    if (!registerState.termStarted) {
      const cfg = getConfig();
      const startLabel = (cfg && cfg.firstMonday) ? formatLongDate(cfg.firstMonday) : '';
      container.innerHTML = `
        <div class="register-empty-state">
          <div class="empty-anim">
            <div class="empty-anim-circle c1"></div>
            <div class="empty-anim-circle c2"></div>
            <div class="empty-anim-circle c3"></div>
          </div>
          <div class="empty-title">Term hasn't started yet</div>
          <div class="empty-subtitle">
            ${startLabel ? 'Term begins on ' + startLabel + '.' : 'Please configure the term from the Profile page.'}
          </div>
        </div>
      `;
      return;
    }

    const { selectedDate, selectedSession, draft, records, days, lastBulkAction } = registerState;
    const key = `${selectedDate}_${selectedSession}`;
    const dayRecords = records.find(r => r.key === key);
    const saved = dayRecords && Object.keys(dayRecords.records).length > 0;
    const dirty = !recordsEqual(draft, dayRecords?.records || {});

    const info = dayInfo(selectedDate);
    const isWeekendDate = info.isWeekend;
    const isHolidayDate = isHoliday(selectedDate);
    const isInTerm = isWithinTerm(selectedDate);
    const sandbox = (typeof isSandboxMode === 'function' && isSandboxMode());
    const canMark = !isWeekendDate && !isHolidayDate && isInTerm;

    const displayedStudents = getDisplayedStudents();
    const applicableStudents = getApplicableStudents();

    let markedShown = 0;
    displayedStudents.forEach(s => {
      const v = draft[s.id];
      if (v === 'present' || v === 'absent') markedShown++;
    });

    let markedApplicable = 0;
    applicableStudents.forEach(s => {
      const v = draft[s.id];
      if (v === 'present' || v === 'absent') markedApplicable++;
    });
    const remaining = applicableStudents.length - markedApplicable;

    const query = registerState.query ? registerState.query.trim().toLowerCase() : '';
    let filtered = query
      ? displayedStudents.filter(s => {
          const n = s.name && s.name.toLowerCase().includes(query);
          const a = s.admissionNo && s.admissionNo.toLowerCase().includes(query);
          return n || a;
        })
      : displayedStudents;
    filtered = sortStudentsByGenderThenName(filtered);

    let presentCount = 0, absentCount = 0;
    displayedStudents.forEach(s => {
      const v = draft[s.id];
      if (v === 'present') presentCount++;
      if (v === 'absent') absentCount++;
    });

    const cfg = getConfig() || {};
    const headerSub = `${escapeHtml(cfg.className || 'Class')} · ${formatLongDate(selectedDate)}`;

    const showCopyFromAm = selectedSession === 'PM' && hasAmForDate(selectedDate);

    container.innerHTML = `
      ${sandbox ? `
        <div class="sandbox-banner" style="margin-bottom:12px;">
          🧪 <strong>Sandbox mode</strong> — simulated sessions only. Live records are untouched.
          <button onclick="openAttendanceModeMenu()" style="margin-left:auto;background:none;border:none;color:inherit;font-weight:700;cursor:pointer;text-decoration:underline;">Exit / Merge</button>
        </div>` : ''}
      <div class="register-header">
        <div>
          <div class="register-title">Take Register</div>
          <div class="register-subtitle">${headerSub}</div>
        </div>
        <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap;">
          <div class="session-toggle" role="tablist" aria-label="Session toggle">
            <button class="session-btn ${selectedSession === 'AM' ? 'active' : ''}" onclick="switchSession('AM')">AM</button>
            <button class="session-btn ${selectedSession === 'PM' ? 'active' : ''}" onclick="switchSession('PM')">PM</button>
          </div>
          ${canMark && applicableStudents.length > 0 ? `
            ${showCopyFromAm ? `
              <button class="btn-all-present" onclick="copyMorningToAfternoon()" style="background:var(--primary);color:white;" title="Copy morning attendance into this afternoon session">
                ↧ Copy from AM
              </button>` : ''}
            <button class="btn-all-present" onclick="markAllPresent()" aria-label="Mark all present">
              <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><polyline points="20 6 9 17 4 12"/></svg>
              All present
            </button>
            <button class="btn-all-present" onclick="markAllAbsent()" aria-label="Mark all absent" style="background:var(--absent);color:white;">
              <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
              All absent
            </button>
            ${lastBulkAction ? `<button class="btn-all-present" onclick="undoBulkAction()" style="background:var(--warning);color:white;">Undo</button>` : ''}
          ` : ''}
        </div>
      </div>

      <div class="day-strip" id="dayStrip">
        ${days.length ? days.map(d => {
          const active = d === selectedDate;
          const amKey = `${d}_AM`;
          const pmKey = `${d}_PM`;
          const hasAM = records.some(r => r.key === amKey && Object.keys(r.records).length > 0);
          const hasPM = records.some(r => r.key === pmKey && Object.keys(r.records).length > 0);
          const di = dayInfo(d);
          const isW = di.isWeekend;
          const isH = isHoliday(d);
          const isInT = isWithinTerm(d);
          const isFuture = d > todayIso() && !sandbox;
          const isDisabled = isW || isH || !isInT || isFuture;
          return `
            <button class="day-chip ${active ? 'active' : ''} ${isDisabled ? 'disabled' : ''}"
                    onclick="${!isDisabled ? `selectDay('${d}')` : ''}"
                    ${isDisabled ? 'disabled' : ''}>
              <span class="day-name">${(di.dayName || 'Mon').toUpperCase()}</span>
              <span class="day-number">${di.day}</span>
              <div class="day-indicators">
                <span class="session-dot am ${hasAM ? 'filled' : ''}">AM</span>
                <span class="session-dot pm ${hasPM ? 'filled' : ''}">PM</span>
              </div>
              ${isH ? `<span class="holiday-badge">H</span>` : ''}
              ${isW ? `<span class="weekend-badge">W</span>` : ''}
            </button>`;
        }).join('') : '<span>No days available</span>'}
      </div>

      ${!canMark ? `
        <div class="register-disabled-banner" role="alert">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
            <circle cx="12" cy="12" r="10"/>
            <line x1="12" y1="8" x2="12" y2="12"/>
            <line x1="12" y1="16" x2="12.01" y2="16"/>
          </svg>
          <span>${!isInTerm ? '⛔ Outside term dates - No attendance required' : isHolidayDate ? '📅 School holiday - No attendance required' : '🌅 Weekend - No attendance required'}</span>
        </div>
      ` : displayedStudents.length > 0 ? `
        <div class="register-search">
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
            <circle cx="11" cy="11" r="8"/>
            <line x1="21" y1="21" x2="16.65" y2="16.65"/>
          </svg>
          <input type="text" id="registerSearch" placeholder="Search name or admission no."
                 value="${escapeHtml(registerState.query || '')}"
                 oninput="handleSearch(this.value)" />
          ${registerState.query ? `<button onclick="clearSearch()" class="clear-search">✕</button>` : ''}
        </div>

        <div class="register-list" id="registerList">
          <div class="register-list-header">
            <span id="registerMarkedCount">${markedShown}/${displayedStudents.length} MARKED</span>
            <span id="registerStatusIndicator">${saved && !dirty
              ? '<span class="status-saved"><svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="#34C759" stroke-width="2"><path d="M20 6L9 17L4 12"/></svg> Saved</span>'
              : dirty
                ? '<span class="status-unsaved"><span class="dot-unsaved"></span> Unsaved changes</span>'
                : ''}</span>
          </div>

          ${filtered.length === 0 ? `
            <div class="empty-state">
              ${displayedStudents.length === 0
                ? '<div>No students on the roll.</div>'
                : '<div>No students found matching your search.</div>'}
            </div>
          ` : filtered.map((student, index) => {
            const status = draft[student.id] || '';
            const isPreJoin = student.joinedDate && student.joinedDate > selectedDate;
            return `
              <div class="student-card ${isPreJoin ? 'pre-join' : ''}" data-student-id="${student.id}"
                   style="animation-delay: ${Math.min(index, 8) * 22}ms">
                <div class="student-info">
                  <div class="student-avatar">${getInitials(student.name)}</div>
                  <div class="student-details">
                    <div class="student-name">${escapeHtml(student.name)}</div>
                    <div class="student-meta">
                      ${escapeHtml(student.admissionNo || 'N/A')}
                      ${isPreJoin ? ` · <span class="pre-join-note">Joined ${escapeHtml(student.joinedDate)} · auto-absent</span>` : ''}
                    </div>
                  </div>
                  <div class="status-indicator ${status || 'empty'}">
                    ${status === 'present' ? '✓' : status === 'absent' ? '✕' : ''}
                  </div>
                </div>
                <div class="status-options">
                  <button class="status-btn present ${status === 'present' ? 'active' : ''}"
                          onclick="setStatus('${student.id}', 'present')">Present</button>
                  <button class="status-btn absent ${status === 'absent' ? 'active' : ''}"
                          onclick="setStatus('${student.id}', 'absent')">Absent</button>
                </div>
              </div>`;
          }).join('')}
        </div>

        <div class="register-footer">
          <div class="status-counts">
            <div class="status-count">
              <span class="count-number present" id="registerPresentCount">${presentCount}</span>
              <span class="count-label">Present</span>
            </div>
            <div class="status-count">
              <span class="count-number absent" id="registerAbsentCount">${absentCount}</span>
              <span class="count-label">Absent</span>
            </div>
            <div class="status-count">
              <span class="count-number" id="registerRemainingCount" style="color:var(--text-muted)">${remaining}</span>
              <span class="count-label">Unmarked</span>
            </div>
          </div>
          <button class="btn-save ${remaining > 0 ? 'disabled' : ''}" id="registerSaveBtn" onclick="saveRegister()">
            ${remaining > 0
              ? `<span>${remaining} still unmarked</span>`
              : saved && !dirty
                ? `<span>Register saved</span>`
                : `<span>Save register</span>`}
          </button>
        </div>
      ` : `
        <div class="empty-state">
          <svg width="48" height="48" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5">
            <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/>
            <circle cx="9" cy="7" r="4"/>
            <path d="M23 21v-2a4 4 0 0 0-3-3.87"/>
            <path d="M16 3.13a4 4 0 0 1 0 7.75"/>
          </svg>
          <div>No students on the roll.</div>
        </div>
      `}
    `;

    const strip = document.getElementById('dayStrip');
    if (strip) strip.scrollLeft = strip.scrollWidth;
  }

  function updateStudentCard(studentId) {
    const card = document.querySelector(`.student-card[data-student-id="${studentId}"]`);
    if (!card) return;

    const status = registerState.draft[studentId] || '';
    const ind = card.querySelector('.status-indicator');
    if (ind) {
      ind.className = `status-indicator ${status || 'empty'}`;
      ind.textContent = status === 'present' ? '✓' : status === 'absent' ? '✕' : '';
    }
    const pBtn = card.querySelector('.status-btn.present');
    const aBtn = card.querySelector('.status-btn.absent');
    if (pBtn) pBtn.classList.toggle('active', status === 'present');
    if (aBtn) aBtn.classList.toggle('active', status === 'absent');
  }

  function updateCounters() {
    const displayed = getDisplayedStudents();
    const applicable = getApplicableStudents();
    const draft = registerState.draft;

    let present = 0, absent = 0, markedShown = 0;
    displayed.forEach(s => {
      const v = draft[s.id];
      if (v === 'present') { present++; markedShown++; }
      else if (v === 'absent') { absent++; markedShown++; }
    });

    let markedApplicable = 0;
    applicable.forEach(s => {
      const v = draft[s.id];
      if (v === 'present' || v === 'absent') markedApplicable++;
    });
    const remaining = applicable.length - markedApplicable;

    const markedEl = document.getElementById('registerMarkedCount');
    if (markedEl) markedEl.textContent = `${markedShown}/${displayed.length} MARKED`;

    const pEl = document.getElementById('registerPresentCount');
    const aEl = document.getElementById('registerAbsentCount');
    const rEl = document.getElementById('registerRemainingCount');
    if (pEl) pEl.textContent = present;
    if (aEl) aEl.textContent = absent;
    if (rEl) rEl.textContent = remaining;

    const saveBtn = document.getElementById('registerSaveBtn');
    if (saveBtn) {
      saveBtn.classList.toggle('disabled', remaining > 0);
      saveBtn.innerHTML = remaining > 0
        ? `<span>${remaining} still unmarked</span>`
        : `<span>Save register</span>`;
    }

    const key = `${registerState.selectedDate}_${registerState.selectedSession}`;
    const saved = registerState.records.find(r => r.key === key);
    const dirty = !recordsEqual(draft, saved?.records || {});
    const statusInd = document.getElementById('registerStatusIndicator');
    if (statusInd) {
      statusInd.innerHTML = dirty
        ? '<span class="status-unsaved"><span class="dot-unsaved"></span> Unsaved changes</span>'
        : '';
    }
  }

  function selectDay(date) {
    if (!date) return;
    registerState.selectedDate = date;
    registerState.draft = buildDraftForDateSession(date, registerState.selectedSession);
    registerState.lastBulkAction = null;
    registerState.lastBulkActionDraft = null;
    renderRegister();
  }

  function switchSession(session) {
    if (!session) return;
    registerState.selectedSession = session;
    registerState.draft = buildDraftForDateSession(registerState.selectedDate, session);
    registerState.lastBulkAction = null;
    registerState.lastBulkActionDraft = null;
    renderRegister();
  }

  function handleSearch(value) {
    registerState.query = value || '';
    renderRegister();
  }

  function clearSearch() {
    registerState.query = '';
    renderRegister();
  }

  function setStatus(studentId, status) {
    if (!studentId || !status) return;
    const current = registerState.draft[studentId];
    if (current === status) {
      delete registerState.draft[studentId];
    } else {
      registerState.draft[studentId] = status;
    }
    registerState.lastBulkAction = null;
    registerState.lastBulkActionDraft = null;

    updateStudentCard(studentId);
    updateCounters();
  }

  async function markAllPresent() {
    const draft = registerState.draft;
    const applicable = getApplicableStudents();
    if (!applicable.length) return;

    const ok = await appConfirm(
      `Mark all unmarked students as PRESENT (${applicable.length} total)?`,
      { title: 'Mark all present', confirmText: 'Mark all present' }
    );
    if (!ok) return;

    registerState.lastBulkAction = 'present';
    registerState.lastBulkActionDraft = { ...draft };
    applicable.forEach(s => {
      if (!draft[s.id]) draft[s.id] = 'present';
    });
    renderRegister();
    showToast('All unmarked students set to present', 'info');
  }

  async function markAllAbsent() {
    const draft = registerState.draft;
    const applicable = getApplicableStudents();
    if (!applicable.length) return;

    const ok = await appConfirm(
      `Mark all unmarked students as ABSENT (${applicable.length} total)?`,
      { title: 'Mark all absent', confirmText: 'Mark all absent', danger: true }
    );
    if (!ok) return;

    registerState.lastBulkAction = 'absent';
    registerState.lastBulkActionDraft = { ...draft };
    applicable.forEach(s => {
      if (!draft[s.id]) draft[s.id] = 'absent';
    });
    renderRegister();
    showToast('All unmarked students set to absent', 'info');
  }

  function undoBulkAction() {
    if (!registerState.lastBulkAction || !registerState.lastBulkActionDraft) {
      showToast('No bulk action to undo', 'warn');
      return;
    }
    registerState.draft = { ...registerState.lastBulkActionDraft };
    registerState.lastBulkAction = null;
    registerState.lastBulkActionDraft = null;
    renderRegister();
    showToast('Bulk action undone', 'info');
  }

  async function copyMorningToAfternoon() {
    const { selectedDate } = registerState;
    if (!selectedDate) return;
    if (registerState.selectedSession !== 'PM') {
      showToast('Switch to PM session to copy morning attendance', 'info');
      return;
    }
    const amRec = registerState.records.find(r => r.key === `${selectedDate}_AM`);
    const amRecords = amRec?.records || {};
    if (!Object.keys(amRecords).length) {
      showToast('No morning attendance recorded for this date', 'warn');
      return;
    }

    const draft = registerState.draft;
    const alreadyMarked = Object.keys(draft).filter(id => draft[id] === 'present' || draft[id] === 'absent').length;

    let mode = 'fill';
    if (alreadyMarked > 0) {
      const answer = await appChoice(
        `This afternoon already has ${alreadyMarked} marked student${alreadyMarked === 1 ? '' : 's'}.\n\nHow should we copy the morning register?`,
        [
          { label: 'Fill only unmarked', value: 'fill', style: 'primary' },
          { label: 'Overwrite all with AM', value: 'overwrite', style: 'secondary' }
        ],
        { title: 'Copy from morning', cancelText: 'Cancel' }
      );
      if (!answer) return;
      mode = answer;
    }

    let applied = 0;
    Object.entries(amRecords).forEach(([stdId, status]) => {
      if (status !== 'present' && status !== 'absent') return;
      if (mode === 'fill' && (draft[stdId] === 'present' || draft[stdId] === 'absent')) return;
      draft[stdId] = status;
      applied++;
    });

    registerState.lastBulkAction = null;
    registerState.lastBulkActionDraft = null;
    renderRegister();
    showToast(`Copied ${applied} student${applied === 1 ? '' : 's'} from morning session`, 'success');
  }

  async function saveRegister() {
    const { selectedDate, selectedSession, draft } = registerState;
    if (!selectedDate || !selectedSession) {
      showToast('Please select a date and session', 'warn');
      return;
    }
    if (!isWithinTerm(selectedDate)) {
      showToast('Selected date is outside the term.', 'error');
      return;
    }
    const info = dayInfo(selectedDate);
    if (info.isWeekend) {
      showToast('Cannot save attendance for a weekend.', 'error');
      return;
    }
    if (isHoliday(selectedDate)) {
      showToast('Cannot save attendance for a holiday.', 'error');
      return;
    }

    const applicable = getApplicableStudents();
    let markedApplicable = 0;
    applicable.forEach(s => {
      const v = draft[s.id];
      if (v === 'present' || v === 'absent') markedApplicable++;
    });
    const remaining = applicable.length - markedApplicable;

    if (remaining > 0) {
      showToast(`${remaining} student${remaining > 1 ? 's' : ''} still unmarked`, 'warn');
      return;
    }

    showLoading();
    const key = `${selectedDate}_${selectedSession}`;

    const cleanRecords = {};
    getDisplayedStudents().forEach(s => {
      const v = draft[s.id];
      if (v === 'present' || v === 'absent') cleanRecords[s.id] = v;
    });

    await saveStoreData('attendance', {
      key,
      date: selectedDate,
      session: selectedSession,
      records: cleanRecords
    });

    registerState.records = await getStoreData('attendance') || [];
    registerState.draft = buildDraftForDateSession(selectedDate, selectedSession);
    registerState.lastBulkAction = null;
    registerState.lastBulkActionDraft = null;
    hideLoading();

    const counts = { present: 0, absent: 0 };
    Object.values(cleanRecords).forEach(v => {
      if (v === 'present') counts.present++;
      if (v === 'absent') counts.absent++;
    });
    const sandbox = (typeof isSandboxMode === 'function' && isSandboxMode());
    showToast(
      sandbox
        ? `Sandbox session queued · ${counts.present} present, ${counts.absent} absent (not yet saved to live)`
        : `Register saved · ${counts.present} present, ${counts.absent} absent`,
      'success'
    );
    renderRegister();

    if (typeof renderDashboard === 'function') {
      renderDashboard(true);
    }
    if (typeof applyAttendanceModeUI === 'function') applyAttendanceModeUI();
  }

  let listenersSetup = false;
  function setupRegisterListenersOnce() {
    if (listenersSetup) return;
    document.addEventListener('keydown', (e) => {
      if ((e.ctrlKey || e.metaKey) && e.key === 's') {
        e.preventDefault();
        saveRegister();
      }
    });
    listenersSetup = true;
  }

  window.initRegisterPage = initRegisterPage;
  window.selectDay = selectDay;
  window.switchSession = switchSession;
  window.handleSearch = handleSearch;
  window.clearSearch = clearSearch;
  window.setStatus = setStatus;
  window.markAllPresent = markAllPresent;
  window.markAllAbsent = markAllAbsent;
  window.undoBulkAction = undoBulkAction;
  window.saveRegister = saveRegister;
  window.copyMorningToAfternoon = copyMorningToAfternoon;
})();