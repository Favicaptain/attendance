// Students Page Logic

let studentsState = {
  students: [],
  query: '',
  sort: 'name',
  genderFilter: 'all',
  rateFilter: 'all',
  statusFilter: 'all',
  filteredStudents: [],
  rankedStudents: [],
  editingStudent: null,
  importData: null,
  importCount: 0,
  selectedIds: new Set()
};

async function initStudentsPage() {
  showLoading();
  const container = document.getElementById('students-content');
  if (container) showSkeleton(container, 'list', 6);
  studentsState.students = await getStoreData('students') || [];
  studentsState.rankedStudents = await rankStudents();
  filterAndSortStudents();
  renderStudentsPage();
  setupStudentsListeners();
  hideLoading();
}

async function rankStudents() {
  const students = await getStoreData('students') || [];
  const attendance = await getStoreData('attendance') || [];

  return students.map(student => {
    let present = 0, absent = 0, total = 0;
    attendance.forEach(record => {
      if (student.joinedDate && record.date && record.date < student.joinedDate) return;
      if (record.records && record.records[student.id] !== undefined) {
        const status = record.records[student.id];
        total++;
        if (status === 'present' || status === 'P') present++;
        else if (status === 'absent' || status === 'A') absent++;
      }
    });
    const rate = total > 0 ? (present / total) * 100 : 0;
    return { student, stats: { present, absent, total, rate, marked: total } };
  });
}

function filterAndSortStudents() {
  const { query, sort, rankedStudents, genderFilter, rateFilter, statusFilter } = studentsState;

  let filtered = Array.isArray(rankedStudents) ? [...rankedStudents] : [];

  const q = query.trim().toLowerCase();
  if (q) {
    filtered = filtered.filter(r =>
      r.student.name.toLowerCase().includes(q) ||
      (r.student.admissionNo && r.student.admissionNo.toLowerCase().includes(q))
    );
  }
  if (genderFilter !== 'all') {
    filtered = filtered.filter(r => normalizeGender(r.student.gender) === genderFilter);
  }
  if (rateFilter === 'at-risk') filtered = filtered.filter(r => r.stats.rate < 60);
  else if (rateFilter === 'perfect') filtered = filtered.filter(r => r.stats.rate === 100 && r.stats.marked > 0);

  if (statusFilter === 'active') filtered = filtered.filter(r => !r.student.archived);
  else if (statusFilter === 'archived') filtered = filtered.filter(r => !!r.student.archived);

  if (sort === 'name') {
    filtered.sort((a, b) => a.student.name.localeCompare(b.student.name));
  } else if (sort === 'rate') {
    filtered.sort((a, b) => a.stats.rate - b.stats.rate);
  } else if (sort === 'absences') {
    filtered.sort((a, b) => b.stats.absent - a.stats.absent);
  } else if (sort === 'gender') {
    filtered.sort((a, b) => {
      const gA = genderSortRank(a.student.gender);
      const gB = genderSortRank(b.student.gender);
      if (gA !== gB) return gA - gB;
      return a.student.name.localeCompare(b.student.name);
    });
  }

  studentsState.filteredStudents = filtered;
}

function renderStudentCard(ranked) {
  const { student, stats } = ranked;
  const isArchived = !!student.archived;
  const rateColor = stats.rate < 60 ? 'var(--absent)' : stats.rate < 85 ? 'var(--late)' : 'var(--present)';
  const isAtRisk = stats.rate < 60;
  const isPerfect = stats.rate === 100 && stats.marked > 0;
  const isSelected = studentsState.selectedIds.has(student.id);

  return `
    <div class="student-card ${isArchived ? 'archived' : ''} ${isSelected ? 'selected' : ''}" data-student-id="${student.id}">
      <label class="student-select" onclick="event.stopPropagation()">
        <input type="checkbox" ${isSelected ? 'checked' : ''} onchange="toggleSelection('${student.id}')">
        <span class="checkmark"></span>
      </label>
      <div class="student-card-body" onclick="viewStudent('${student.id}')">
        <div class="student-avatar">${getInitials(student.name)}</div>
        <div class="student-info">
          <div class="student-name-row">
            <div class="student-name">${escapeHtml(student.name)}</div>
            ${isArchived ? `<span class="pill archived">Archived</span>` : ''}
            ${!isArchived && isAtRisk ? `<span class="pill at-risk">At risk</span>` : ''}
            ${!isArchived && isPerfect ? `<span class="pill perfect">Perfect</span>` : ''}
          </div>
          <div class="student-meta">
            ${escapeHtml(student.admissionNo || 'N/A')} · ${stats.absent}A
          </div>
          <div class="progress-container">
            <div class="progress-bar" style="width:${Math.min(100, stats.rate)}%;background:${rateColor};"></div>
          </div>
        </div>
        <div class="student-rate" style="color:${rateColor}">${stats.rate.toFixed(0)}%</div>
      </div>
    </div>
  `;
}

