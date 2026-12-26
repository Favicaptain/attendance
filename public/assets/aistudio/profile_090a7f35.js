// Profile Page Logic

let profileState = {
  config: null,
  clearDataStep: 0
};

async function initProfilePage() {
  showLoading();
  const container = document.getElementById('profile-content');
  if (container) showSkeleton(container, 'profile');
  profileState.config = getConfig();
  renderProfilePage();
  setupProfileListeners();
  hideLoading();
}

function renderProfilePage() {
  const container = document.getElementById('profile-content');
  if (!container) return;
  const cfg = profileState.config;

  container.innerHTML = `
    <div class="profile-container">
      <div class="profile-header">
        <div class="profile-title">Settings & Profile</div>
        <div class="profile-subtitle">Manage your class settings and data</div>
      </div>

      <div class="profile-card">
        <div class="profile-avatar-large">${cfg ? getInitials(cfg.teacherName) : 'TR'}</div>
        <div class="profile-name">${cfg ? escapeHtml(cfg.teacherName) : 'Not configured'}</div>
        <div class="profile-role">Form Teacher</div>
        <div class="profile-details">
          <div class="profile-detail-item"><span class="detail-label">School</span><span class="detail-value">${cfg ? escapeHtml(cfg.schoolName) : '—'}</span></div>
          <div class="profile-detail-item"><span class="detail-label">Class</span><span class="detail-value">${cfg ? escapeHtml(cfg.className) : '—'}</span></div>
          <div class="profile-detail-item"><span class="detail-label">Term</span><span class="detail-value">${cfg ? escapeHtml(cfg.term) : '—'}</span></div>
          <div class="profile-detail-item"><span class="detail-label">Weeks</span><span class="detail-value">${cfg ? cfg.numWeeks : '—'}</span></div>
        </div>
      </div>

      <div class="profile-section">
        <h3 class="profile-section-title">Data Management</h3>
        <div class="profile-card">
          <div class="profile-action-row">
            <div class="profile-action-info">
              <div class="profile-action-icon">
                <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                  <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/>
                  <polyline points="17 8 12 3 7 8"/>
                  <line x1="12" y1="3" x2="12" y2="15"/>
                </svg>
              </div>
              <div>
                <div class="profile-action-label">Backup Data</div>
                <div class="profile-action-desc">Download all student and attendance data as JSON. This file contains student data — keep it private.</div>
              </div>
            </div>
            <button onclick="backupData()" class="profile-btn-primary">Download Backup</button>
          </div>

          <div class="profile-action-divider"></div>

          <div class="profile-action-row">
            <div class="profile-action-info">
              <div class="profile-action-icon" style="color:var(--warning);">
                <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                  <path d="M3 15v4a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-4"/>
                  <polyline points="17 8 12 3 7 8"/>
                  <line x1="12" y1="3" x2="12" y2="15"/>
                </svg>
              </div>
              <div>
                <div class="profile-action-label">Restore Data</div>
                <div class="profile-action-desc">Upload a backup JSON file to restore data</div>
              </div>
            </div>
            <button onclick="restoreData()" class="profile-btn-secondary">Restore Backup</button>
          </div>
        </div>
      </div>

      <div class="profile-section">
        <h3 class="profile-section-title">Configuration</h3>
        <div class="profile-card">
          <form id="profileForm">
            <div class="form-group"><label for="profSchoolName">School Name</label>
              <input type="text" id="profSchoolName" required value="${cfg ? escapeHtml(cfg.schoolName) : ''}"></div>
            <div class="form-group"><label for="profTeacherName">Teacher Name</label>
              <input type="text" id="profTeacherName" required value="${cfg ? escapeHtml(cfg.teacherName) : ''}"></div>
            <div class="form-group"><label for="profClassName">Class</label>
              <input type="text" id="profClassName" required value="${cfg ? escapeHtml(cfg.className) : ''}"></div>
            <div class="form-group"><label for="profFirstMonday">Date of First Monday</label>
              <input type="date" id="profFirstMonday" required value="${cfg ? cfg.firstMonday : ''}"></div>
            <div class="form-row">
              <div class="form-group"><label for="profTermSelect">Term</label>
                <select id="profTermSelect" required>
                  <option value="First Term" ${cfg && cfg.term === 'First Term' ? 'selected' : ''}>First Term</option>
                  <option value="Second Term" ${cfg && cfg.term === 'Second Term' ? 'selected' : ''}>Second Term</option>
                  <option value="Third Term" ${cfg && cfg.term === 'Third Term' ? 'selected' : ''}>Third Term</option>
                </select></div>
              <div class="form-group"><label for="profNumWeeks">Weeks (10-15)</label>
                <input type="number" id="profNumWeeks" min="10" max="15" required value="${cfg ? cfg.numWeeks : 12}"></div>
            </div>
            <button type="submit" class="profile-submit-btn">Update Profile</button>
          </form>
        </div>
      </div>

      <div class="profile-section">
        <h3 class="profile-section-title" style="color:var(--absent);">Danger Zone</h3>
        <div class="profile-card" style="border:1px solid var(--absent-soft);">
          <div class="profile-action-row">
            <div class="profile-action-info">
              <div class="profile-action-icon" style="color:var(--absent);">
                <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                  <path d="M3 6h18"/>
                  <path d="M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"/>
                </svg>
              </div>
              <div>
                <div class="profile-action-label" style="color:var(--absent);">Clear All Data</div>
                <div class="profile-action-desc">Permanently delete all students, attendance, and holiday data</div>
              </div>
            </div>
            <button onclick="openClearDataModal()" class="profile-btn-danger">Clear All Data</button>
          </div>
        </div>
      </div>

      <div style="text-align:center;padding:24px 0 12px;font-size:11px;color:var(--text-muted);">
        App version ${APP_VERSION}
      </div>
    </div>

    <div id="clearDataModal" class="modal-overlay hidden">
      <div class="modal-content" style="max-width:440px;">
        <div class="modal-header" style="border-bottom-color:var(--absent);">
          <h3 id="clearDataTitle" style="color:var(--absent);display:flex;align-items:center;gap:8px;">
            <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <path d="M10.29 3.86 1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/>
              <line x1="12" y1="9" x2="12" y2="13"/>
              <line x1="12" y1="17" x2="12.01" y2="17"/>
            </svg>
            <span id="clearDataHeaderText">Warning</span>
          </h3>
          <button onclick="closeClearDataModal()" class="modal-close">✕</button>
        </div>
        <div class="modal-body">
          <div id="clearDataStep1" style="text-align:center;padding:8px 0;">
            <svg width="56" height="56" viewBox="0 0 24 24" fill="none" stroke="var(--absent)" stroke-width="1.5" style="margin-bottom:12px;">
              <path d="M3 6h18"/>
              <path d="M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"/>
              <line x1="10" y1="11" x2="10" y2="17"/>
              <line x1="14" y1="11" x2="14" y2="17"/>
            </svg>
            <h4 style="color:var(--text-dark);font-size:16px;margin-bottom:8px;">Delete all data?</h4>
            <p style="color:var(--text-muted);font-size:14px;line-height:1.5;">
              This will permanently delete <strong>all students, attendance records, holidays, and settings</strong>.<br><br>
              <span style="color:var(--absent);font-weight:600;">This action cannot be undone.</span>
            </p>
          </div>

          <div id="clearDataStep2" style="display:none;text-align:center;padding:8px 0;">
            <h4 style="color:var(--absent);font-size:16px;margin-bottom:8px;">Last chance!</h4>
            <p style="color:var(--text-muted);font-size:14px;line-height:1.5;">
              Type "DELETE" below to confirm.
            </p>
            <input type="text" id="clearDataConfirmInput" placeholder="Type DELETE to confirm" autocomplete="off"
                   style="margin-top:14px;width:100%;padding:10px 12px;border:1px solid var(--border-subtle);border-radius:10px;font-size:14px;text-align:center;text-transform:uppercase;font-weight:700;letter-spacing:1px;outline:none;"
                   oninput="checkClearDataConfirm(this.value)">
          </div>

          <div class="import-actions" style="margin-top:20px;justify-content:center;gap:10px;">
            <button onclick="closeClearDataModal()" class="btn-secondary" style="min-width:110px;">Cancel</button>
            <button id="clearDataNextBtn" onclick="advanceClearData()" class="btn-danger" style="min-width:110px;">
              <span id="clearDataNextBtnText">Continue</span>
            </button>
          </div>
        </div>
      </div>
    </div>
  `;
}

