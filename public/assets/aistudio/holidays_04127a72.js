// Holidays Page Logic

let holidaysState = {
  holidays: [],
  currentTab: 'upcoming',
  editingHoliday: null
};

async function initHolidaysPage() {
  showLoading();
  const container = document.getElementById('holiday-content');
  if (container) showSkeleton(container, 'list', 4);
  await loadHolidaysData();
  renderHolidaysPage();
  setupHolidaysListeners();
  hideLoading();
}

async function loadHolidaysData() {
  try {
    const holidays = await getStoreData('holidays') || [];
    holidaysState.holidays = holidays.sort((a, b) => a.date.localeCompare(b.date));
  } catch (e) {
    console.error('Error loading holidays:', e);
    holidaysState.holidays = [];
  }
}

function renderHolidaysPage() {
  const container = document.getElementById('holiday-content');
  if (!container) return;

  const { holidays, currentTab } = holidaysState;
  const today = todayIso();

  const filtered = holidays.filter(h => currentTab === 'upcoming' ? h.date >= today : h.date < today);

  container.innerHTML = `
    <div class="holidays-header">
      <div>
        <div class="holidays-title">School Holidays</div>
        <div class="holidays-subtitle">Manage school closure dates</div>
      </div>
      <button class="btn-add-holiday" onclick="openHolidayModal()">
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
          <line x1="12" y1="5" x2="12" y2="19"/>
          <line x1="5" y1="12" x2="19" y2="12"/>
        </svg>
        Add Holiday
      </button>
    </div>

    <div class="holidays-tabs">
      <button class="holiday-tab ${currentTab === 'upcoming' ? 'active' : ''}" onclick="switchHolidayTab('upcoming')">Upcoming</button>
      <button class="holiday-tab ${currentTab === 'past' ? 'active' : ''}" onclick="switchHolidayTab('past')">Past</button>
    </div>

    <div class="holidays-list">
      ${filtered.length === 0 ? `
        <div class="empty-state-holidays">
          <svg width="48" height="48" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5">
            <path d="M8 2v4"/><path d="M16 2v4"/>
            <rect x="3" y="4" width="18" height="18" rx="2"/>
            <path d="M3 10h18"/>
            <path d="M8 14h.01"/><path d="M12 14h.01"/><path d="M16 14h.01"/>
            <path d="M8 18h.01"/><path d="M12 18h.01"/><path d="M16 18h.01"/>
          </svg>
          <div class="empty-title">No ${currentTab} holidays</div>
          <div class="empty-subtitle">${currentTab === 'upcoming' ? 'Add a new holiday to get started' : 'No past holidays to show'}</div>
        </div>
      ` : filtered.map(holiday => {
        const isPast = holiday.date < today;
        return `
          <div class="holiday-card">
            <div class="holiday-info">
              <div class="holiday-name">${escapeHtml(holiday.name)}</div>
              <div class="holiday-meta">
                <span class="holiday-date">${formatShortDate(holiday.date)}</span>
                ${isPast ? `<span class="holiday-badge past">Past</span>` : `<span class="holiday-badge upcoming">Upcoming</span>`}
              </div>
            </div>
            <div class="holiday-actions">
              <button onclick="editHoliday('${holiday.date}')" class="holiday-btn-edit" title="Edit">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                  <path d="M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7"/>
                  <path d="M18.5 2.5a2.121 2.121 0 0 1 3 3L12 15l-4 1 1-4 9.5-9.5z"/>
                </svg>
              </button>
              <button onclick="deleteHoliday('${holiday.date}')" class="holiday-btn-delete" title="Delete">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                  <path d="M3 6h18"/>
                  <path d="M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"/>
                </svg>
              </button>
            </div>
          </div>`;
      }).join('')}
    </div>

    <div id="holidayModal" class="modal-overlay hidden">
      <div class="modal-content" style="max-width:440px;">
        <div class="modal-header">
          <h3 id="holidayModalTitle">Add Holiday</h3>
          <button onclick="closeHolidayModal()" class="modal-close">✕</button>
        </div>
        <div class="modal-body">
          <form id="holidayForm" onsubmit="handleHolidaySubmit(event)">
            <div class="form-group">
              <label>Holiday Name <span style="color:var(--absent)">*</span></label>
              <input type="text" id="holidayName" placeholder="e.g. Independence Day" required>
            </div>
            <div class="form-group">
              <label>Date <span style="color:var(--absent)">*</span></label>
              <input type="date" id="holidayDate" required>
            </div>
            <input type="hidden" id="holidayEditDate" value="">
            <div class="import-actions" style="margin-top:16px;">
              <button type="button" onclick="closeHolidayModal()" class="btn-secondary">Cancel</button>
              <button type="submit" class="btn-primary" id="holidaySubmitBtn">Add Holiday</button>
            </div>
          </form>
        </div>
      </div>
    </div>

    <div id="deleteConfirmModal" class="modal-overlay hidden">
      <div class="modal-content" style="max-width:400px;">
        <div class="modal-header" style="border-bottom-color:var(--absent);">
          <h3 style="color:var(--absent);">Delete Holiday</h3>
          <button onclick="closeDeleteConfirmModal()" class="modal-close">✕</button>
        </div>
        <div class="modal-body">
          <div style="text-align:center;padding:8px 0;">
            <h4 style="color:var(--text-dark);font-size:16px;margin-bottom:8px;">Delete this holiday?</h4>
            <p style="color:var(--text-muted);font-size:14px;line-height:1.5;">
              This will permanently delete "<strong id="deleteHolidayName">this holiday</strong>".
              <br><br>
              <span style="color:var(--absent);font-weight:600;">This action cannot be undone.</span>
            </p>
          </div>
          <div class="import-actions" style="margin-top:16px;justify-content:center;">
            <button onclick="closeDeleteConfirmModal()" class="btn-secondary" style="min-width:100px;">Cancel</button>
            <button onclick="confirmDeleteHoliday()" class="btn-danger" style="min-width:100px;">Delete</button>
          </div>
        </div>
      </div>
    </div>
  `;
}