function buildStudentListHtml(filteredStudents, sort) {
  if (!filteredStudents || filteredStudents.length === 0) {
    return `
      <div class="empty-state-students">
        <svg width="48" height="48" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5">
          <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/>
          <circle cx="9" cy="7" r="4"/>
          <path d="M23 21v-2a4 4 0 0 0-3-3.87"/>
          <path d="M16 3.13a4 4 0 0 1 0 7.75"/>
        </svg>
        <div class="empty-title">No students found</div>
        <div class="empty-subtitle">Try adjusting filters or search, or add new students</div>
      </div>
    `;
  }

  if (sort === 'gender') {
    let html = '';
    let currentGroup = null;
    const groupLabels = { male: 'Males', female: 'Females', other: 'Other' };
    const groupCounts = {
      male: filteredStudents.filter(r => normalizeGender(r.student.gender) === 'male').length,
      female: filteredStudents.filter(r => normalizeGender(r.student.gender) === 'female').length,
      other: filteredStudents.filter(r => normalizeGender(r.student.gender) === 'other').length
    };
    filteredStudents.forEach(ranked => {
      const g = normalizeGender(ranked.student.gender);
      if (g !== currentGroup) {
        currentGroup = g;
        html += `
          <div class="gender-group-header">
            <span>${groupLabels[g]}</span>
            <span class="gender-group-count">${groupCounts[g]}</span>
          </div>
        `;
      }
      html += renderStudentCard(ranked);
    });
    return html;
  }
  return filteredStudents.map(renderStudentCard).join('');
}