function openClearDataModal() {
  const modal = document.getElementById('clearDataModal');
  if (!modal) return;
  profileState.clearDataStep = 1;
  document.getElementById('clearDataStep1').style.display = 'block';
  document.getElementById('clearDataStep2').style.display = 'none';
  document.getElementById('clearDataHeaderText').textContent = 'Warning';
  document.getElementById('clearDataNextBtnText').textContent = 'Continue';
  document.getElementById('clearDataConfirmInput').value = '';
  const btn = document.getElementById('clearDataNextBtn');
  btn.disabled = false;
  btn.style.opacity = '1';
  btn.style.cursor = 'pointer';
  modal.classList.remove('hidden');
}

function closeClearDataModal() {
  const modal = document.getElementById('clearDataModal');
  if (modal) modal.classList.add('hidden');
  profileState.clearDataStep = 0;
}

function advanceClearData() {
  if (profileState.clearDataStep === 1) {
    profileState.clearDataStep = 2;
    document.getElementById('clearDataStep1').style.display = 'none';
    document.getElementById('clearDataStep2').style.display = 'block';
    document.getElementById('clearDataHeaderText').textContent = 'Final Confirmation';
    document.getElementById('clearDataNextBtnText').textContent = 'Delete Everything';
    const btn = document.getElementById('clearDataNextBtn');
    btn.disabled = true;
    btn.style.opacity = '0.5';
    btn.style.cursor = 'not-allowed';
    const input = document.getElementById('clearDataConfirmInput');
    input.value = '';
    setTimeout(() => input.focus(), 100);
  } else if (profileState.clearDataStep === 2) {
    const input = document.getElementById('clearDataConfirmInput');
    const typed = (input.value || '').trim().toUpperCase();
    if (typed !== 'DELETE') { showToast('Please type DELETE to confirm', 'warn'); return; }
    closeClearDataModal();
    performClearAllData();
  }
}