function switchHolidayTab(tab) { holidaysState.currentTab = tab; renderHolidaysPage(); }

function openHolidayModal() {
  const modal = document.getElementById('holidayModal');
  document.getElementById('holidayModalTitle').textContent = 'Add Holiday';
  document.getElementById('holidaySubmitBtn').textContent = 'Add Holiday';
  document.getElementById('holidayName').value = '';
  document.getElementById('holidayDate').value = '';
  document.getElementById('holidayEditDate').value = '';
  modal.classList.remove('hidden');
}

function editHoliday(date) {
  const holiday = holidaysState.holidays.find(h => h.date === date);
  if (!holiday) { showToast('Holiday not found', 'error'); return; }
  const modal = document.getElementById('holidayModal');
  document.getElementById('holidayModalTitle').textContent = 'Edit Holiday';
  document.getElementById('holidaySubmitBtn').textContent = 'Update Holiday';
  document.getElementById('holidayName').value = holiday.name;
  document.getElementById('holidayDate').value = holiday.date;
  document.getElementById('holidayEditDate').value = holiday.date;
  modal.classList.remove('hidden');
}

function closeHolidayModal() {
  const modal = document.getElementById('holidayModal');
  if (modal) modal.classList.add('hidden');
  const form = document.getElementById('holidayForm');
  if (form) form.reset();
  document.getElementById('holidayEditDate').value = '';
}

async function attendanceExistsForDate(date) {
  const attendance = await getStoreData('attendance') || [];
  const am = attendance.find(a => a.key === `${date}_AM`);
  const pm = attendance.find(a => a.key === `${date}_PM`);
  return { am, pm, exists: !!am || !!pm };
}

async function handleHolidaySubmit(e) {
  e.preventDefault();
  const name = document.getElementById('holidayName').value.trim();
  const date = document.getElementById('holidayDate').value;
  const editDate = document.getElementById('holidayEditDate').value;

  if (!name || !date) { showToast('Please fill in all fields', 'warn'); return; }

  // If editing and the date changed, make sure it doesn't clash with another holiday.
  if (editDate && date !== editDate) {
    const clash = holidaysState.holidays.some(h => h.date === date);
    if (clash) {
      showToast('A holiday already exists on this date', 'warn');
      return;
    }
  }
  if (!editDate) {
    const exists = holidaysState.holidays.some(h => h.date === date);
    if (exists) { showToast('A holiday already exists on this date', 'warn'); return; }
  }

  const conflict = await attendanceExistsForDate(date);
  if (conflict.exists) {
    const proceed = await appConfirm(
      `Attendance has already been recorded on ${date}.\n\nDo you want to delete that attendance and save the holiday?`,
      { title: 'Attendance exists', confirmText: 'Delete attendance & save holiday', danger: true }
    );
    if (!proceed) return;
    if (conflict.am) await removeStoreData('attendance', conflict.am.key);
    if (conflict.pm) await removeStoreData('attendance', conflict.pm.key);
  }

  try {
    if (editDate) {
      await removeStoreData('holidays', editDate);
      await saveStoreData('holidays', { name, date });
      showToast('Holiday updated successfully', 'success');
    } else {
      await saveStoreData('holidays', { name, date });
      showToast('Holiday added successfully', 'success');
    }
    closeHolidayModal();
    await loadHolidaysData();
    renderHolidaysPage();

    if (typeof initRegisterPage === 'function') initRegisterPage();
  } catch (err) {
    console.error('Error saving holiday:', err);
    showToast('Failed to save holiday: ' + err.message, 'error');
  }
}

function deleteHoliday(date) {
  const holiday = holidaysState.holidays.find(h => h.date === date);
  if (!holiday) return;
  document.getElementById('deleteHolidayName').textContent = holiday.name;
  document.getElementById('deleteConfirmModal').dataset.holidayDate = date;
  document.getElementById('deleteConfirmModal').classList.remove('hidden');
}

function closeDeleteConfirmModal() { document.getElementById('deleteConfirmModal').classList.add('hidden'); }

async function confirmDeleteHoliday() {
  const modal = document.getElementById('deleteConfirmModal');
  const date = modal.dataset.holidayDate;
  if (!date) { showToast('No holiday selected', 'error'); return; }
  try {
    await removeStoreData('holidays', date);
    closeDeleteConfirmModal();
    await loadHolidaysData();
    renderHolidaysPage();
    if (typeof initRegisterPage === 'function') initRegisterPage();
    showToast('Holiday deleted successfully', 'info');
  } catch (e) {
    console.error('Error deleting holiday:', e);
    showToast('Failed to delete holiday', 'error');
  }
}

function setupHolidaysListeners() {}

window.initHolidaysPage = initHolidaysPage;
window.switchHolidayTab = switchHolidayTab;
window.openHolidayModal = openHolidayModal;
window.editHoliday = editHoliday;
window.closeHolidayModal = closeHolidayModal;
window.handleHolidaySubmit = handleHolidaySubmit;
window.deleteHoliday = deleteHoliday;
window.closeDeleteConfirmModal = closeDeleteConfirmModal;
window.confirmDeleteHoliday = confirmDeleteHoliday;