function renderStudentsPage() {
  const container = document.getElementById('students-content');
  if (!container) return;

  const { students, sort, genderFilter, rateFilter, statusFilter } = studentsState;
  const filtered = studentsState.filteredStudents;

  const archivedCount = students.filter(s => s.archived).length;
  const boys = students.filter(s => !s.archived && normalizeGender(s.gender) === 'male').length;
  const girls = students.filter(s => !s.archived && normalizeGender(s.gender) === 'female').length;
  const selectedCount = studentsState.selectedIds.size;

  const listHtml = buildStudentListHtml(filtered, sort);

  container.innerHTML = `
    <div class="students-header">
      <div>
        <div class="students-title">Class Roll</div>
        <div class="students-subtitle">
          ${students.length} students · ${boys} boys · ${girls} girls${archivedCount > 0 ? ` · ${archivedCount} archived` : ''}
        </div>
      </div>
      <div style="display:flex;gap:8px;">
        <button class="btn-import" onclick="openImportModal()">
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
            <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/>
            <polyline points="17 8 12 3 7 8"/>
            <line x1="12" y1="3" x2="12" y2="15"/>
          </svg>
          Import CSV
        </button>
        <button class="btn-add-student" onclick="openAddStudentModal()">
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
            <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/>
            <circle cx="12" cy="7" r="4"/>
            <line x1="19" y1="2" x2="22" y2="5"/>
            <line x1="22" y1="2" x2="19" y2="5"/>
          </svg>
          Add Student
        </button>
      </div>
    </div>

    <div class="students-search">
      <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
        <circle cx="11" cy="11" r="8"/>
        <line x1="21" y1="21" x2="16.65" y2="16.65"/>
      </svg>
      <input type="text" id="studentsSearch" placeholder="Search students by name or admission no."
             value="${escapeHtml(studentsState.query)}" oninput="handleStudentsSearch(this.value)" />
    </div>

    <div class="students-filters">
      <button class="filter-chip ${statusFilter === 'all' ? 'active' : ''}" onclick="setStatusFilter('all')">All Status</button>
      <button class="filter-chip ${statusFilter === 'active' ? 'active' : ''}" onclick="setStatusFilter('active')">Active</button>
      <button class="filter-chip ${statusFilter === 'archived' ? 'active' : ''}" onclick="setStatusFilter('archived')">Archived</button>
    </div>

    <div class="students-filters">
      <button class="filter-chip ${genderFilter === 'all' ? 'active' : ''}" onclick="setGenderFilter('all')">All Genders</button>
      <button class="filter-chip ${genderFilter === 'male' ? 'active' : ''}" onclick="setGenderFilter('male')">Male</button>
      <button class="filter-chip ${genderFilter === 'female' ? 'active' : ''}" onclick="setGenderFilter('female')">Female</button>
      <span style="width:1px;height:20px;background:var(--border-subtle);margin:0 4px;"></span>
      <button class="filter-chip ${rateFilter === 'all' ? 'active' : ''}" onclick="setRateFilter('all')">All Rates</button>
      <button class="filter-chip ${rateFilter === 'at-risk' ? 'active' : ''}" onclick="setRateFilter('at-risk')">At Risk (&lt;60%)</button>
      <button class="filter-chip ${rateFilter === 'perfect' ? 'active' : ''}" onclick="setRateFilter('perfect')">Perfect (100%)</button>
    </div>

    <div class="students-filters">
      ${['name', 'gender', 'rate', 'absences'].map(s => {
        const labels = { name: 'A–Z', gender: 'Gender (M then F)', rate: 'Lowest attendance', absences: 'Most absences' };
        return `<button class="filter-chip ${sort === s ? 'active' : ''}" onclick="setStudentsSort('${s}')">${labels[s]}</button>`;
      }).join('')}
    </div>

    <div class="students-list" id="studentsList">
      ${listHtml}
    </div>

    <div class="bulk-toolbar ${selectedCount > 0 ? 'visible' : ''}" id="bulkToolbar">
      <span class="bulk-count">${selectedCount} selected</span>
      <button onclick="bulkArchive()">Archive</button>
      <button onclick="bulkRestore()">Restore</button>
      <button onclick="bulkExport()">Export</button>
      <button class="bulk-danger" onclick="bulkDelete()">Delete</button>
      <button class="bulk-cancel" onclick="clearSelection()">Cancel</button>
    </div>

    <div id="importModal" class="modal-overlay hidden">
      <div class="modal-content">
        <div class="modal-header">
          <h3>Import Students from CSV</h3>
          <button onclick="closeImportModal()" class="modal-close">✕</button>
        </div>
        <div class="modal-body">
          <div class="csv-format-info">
            <h4>Expected CSV Format:</h4>
            <p>Headers: <code>name,gender,admissionNo</code> (optional: <code>joinedDate</code>)</p>
            <p>Gender: <code>M</code> (Male) or <code>F</code> (Female). Also accepts Male/Female/Boy/Girl.</p>
            <div class="csv-example">
              <pre>name,gender,admissionNo,joinedDate
Abass Umar,M,GSI/22/1201,2024-09-09
Adeyemi Comfort,F,,</pre>
            </div>
          </div>
          <div class="file-upload-area" id="fileDropArea">
            <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5">
              <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/>
              <polyline points="17 8 12 3 7 8"/>
              <line x1="12" y1="3" x2="12" y2="15"/>
            </svg>
            <p>Drag & drop a CSV file here, or <span class="browse-link">browse</span></p>
            <input type="file" id="csvFileInput" accept=".csv" />
          </div>
          <div id="importPreview" style="display:none;">
            <h4>Preview</h4>
            <div id="previewContent"></div>
            <div class="import-actions">
              <button onclick="closeImportModal()" class="btn-secondary">Cancel</button>
              <button onclick="confirmImport()" class="btn-primary">Import ${studentsState.importCount || 0} Students</button>
            </div>
          </div>
        </div>
      </div>
    </div>

    <div id="addStudentModal" class="modal-overlay hidden">
      <div class="modal-content" style="max-width:440px;">
        <div class="modal-header">
          <h3 id="addStudentModalTitle">Add New Student</h3>
          <button onclick="closeAddStudentModal()" class="modal-close">✕</button>
        </div>
        <div class="modal-body">
          <form id="addStudentForm" onsubmit="handleAddStudentSubmit(event)">
            <div class="form-group">
              <label>Full Name <span style="color:var(--absent)">*</span></label>
              <input type="text" id="newStudentName" placeholder="Surname Firstname" required>
            </div>
            <div class="form-row">
              <div class="form-group">
                <label>Gender <span style="color:var(--absent)">*</span></label>
                <select id="newStudentGender" required>
                  <option value="M">Male</option>
                  <option value="F">Female</option>
                </select>
              </div>
              <div class="form-group">
                <label>Admission No.</label>
                <input type="text" id="newStudentAdmission" placeholder="Optional">
              </div>
            </div>
            <div class="form-group">
              <label>Date Joined</label>
              <input type="date" id="newStudentJoinedDate">
              <small style="font-size:11px;color:var(--text-muted);margin-top:2px;">
                Defaults to today. If set before the term start, it will be clamped to the term's first Monday.
                Existing register sessions on/after this date will mark the student absent automatically
                (weekends and holidays are skipped).
              </small>
            </div>
            <div class="import-actions" style="margin-top:16px;">
              <button type="button" onclick="closeAddStudentModal()" class="btn-secondary">Cancel</button>
              <button type="submit" class="btn-primary">Add Student</button>
            </div>
          </form>
        </div>
      </div>
    </div>

    <div id="studentDetailModal" class="modal-overlay hidden">
      <div class="modal-content" style="max-width:480px;">
        <div class="modal-header">
          <h3 id="detailStudentName">Student Details</h3>
          <button onclick="closeStudentDetailModal()" class="modal-close">✕</button>
        </div>
        <div class="modal-body" id="studentDetailBody"></div>
      </div>
    </div>
  `;

  const fileInput = document.getElementById('csvFileInput');
  if (fileInput) fileInput.addEventListener('change', handleFileUpload);
}

function todayIsoLocal() {
  return todayIso();
}

function isWeekendLocal(dateStr) {
  if (!dateStr) return false;
  const d = new Date(dateStr + 'T00:00:00');
  if (isNaN(d.getTime())) return false;
  const day = d.getDay();
  return day === 0 || day === 6;
}

async function getHolidayDateSet() {
  try {
    const holidays = await getStoreData('holidays') || [];
    return new Set(holidays.map(h => h.date).filter(Boolean));
  } catch (e) {
    return new Set();
  }
}

function shouldBackfillDate(dateStr, holidaySet) {
  if (!dateStr) return false;
  if (isWeekendLocal(dateStr)) return false;
  if (holidaySet && holidaySet.has(dateStr)) return false;
  return true;
}