function checkClearDataConfirm(value) {
  const btn = document.getElementById('clearDataNextBtn');
  if (!btn) return;
  const matches = (value || '').trim().toUpperCase() === 'DELETE';
  btn.disabled = !matches;
  btn.style.opacity = matches ? '1' : '0.5';
  btn.style.cursor = matches ? 'pointer' : 'not-allowed';
}

async function performClearAllData() {
  try {
    showLoading();
    await clearAllStores();
    localStorage.removeItem('app_config');
    localStorage.removeItem('lastBackupDate');
    localStorage.removeItem('students');
    localStorage.removeItem('attendance');
    localStorage.removeItem('holidays');
    localStorage.removeItem('settings');

    // Reset the dashboard cache so the next render reflects the empty state.
    if (typeof window !== 'undefined') {
      // dashboardCacheSignature is a var in app.js; the reset is done via
      // calling renderDashboard(true) below, which forces a refresh.
    }

    profileState.config = null;
    if (typeof updateHeaderAndProfileInputs === 'function') updateHeaderAndProfileInputs();
    renderProfilePage();

    if (typeof renderDashboard === 'function') await renderDashboard(true);
    if (typeof initRegisterPage === 'function') await initRegisterPage();
    if (typeof initStudentsPage === 'function') await initStudentsPage();
    if (typeof initReportsPage === 'function') await initReportsPage();
    if (typeof initHolidaysPage === 'function') await initHolidaysPage();

    hideLoading();
    showToast('All data cleared successfully', 'info');
    if (typeof showSetupModal === 'function') showSetupModal();
  } catch (e) {
    console.error('Clear data failed:', e);
    hideLoading();
    showToast('Failed to clear data', 'error');
  }
}

