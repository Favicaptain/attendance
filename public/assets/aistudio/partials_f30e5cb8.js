// Navigation Component
function createNavbar(activeTab = 'dashboard') {
  return `
    <nav class="bottom-nav">
      <a href="#" class="nav-item ${activeTab === 'dashboard' ? 'active' : ''}" data-target="dashboard">
        <svg class="svg-icon" viewBox="0 0 24 24"><path d="M3 13h8V3H3v10zm0 8h8v-6H3v6zm10 0h8V11h-8v10zm0-18v6h8V3h-8z"/></svg>
        <span>Dashboard</span>
      </a>
      <a href="#" class="nav-item ${activeTab === 'register' ? 'active' : ''}" data-target="register">
        <svg class="svg-icon" viewBox="0 0 24 24"><path d="M19 3H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm-9 14l-5-5 1.41-1.41L10 14.17l7.59-7.59L19 8l-9 9z"/></svg>
        <span>Register</span>
      </a>
      <a href="#" class="nav-item ${activeTab === 'students' ? 'active' : ''}" data-target="students">
        <svg class="svg-icon" viewBox="0 0 24 24"><path d="M16 11c1.66 0 2.99-1.34 2.99-3S17.66 5 16 5c-1.66 0-3 1.34-3 3zm-8 0c1.66 0 2.99-1.34 2.99-3S9.66 5 8 5C6.34 5 5 6.34 5 8s1.34 3 3 3zm0 2c-2.33 0-7 1.17-7 3.5V19h14v-2.5c0-2.33-4.67-3.5-7-3.5zm8 0c-.29 0-.62.02-.97.05 1.16.84 1.97 1.97 1.97 3.45V19h6v-2.5c0-2.33-4.67-3.5-7-3.5z"/></svg>
        <span>Students</span>
      </a>
      <a href="#" class="nav-item ${activeTab === 'holiday' ? 'active' : ''}" data-target="holiday">
        <svg class="svg-icon" viewBox="0 0 24 24"><path d="M17 12h-5v5h5v-5zM16 1v2H8V1H6v2H5c-1.11 0-1.99.9-1.99 2L3 19c0 1.1.89 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2h-1V1h-2zm3 18H5V8h14v11z"/></svg>
        <span>Holiday</span>
      </a>
      <a href="#" class="nav-item ${activeTab === 'reports' ? 'active' : ''}" data-target="reports">
        <svg class="svg-icon" viewBox="0 0 24 24"><path d="M19 3H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zM9 17H7v-7h2v7zm4 0h-2V7h2v10zm4 0h-2v-4h2v4z"/></svg>
        <span>Reports</span>
      </a>
      <a href="#" class="nav-item ${activeTab === 'profile' ? 'active' : ''}" data-target="profile">
        <svg class="svg-icon" viewBox="0 0 24 24"><path d="M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z"/></svg>
        <span>Profile</span>
      </a>
    </nav>
  `;
}

// Inject navbar into page
function injectNavbar(activeTab = 'dashboard') {
  const navbarContainer = document.getElementById('navbar-container');
  if (navbarContainer) {
    navbarContainer.innerHTML = createNavbar(activeTab);
    setupNavbarListeners();
  } else {
    console.warn('Navbar container not found');
  }
}

// Setup navbar click listeners
function setupNavbarListeners() {
  document.querySelectorAll('.nav-item').forEach(item => {
    // Remove any existing listeners to avoid duplicates
    item.removeEventListener('click', handleNavClick);
    item.addEventListener('click', handleNavClick);
  });
}

// Separate handler function for navigation
function handleNavClick(e) {
  e.preventDefault();
  const target = this.getAttribute('data-target');
  if (typeof window.switchTab === 'function') {
    window.switchTab(target);
  } else {
    console.warn('switchTab function not defined yet');
    // Fallback: try to find the function globally
    if (typeof switchTab === 'function') {
      switchTab(target);
    }
  }
}

// Make functions globally available
window.injectNavbar = injectNavbar;
window.setupNavbarListeners = setupNavbarListeners;
window.createNavbar = createNavbar;