function clampJoinedDate(joinedDate) {
  const cfg = getConfig();
  if (!joinedDate) return joinedDate;
  if (!cfg || !cfg.firstMonday) return joinedDate;

  if (joinedDate < cfg.firstMonday) {
    showToast(`Date Joined was earlier than the term start (${cfg.firstMonday}). Adjusted to match the term.`, 'info');
    return cfg.firstMonday;
  }
  return joinedDate;
}

/**
 * For each existing register session on or after `joinedDate` (up to today),
 * ensure the student is marked. Existing sessions without a value for this
 * student get 'absent'. Weekend and holiday sessions are skipped.
 *
 * Returns the number of sessions updated.
 */
async function backfillAttendanceForNewStudent(student, joinedDate) {
  if (!student || !student.id) return 0;
  if (!joinedDate) return 0;

  const today = todayIso();
  if (joinedDate > today) return 0;

  const holidaySet = await getHolidayDateSet();
  const attendance = await getStoreData('attendance') || [];
  let updated = 0;

  for (const record of attendance) {
    const recDate = record.date;
    if (!recDate) continue;
    if (recDate < joinedDate) continue;
    if (recDate > today) continue;
    if (!shouldBackfillDate(recDate, holidaySet)) continue;

    if (!record.records) record.records = {};
    if (record.records[student.id] === undefined) {
      record.records[student.id] = 'absent';
      await saveStoreData('attendance', record);
      updated++;
    }
  }

  return updated;
}

/**
 * Remove this student's attendance entries for sessions strictly before
 * `joinedDate` (used when editing a student's joined date forward).
 */
async function trimAttendanceBeforeJoin(studentId, joinedDate) {
  if (!studentId || !joinedDate) return 0;

  const attendance = await getStoreData('attendance') || [];
  let changed = 0;

  for (const record of attendance) {
    if (!record.date) continue;
    if (record.date >= joinedDate) continue;
    if (!record.records) continue;
    if (record.records[studentId] !== undefined) {
      delete record.records[studentId];
      await saveStoreData('attendance', record);
      changed++;
    }
  }
  return changed;
}