async function backupData() {
  try {
    showLoading();
    const students = sortStudentsByGenderThenName(await getStoreData('students'));
    const attendance = await getStoreData('attendance');
    const holidays = await getStoreData('holidays');
    const config = getConfig();

    const backup = {
      version: '1.2',
      timestamp: new Date().toISOString(),
      data: { students, attendance, holidays, config }
    };

    const json = JSON.stringify(backup, null, 2);
    const filename = `attendance_backup_${todayIso()}.json`;
    downloadFile(filename, json, 'application/json');
    localStorage.setItem('lastBackupDate', new Date().toISOString());
    hideLoading();
  } catch (e) {
    console.error('Backup failed:', e);
    hideLoading();
    showToast('Backup failed. Please try again.', 'error');
  }
}

function restoreData() {
  const input = document.createElement('input');
  input.type = 'file';
  input.accept = '.json';
  input.onchange = async (e) => {
    const file = e.target.files[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = async (event) => {
      try {
        const backup = JSON.parse(event.target.result);
        if (!backup.version || !backup.data) { showToast('Invalid backup file format', 'error'); return; }
        const ok = await appConfirm(
          `This will replace all current data with the backup from ${new Date(backup.timestamp).toLocaleDateString()}. Continue?`,
          { title: 'Restore backup', confirmText: 'Replace all data', danger: true }
        );
        if (!ok) return;

        showLoading();
        await clearAllStores();
        // Also drop any stale localStorage config so IDB and localStorage agree.
        localStorage.removeItem('app_config');

        if (backup.data.config) saveConfig(backup.data.config);
        if (backup.data.students) for (const s of backup.data.students) await saveStoreData('students', s);
        if (backup.data.attendance) for (const r of backup.data.attendance) await saveStoreData('attendance', r);
        if (backup.data.holidays) for (const h of backup.data.holidays) await saveStoreData('holidays', h);

        localStorage.setItem('lastBackupDate', new Date().toISOString());
        hideLoading();
        showToast('Data restored successfully!', 'success');

        profileState.config = getConfig();
        renderProfilePage();
        if (typeof updateHeaderAndProfileInputs === 'function') updateHeaderAndProfileInputs();
        if (typeof renderDashboard === 'function') await renderDashboard(true);
        if (typeof initRegisterPage === 'function') await initRegisterPage();
        if (typeof initStudentsPage === 'function') await initStudentsPage();
        if (typeof initReportsPage === 'function') await initReportsPage();
        if (typeof initHolidaysPage === 'function') await initHolidaysPage();
      } catch (err) {
        console.error('Restore failed:', err);
        hideLoading();
        showToast('Failed to restore data. Invalid file format.', 'error');
      }
    };
    reader.readAsText(file);
  };
  input.click();
}

function setupProfileListeners() {
  const form = document.getElementById('profileForm');
  if (form) form.addEventListener('submit', handleUpdateProfile);
}

function handleUpdateProfile(e) {
  e.preventDefault();
  const firstMonday = document.getElementById('profFirstMonday').value;
  const numWeeks = document.getElementById('profNumWeeks').value;
  const error = validateTermConfig({ firstMonday, numWeeks });
  if (error) { showToast(error, 'error'); return; }

  const config = {
    schoolName: document.getElementById('profSchoolName').value.trim(),
    teacherName: document.getElementById('profTeacherName').value.trim(),
    className: document.getElementById('profClassName').value.trim(),
    firstMonday,
    term: document.getElementById('profTermSelect').value,
    numWeeks: parseInt(numWeeks, 10)
  };
  saveConfig(config);
  profileState.config = config;
  renderProfilePage();
  showToast('Profile updated successfully!', 'success');
  if (typeof updateHeaderAndProfileInputs === 'function') updateHeaderAndProfileInputs();
}

window.initProfilePage = initProfilePage;
window.backupData = backupData;
window.restoreData = restoreData;
window.openClearDataModal = openClearDataModal;
window.closeClearDataModal = closeClearDataModal;
window.advanceClearData = advanceClearData;
window.checkClearDataConfirm = checkClearDataConfirm;
window.handleUpdateProfile = handleUpdateProfile;