function parseCSV(text) {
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

function handleStudentsSearch(value) { studentsState.query = value; filterAndSortStudents(); renderStudentsPage(); }
function setStudentsSort(sort) { studentsState.sort = sort; filterAndSortStudents(); renderStudentsPage(); }
function setGenderFilter(filter) { studentsState.genderFilter = filter; filterAndSortStudents(); renderStudentsPage(); }
function setRateFilter(filter) { studentsState.rateFilter = filter; filterAndSortStudents(); renderStudentsPage(); }
function setStatusFilter(filter) { studentsState.statusFilter = filter; filterAndSortStudents(); renderStudentsPage(); }

function toggleSelection(id) {
  const numeric = parseInt(id, 10);
  if (studentsState.selectedIds.has(numeric)) studentsState.selectedIds.delete(numeric);
  else studentsState.selectedIds.add(numeric);
  renderStudentsPage();
}

function clearSelection() {
  studentsState.selectedIds.clear();
  renderStudentsPage();
}

async function bulkArchive() {
  const ids = Array.from(studentsState.selectedIds);
  if (!ids.length) return;
  const ok = await appConfirm(
    `Archive ${ids.length} student${ids.length === 1 ? '' : 's'}?`,
    { title: 'Archive students', confirmText: 'Archive' }
  );
  if (!ok) return;

  showLoading();
  const today = todayIso();
  for (const id of ids) {
    const s = studentsState.students.find(x => x.id === id);
    if (!s || s.archived) continue;
    s.archived = true;
    s.archivedDate = today;
    await saveStoreData('students', s);
  }
  studentsState.selectedIds.clear();
  hideLoading();
  await initStudentsPage();
  if (typeof renderDashboard === 'function') renderDashboard(true);
  showToast(`Archived ${ids.length} student(s).`, 'success');
}

async function bulkRestore() {
  const ids = Array.from(studentsState.selectedIds);
  if (!ids.length) return;
  const ok = await appConfirm(
    `Restore ${ids.length} student${ids.length === 1 ? '' : 's'}? Missed sessions will be marked absent (skipping weekends and holidays).`,
    { title: 'Restore students', confirmText: 'Restore' }
  );
  if (!ok) return;

  showLoading();
  const today = todayIso();
  const holidaySet = await getHolidayDateSet();
  const attendance = await getStoreData('attendance') || [];
  const cfg = getConfig();

  for (const id of ids) {
    const s = studentsState.students.find(x => x.id === id);
    if (!s || !s.archived) continue;

    const archiveDate = s.archivedDate || s.joinedDate || (cfg && cfg.firstMonday) || '1970-01-01';

    for (const record of attendance) {
      const recDate = record.date;
      if (!recDate) continue;
      if (recDate < archiveDate) continue;
      if (recDate > today) continue;
      if (s.joinedDate && recDate < s.joinedDate) continue;
      if (!shouldBackfillDate(recDate, holidaySet)) continue;
      if (!record.records) record.records = {};
      if (record.records[s.id] === undefined) {
        record.records[s.id] = 'absent';
        await saveStoreData('attendance', record);
      }
    }
    s.archived = false;
    s.archivedDate = '';
    await saveStoreData('students', s);
  }
  studentsState.selectedIds.clear();
  hideLoading();
  await initStudentsPage();
  if (typeof renderDashboard === 'function') renderDashboard(true);
  showToast(`Restored ${ids.length} student(s).`, 'success');
}

async function bulkExport() {
  const ids = Array.from(studentsState.selectedIds);
  if (!ids.length) return;

  const format = await appChoice('Export as:', [
    { label: 'CSV', value: 'csv', style: 'primary' },
    { label: 'JSON', value: 'json', style: 'secondary' }
  ], { title: 'Export format', cancelText: 'Cancel' });
  if (!format) return;

  const students = sortStudentsByGenderThenName(
    studentsState.students.filter(s => ids.includes(s.id))
  );

  const attendance = await getStoreData('attendance') || [];
  const now = todayIso();

  if (format === 'json') {
    const json = JSON.stringify(students, null, 2);
    downloadFile(`selected_students_${now}.json`, json, 'application/json');
    return;
  }

  let csv = 'Name,Gender,Admission No,Date Joined,Present,Absent,Rate\n';
  students.forEach(s => {
    let present = 0, absent = 0, total = 0;
    attendance.forEach(rec => {
      if (s.joinedDate && rec.date && rec.date < s.joinedDate) return;
      if (rec.records && rec.records[s.id] !== undefined) {
        total++;
        if (rec.records[s.id] === 'present') present++;
        else if (rec.records[s.id] === 'absent') absent++;
      }
    });
    const rate = total > 0 ? ((present / total) * 100).toFixed(1) : '0.0';
    csv += `"${s.name}","${normalizeGender(s.gender)}","${s.admissionNo || ''}","${s.joinedDate || ''}",${present},${absent},${rate}%\n`;
  });
  downloadFile(`selected_students_${now}.csv`, csv, 'text/csv');
}

async function bulkDelete() {
  const ids = Array.from(studentsState.selectedIds);
  if (!ids.length) return;
  const ok = await appConfirm(
    `Delete ${ids.length} student${ids.length === 1 ? '' : 's'} permanently?\n\nThis removes them AND all their attendance records. Cannot be undone.`,
    { title: 'Delete students', confirmText: 'Delete permanently', danger: true }
  );
  if (!ok) return;

  showLoading();
  for (const id of ids) {
    await removeStoreData('students', id);
  }

  const attendance = await getStoreData('attendance') || [];
  for (const record of attendance) {
    let changed = false;
    for (const id of ids) {
      if (record.records && record.records[id] !== undefined) {
        delete record.records[id];
        changed = true;
      }
    }
    if (changed) await saveStoreData('attendance', record);
  }

  studentsState.selectedIds.clear();
  hideLoading();
  await initStudentsPage();
  if (typeof renderDashboard === 'function') renderDashboard(true);
  showToast(`Deleted ${ids.length} student(s).`, 'info');
}

async function viewStudent(id) {
  const student = studentsState.students.find(s => s.id === parseInt(id));
  if (!student) { showToast('Student not found', 'error'); return; }

  const ranked = studentsState.rankedStudents.find(r => r.student.id === parseInt(id));
  const stats = ranked ? ranked.stats : { present: 0, absent: 0, total: 0, rate: 0 };

  const modal = document.getElementById('studentDetailModal');
  const body = document.getElementById('studentDetailBody');
  const nameEl = document.getElementById('detailStudentName');
  if (!modal || !body || !nameEl) return;

  nameEl.textContent = student.name;
  const rateColor = stats.rate < 60 ? 'var(--absent)' : stats.rate < 85 ? 'var(--late)' : 'var(--present)';
  const g = normalizeGender(student.gender);
  const genderDisplay = g === 'male' ? 'Male' : g === 'female' ? 'Female' : (student.gender || '—');
  const isArchived = !!student.archived;

  body.innerHTML = `
    <div class="detail-avatar">${getInitials(student.name)}</div>
    ${isArchived ? `<div style="text-align:center;margin-bottom:12px;"><span class="pill archived" style="font-size:12px;padding:4px 12px;">Archived</span></div>` : ''}

    <div class="detail-field"><label>Admission Number</label><div class="detail-value">${escapeHtml(student.admissionNo || 'N/A')}</div></div>
    <div class="detail-field"><label>Gender</label><div class="detail-value">${escapeHtml(genderDisplay)}</div></div>
    <div class="detail-field"><label>Date Joined</label><div class="detail-value">${escapeHtml(student.joinedDate || 'N/A')}</div></div>
    ${isArchived ? `<div class="detail-field"><label>Date Archived</label><div class="detail-value">${escapeHtml(student.archivedDate || 'N/A')}</div></div>` : ''}

    <div class="detail-stats">
      <div class="detail-stat">
        <span class="stat-label">Attendance Rate</span>
        <span class="stat-value" style="color:${rateColor}">${stats.rate.toFixed(1)}%</span>
      </div>
      <div class="detail-stat-row" style="grid-template-columns: repeat(2, 1fr);">
        <div class="detail-stat-item">
          <span class="stat-label">Present</span>
          <span class="stat-value" style="color:var(--present)">${stats.present}</span>
        </div>
        <div class="detail-stat-item">
          <span class="stat-label">Absent</span>
          <span class="stat-value" style="color:var(--absent)">${stats.absent}</span>
        </div>
      </div>
      <div class="detail-total">Total sessions: ${stats.total}</div>
    </div>

    <div class="detail-actions">
      <button onclick="closeStudentDetailModal()" class="btn-secondary">Close</button>
      <button onclick="openEditStudentModal('${student.id}')" class="btn-primary">Edit</button>
      ${isArchived
        ? `<button onclick="unarchiveStudent('${student.id}')" class="btn-primary" style="background:var(--success);">Restore</button>`
        : `<button onclick="archiveStudent('${student.id}')" class="btn-secondary">Archive</button>`}
      <button onclick="deleteStudentFromDetail('${student.id}')" class="btn-danger">Delete</button>
    </div>
  `;
  modal.classList.remove('hidden');
}

function closeStudentDetailModal() {
  document.getElementById('studentDetailModal').classList.add('hidden');
}

async function archiveStudent(id) {
  const student = studentsState.students.find(s => s.id === parseInt(id));
  if (!student || student.archived) return;
  const ok = await appConfirm(
    `Archive "${student.name}"? They stay on your roll but are hidden from the register.`,
    { title: 'Archive student', confirmText: 'Archive' }
  );
  if (!ok) return;

  student.archived = true;
  student.archivedDate = todayIso();
  await saveStoreData('students', student);

  closeStudentDetailModal();
  await initStudentsPage();
  if (typeof renderDashboard === 'function') renderDashboard(true);
  showToast(`${student.name} archived.`, 'info');
}

async function unarchiveStudent(id) {
  const student = studentsState.students.find(s => s.id === parseInt(id));
  if (!student || !student.archived) return;
  const ok = await appConfirm(
    `Restore "${student.name}"? Missed sessions will be marked absent (skipping weekends and holidays).`,
    { title: 'Restore student', confirmText: 'Restore' }
  );
  if (!ok) return;

  showLoading();
  const cfg = getConfig();
  const today = todayIso();
  const archiveDate = student.archivedDate || student.joinedDate || (cfg && cfg.firstMonday) || '1970-01-01';

  const holidaySet = await getHolidayDateSet();
  const attendance = await getStoreData('attendance') || [];

  for (const record of attendance) {
    const recDate = record.date;
    if (!recDate) continue;
    if (recDate < archiveDate) continue;
    if (recDate > today) continue;
    if (student.joinedDate && recDate < student.joinedDate) continue;
    if (!shouldBackfillDate(recDate, holidaySet)) continue;
    if (!record.records) record.records = {};
    if (record.records[student.id] === undefined) {
      record.records[student.id] = 'absent';
      await saveStoreData('attendance', record);
    }
  }
  student.archived = false;
  student.archivedDate = '';
  await saveStoreData('students', student);

  hideLoading();
  closeStudentDetailModal();
  await initStudentsPage();
  if (typeof renderDashboard === 'function') renderDashboard(true);
  showToast(`${student.name} restored.`, 'success');
}

function openEditStudentModal(id) {
  const student = studentsState.students.find(s => s.id === parseInt(id));
  if (!student) return;
  studentsState.editingStudent = student;
  closeStudentDetailModal();

  const modal = document.getElementById('addStudentModal');
  const title = modal.querySelector('.modal-header h3');
  const form = document.getElementById('addStudentForm');

  title.textContent = 'Edit Student';
  document.getElementById('newStudentName').value = student.name;
  document.getElementById('newStudentGender').value = normalizeGender(student.gender) === 'female' ? 'F' : 'M';
  document.getElementById('newStudentAdmission').value = student.admissionNo || '';
  document.getElementById('newStudentJoinedDate').value = student.joinedDate || todayIso();

  const submitBtn = form.querySelector('button[type="submit"]');
  submitBtn.textContent = 'Update Student';
  form.dataset.mode = 'edit';
  form.dataset.studentId = student.id;
  modal.classList.remove('hidden');
}

async function handleAddStudentSubmit(e) {
  e.preventDefault();
  const form = e.target;
  const mode = form.dataset.mode || 'add';
  const studentId = form.dataset.studentId;

  const name = document.getElementById('newStudentName').value.trim();
  const gender = document.getElementById('newStudentGender').value;
  const admissionNo = document.getElementById('newStudentAdmission').value.trim() || '';
  let joinedDate = document.getElementById('newStudentJoinedDate').value || '';

  if (name.length < 3) { showToast('Please enter a full name (minimum 3 characters)', 'warn'); return; }

  joinedDate = clampJoinedDate(joinedDate);

  if (mode === 'edit' && studentId) {
    const student = studentsState.students.find(s => s.id === parseInt(studentId));
    if (student) {
      const prevJoinedDate = student.joinedDate || '';
      student.name = name;
      student.gender = gender;
      student.admissionNo = admissionNo;
      student.joinedDate = joinedDate;
      await saveStoreData('students', student);

      // If joinedDate moved earlier, backfill existing sessions.
      // If joinedDate moved later, remove records before the new joined date.
      if (joinedDate && prevJoinedDate && joinedDate < prevJoinedDate) {
        showLoading();
        const updated = await backfillAttendanceForNewStudent(student, joinedDate);
        hideLoading();
        if (updated > 0) {
          showToast(`Student updated · backfilled ${updated} session${updated > 1 ? 's' : ''} as absent`, 'info');
        } else {
          showToast('Student updated successfully', 'success');
        }
      } else if (joinedDate && prevJoinedDate && joinedDate > prevJoinedDate) {
        showLoading();
        const trimmed = await trimAttendanceBeforeJoin(student.id, joinedDate);
        hideLoading();
        if (trimmed > 0) {
          showToast(`Student updated · removed ${trimmed} earlier attendance entr${trimmed === 1 ? 'y' : 'ies'}`, 'info');
        } else {
          showToast('Student updated successfully', 'success');
        }
      } else {
        showToast('Student updated successfully', 'success');
      }
    }
  } else {
    const newStudent = {
      name,
      gender,
      admissionNo,
      joinedDate: joinedDate || todayIso(),
      archived: false,
      archivedDate: ''
    };
    await saveStoreData('students', newStudent);

    if (newStudent.joinedDate) {
      showLoading();
      const updated = await backfillAttendanceForNewStudent(newStudent, newStudent.joinedDate);
      hideLoading();
      if (updated > 0) {
        showToast(`Student added · backfilled ${updated} past session${updated > 1 ? 's' : ''} as absent (skipping weekends and holidays)`, 'info');
      } else {
        showToast('Student added successfully', 'success');
      }
    } else {
      showToast('Student added successfully', 'success');
    }
  }

  closeAddStudentModal();
  resetAddStudentForm();
  await initStudentsPage();
  if (typeof renderDashboard === 'function') renderDashboard(true);
}

function resetAddStudentForm() {
  const form = document.getElementById('addStudentForm');
  const title = document.querySelector('#addStudentModal .modal-header h3');
  const submitBtn = form.querySelector('button[type="submit"]');
  title.textContent = 'Add New Student';
  submitBtn.textContent = 'Add Student';
  form.dataset.mode = 'add';
  form.dataset.studentId = '';
  document.getElementById('newStudentName').value = '';
  document.getElementById('newStudentGender').value = 'M';
  document.getElementById('newStudentAdmission').value = '';
  document.getElementById('newStudentJoinedDate').value = todayIso();
}

async function deleteStudentFromDetail(id) {
  const numericId = parseInt(id);
  const student = studentsState.students.find(s => s.id === numericId);
  if (!student) return;

  const ok = await appConfirm(
    `Delete "${student.name}" permanently?\n\nThis removes the student AND all their attendance records. Cannot be undone.\n\n(Use Archive instead if you just want to stop marking them.)`,
    { title: 'Delete student', confirmText: 'Delete permanently', danger: true }
  );
  if (!ok) return;

  showLoading();
  await removeStoreData('students', numericId);

  const attendance = await getStoreData('attendance') || [];
  for (const record of attendance) {
    if (record.records && record.records[numericId] !== undefined) {
      delete record.records[numericId];
      await saveStoreData('attendance', record);
    }
  }

  hideLoading();
  closeStudentDetailModal();
  await initStudentsPage();
  if (typeof renderDashboard === 'function') renderDashboard(true);
  showToast('Student and their records were deleted', 'info');
}

function openImportModal() {
  document.getElementById('importModal').classList.remove('hidden');
  document.getElementById('importPreview').style.display = 'none';
  document.getElementById('csvFileInput').value = '';
  studentsState.importData = null;
  studentsState.importCount = 0;
}

function closeImportModal() { document.getElementById('importModal').classList.add('hidden'); }

function handleFileUpload(event) {
  const file = event.target.files[0];
  if (!file) return;
  const reader = new FileReader();
  reader.onload = function (e) { parseCSVFile(e.target.result); };
  reader.readAsText(file);
}

function parseCSVFile(text) {
  const lines = parseCSV(text);
  if (lines.length < 2) { showToast('CSV must contain a header and one data row', 'warn'); return; }

  const headers = lines[0].map(h => h.toLowerCase().trim());
  const nameIndex = headers.findIndex(h => h === 'name');
  const genderIndex = headers.findIndex(h => h === 'gender');
  const admissionIndex = headers.findIndex(h => h === 'admissionno' || h === 'admission_no' || h === 'admission');
  const joinedIndex = headers.findIndex(h => h === 'joineddate' || h === 'joined_date' || h === 'joined');

  if (nameIndex === -1) { showToast('CSV must contain a "name" column', 'warn'); return; }

  const students = [];
  const existingNames = new Set(studentsState.students.map(s => s.name.toLowerCase()));

  for (let i = 1; i < lines.length; i++) {
    const values = lines[i];
    const name = values[nameIndex] ? values[nameIndex].trim() : '';
    const rawGender = values[genderIndex] ? values[genderIndex].trim() : '';
    let admissionNo = '';
    let joinedDate = '';
    if (admissionIndex !== -1 && values[admissionIndex]) admissionNo = values[admissionIndex].trim();
    if (joinedIndex !== -1 && values[joinedIndex]) joinedDate = values[joinedIndex].trim();

    if (name && !existingNames.has(name.toLowerCase())) {
      const g = normalizeGender(rawGender);
      const gender = g === 'female' ? 'F' : 'M';
      students.push({
        name,
        gender,
        admissionNo,
        joinedDate,
        archived: false,
        archivedDate: ''
      });
      existingNames.add(name.toLowerCase());
    }
  }

  if (!students.length) { showToast('No new student data found (duplicates skipped)', 'warn'); return; }

  studentsState.importData = students;
  studentsState.importCount = students.length;

  const preview = document.getElementById('importPreview');
  preview.style.display = 'block';
  document.getElementById('previewContent').innerHTML = `
    <p><strong>${students.length}</strong> new students ready to import:</p>
    <div class="preview-table-wrap">
      <table>
        <thead><tr><th>#</th><th>Name</th><th>Gender</th><th>Admission No.</th><th>Joined</th></tr></thead>
        <tbody>
          ${students.slice(0, 10).map((s, i) => `
            <tr>
              <td>${i + 1}</td>
              <td>${escapeHtml(s.name)}</td>
              <td>${s.gender === 'F' ? 'Female' : 'Male'}</td>
              <td>${escapeHtml(s.admissionNo || 'N/A')}</td>
              <td>${escapeHtml(s.joinedDate || '—')}</td>
            </tr>`).join('')}
          ${students.length > 10 ? `<tr><td colspan="5" style="text-align:center;color:var(--text-muted);">... and ${students.length - 10} more</td></tr>` : ''}
        </tbody>
      </table>
    </div>
  `;
}

async function confirmImport() {
  if (!studentsState.importData || !studentsState.importData.length) {
    showToast('No data to import', 'warn');
    return;
  }
  showLoading();
  let imported = 0;
  let backfilledSessions = 0;

  for (const student of studentsState.importData) {
    const exists = studentsState.students.some(s => s.name.toLowerCase() === student.name.toLowerCase());
    if (exists) continue;
    const joinedDate = clampJoinedDate(student.joinedDate) || todayIso();
    const newStudent = {
      name: student.name,
      gender: student.gender,
      admissionNo: student.admissionNo || '',
      joinedDate,
      archived: false,
      archivedDate: ''
    };
    await saveStoreData('students', newStudent);
    imported++;
    const updated = await backfillAttendanceForNewStudent(newStudent, newStudent.joinedDate);
    backfilledSessions += updated;
  }
  hideLoading();

  let msg = `Successfully imported ${imported} student${imported === 1 ? '' : 's'}`;
  if (backfilledSessions > 0) {
    msg += ` · backfilled ${backfilledSessions} session${backfilledSessions === 1 ? '' : 's'} as absent (skipping weekends and holidays)`;
  }
  showToast(msg, 'success');
  closeImportModal();

  await initStudentsPage();
  if (typeof renderDashboard === 'function') renderDashboard(true);
}

function openAddStudentModal() { resetAddStudentForm(); document.getElementById('addStudentModal').classList.remove('hidden'); }
function closeAddStudentModal() { document.getElementById('addStudentModal').classList.add('hidden'); resetAddStudentForm(); }

function setupStudentsListeners() {
  const dropArea = document.getElementById('fileDropArea');
  if (dropArea) {
    dropArea.addEventListener('dragover', e => { e.preventDefault(); dropArea.classList.add('dragover'); });
    dropArea.addEventListener('dragleave', () => dropArea.classList.remove('dragover'));
    dropArea.addEventListener('drop', e => {
      e.preventDefault();
      dropArea.classList.remove('dragover');
      const files = e.dataTransfer.files;
      if (files.length) { document.getElementById('csvFileInput').files = files; handleFileUpload({ target: { files } }); }
    });
  }
}

window.initStudentsPage = initStudentsPage;
window.handleStudentsSearch = handleStudentsSearch;
window.setStudentsSort = setStudentsSort;
window.setGenderFilter = setGenderFilter;
window.setRateFilter = setRateFilter;
window.setStatusFilter = setStatusFilter;
window.toggleSelection = toggleSelection;
window.clearSelection = clearSelection;
window.bulkArchive = bulkArchive;
window.bulkRestore = bulkRestore;
window.bulkExport = bulkExport;
window.bulkDelete = bulkDelete;
window.viewStudent = viewStudent;
window.closeStudentDetailModal = closeStudentDetailModal;
window.openEditStudentModal = openEditStudentModal;
window.archiveStudent = archiveStudent;
window.unarchiveStudent = unarchiveStudent;
window.deleteStudentFromDetail = deleteStudentFromDetail;
window.openImportModal = openImportModal;
window.closeImportModal = closeImportModal;
window.handleFileUpload = handleFileUpload;
window.confirmImport = confirmImport;
window.openAddStudentModal = openAddStudentModal;
window.closeAddStudentModal = closeAddStudentModal;
window.handleAddStudentSubmit = handleAddStudentSubmit;