const TOKEN_KEY = "pending_admin_token";
let uptimeTimer = null;
let currentUser = null;
let userRequestPending = false;

function getToken() {
    return sessionStorage.getItem(TOKEN_KEY);
}

function setToken(token) {
    sessionStorage.setItem(TOKEN_KEY, token);
}

function endSession() {
    sessionStorage.removeItem(TOKEN_KEY);
    document.querySelector("main").classList.add("hidden");
    window.location.reload();
}

function showLoginModal(show) {
    const modal = document.getElementById("loginModal");
    if (!modal) return;
    modal.classList.toggle("hidden", !show);
}

function showStatus(message, type = "success") {
    const el = document.getElementById("statusMessage");
    if (!el) return;
    if (!message) {
        el.classList.add("hidden");
        return;
    }
    el.textContent = message;
    el.className = `alert ${type === "error" ? "alert-error" : "alert-success"}`;
}

function formatDate(isoString) {
    if (!isoString) return "Never";
    return new Date(isoString).toLocaleString();
}

function formatUptime(ms) {
    const totalSeconds = Math.floor(ms / 1000);
    const d = Math.floor(totalSeconds / 86400);
    const h = Math.floor((totalSeconds % 86400) / 3600);
    const m = Math.floor((totalSeconds % 3600) / 60);
    const s = totalSeconds % 60;
    return `${d}d ${h}h ${m}m ${s}s`;
}

async function adminFetch(url, options = {}) {
    const token = getToken();
    const headers = {
        "Content-Type": "application/json",
        ...(options.headers || {}),
    };
    if (token) {
        headers["X-Admin-Token"] = token;
    }

    const res = await fetch(url, { ...options, headers });
    if (res.status === 401 || res.status === 403) {
        endSession();
        throw new Error("Admin session expired. Please sign in again.");
    }

    const text = await res.text();
    let data = null;
    try {
        data = text ? JSON.parse(text) : null;
    } catch {
        data = text;
    }

    if (!res.ok) {
        const msg = (data && data.message) || (typeof data === "string" && data) || `Request failed (${res.status})`;
        throw new Error(msg);
    }
    return data;
}

// ---------- Dashboard Page ----------
async function loadDashboard() {
    showStatus("");
    try {
        const data = await adminFetch("/api/admin/dashboard");

        document.getElementById("totalUsers").textContent = data.totalUsers;
        document.getElementById("softDeletedUsers").textContent =
            `${data.softDeletedUsers} soft-deleted`;

        document.getElementById("verifiedUsers").textContent = data.verifiedUsers;
        const verifiedPct = data.totalUsers > 0
            ? ((data.verifiedUsers / data.totalUsers) * 100).toFixed(1)
            : "0.0";
        document.getElementById("verifiedPercent").textContent = `${verifiedPct}% of all users`;

        document.getElementById("totalTasks").textContent = data.totalTasks;
        document.getElementById("taskBreakdown").textContent =
            `${data.pendingTasks} pending · ${data.completedTasks} completed`;

        // Live ticking uptime
        const startedMs = new Date(data.serverStartedAt).getTime();
        document.getElementById("serverStartedAt").textContent =
            `Started ${formatDate(data.serverStartedAt)}`;
        if (uptimeTimer) clearInterval(uptimeTimer);
        const updateClock = () => {
            document.getElementById("serverUptime").textContent = formatUptime(Date.now() - startedMs);
        };
        updateClock();
        uptimeTimer = setInterval(updateClock, 1000);

        // Pending / Completed Ratio
        const ratioText = data.pendingToCompletedRatio !== null
            ? `${data.pendingToCompletedRatio} : 1 (Pending to Completed)`
            : data.pendingTasks > 0
                ? `${data.pendingTasks} Pending : 0 Completed`
                : "No active tasks yet";

        document.getElementById("ratioSummary").textContent = ratioText;
        document.getElementById("pendingBar").style.width = `${data.pendingPercentage}%`;
        document.getElementById("completedBar").style.width = `${data.completedPercentage}%`;
        document.getElementById("ratioLegend").textContent =
            `Pending: ${data.pendingTasks} (${data.pendingPercentage}%) · Completed: ${data.completedTasks} (${data.completedPercentage}%)`;

        // Category % Breakdown
        const catContainer = document.getElementById("categoryList");
        catContainer.innerHTML = "";
        if (!data.categoryBreakdown || data.categoryBreakdown.length === 0) {
            catContainer.innerHTML = `<p class="subtitle">No active tasks to categorize yet.</p>`;
        } else {
            data.categoryBreakdown.forEach((cat) => {
                const row = document.createElement("div");
                row.className = "category-row";
                row.innerHTML = `
          <div class="category-meta">
            <strong>${escapeHtml(cat.category)}</strong>
            <span>${cat.count} tasks (${cat.percentage}%)</span>
          </div>
          <div class="bar-track">
            <div class="bar-fill" style="width: ${cat.percentage}%"></div>
          </div>
        `;
                catContainer.appendChild(row);
            });
        }
    } catch (err) {
        showStatus(err.message, "error");
    }
}

// ---------- User Lookup Page ----------
function renderUser(user) {
    currentUser = user;
    const card = document.getElementById("userCard");
    card.classList.remove("hidden");

    document.getElementById("userEmail").textContent = user.email;
    document.getElementById("userName").textContent = `${user.firstName} ${user.lastName} (ID #${user.id})`;

    const verifiedBadge = document.getElementById("verifiedBadge");
    verifiedBadge.textContent = user.verified ? "Email Verified" : "Unverified";
    verifiedBadge.className = `badge ${user.verified ? "badge-active" : "badge-neutral"}`;

    const statusBadge = document.getElementById("accountStatusBadge");
    statusBadge.textContent = user.deleted ? "Soft-Deleted" : "Active";
    statusBadge.className = `badge ${user.deleted ? "badge-deleted" : "badge-active"}`;

    document.getElementById("userCreatedAt").textContent = formatDate(user.createdAt);
    document.getElementById("userLastUsage").textContent = user.lastTaskUpdatedAt
        ? formatDate(user.lastTaskUpdatedAt)
        : "No task activity yet";

    document.getElementById("userTotalTasks").textContent = user.totalTaskCount;
    document.getElementById("userCompletedTasks").textContent = user.completedTaskCount;
    document.getElementById("userPendingTasks").textContent = user.pendingTaskCount;

    const ratioStr = user.completedToPendingRatio !== null
        ? `${user.completedToPendingRatio} : 1 (${user.completedPercentage}% / ${user.pendingPercentage}%)`
        : user.completedTaskCount > 0
            ? `All completed (${user.completedTaskCount} : 0)`
            : "N/A (0 tasks)";
    document.getElementById("userRatio").textContent = ratioStr;

    document.getElementById("userGoogleStatus").textContent = user.googleCalendarConnected
        ? `Yes (Sync ${user.googleCalendarSyncEnabled ? "ON" : "OFF"})`
        : "No";
    document.getElementById("userGoogleEmail").textContent = user.googleCalendarEmail || "Not connected";

    const deletedInfo = document.getElementById("deletedInfo");
    const softDeleteBtn = document.getElementById("softDeleteBtn");
    const reactivateBtn = document.getElementById("reactivateBtn");

    if (user.deleted) {
        deletedInfo.textContent = `Marked deleted on ${formatDate(user.deletedAt)}. Permanent database purge occurs 10 days after deletion.`;
        softDeleteBtn.classList.add("hidden");
        reactivateBtn.classList.remove("hidden");
    } else {
        deletedInfo.textContent = "Account is currently active.";
        softDeleteBtn.classList.remove("hidden");
        reactivateBtn.classList.add("hidden");
    }
}

async function handleUserSearch(e) {
    e.preventDefault();
    const email = document.getElementById("emailInput").value.trim();
    if (!email || userRequestPending) return;

    showStatus("");
    currentUser = null;
    document.getElementById("userCard").classList.add("hidden");
    userRequestPending = true;

    try {
        const user = await adminFetch(`/api/admin/users/search?email=${encodeURIComponent(email)}`);
        renderUser(user);
    } catch (err) {
        showStatus(err.message, "error");
    } finally {
        userRequestPending = false;
    }
}

async function handleAccountStatusChange() {
    if (!currentUser || userRequestPending) return;
    const { id, email, deleted } = currentUser;
    const message = deleted
        ? `Reactivate account ${email}?`
        : `Soft-delete account ${email}? This blocks app access and makes the account eligible for permanent deletion after 10 days.`;
    if (!confirm(message)) return;

    userRequestPending = true;
    try {
        const url = `/api/admin/users/${id}${deleted ? "/reactivate" : ""}`;
        const updated = await adminFetch(url, { method: deleted ? "POST" : "DELETE" });
        renderUser(updated);
        const status = updated.deleted ? "marked as deleted" : "reactivated";
        showStatus(`Account ${updated.email} ${status}.`);
    } catch (err) {
        showStatus(err.message, "error");
    } finally {
        userRequestPending = false;
    }
}

function escapeHtml(str) {
    const div = document.createElement("div");
    div.textContent = str;
    return div.innerHTML;
}

// ---------- Bootstrap & Auth Wiring ----------
document.addEventListener("DOMContentLoaded", () => {
    const page = document.body.dataset.page;

    document.getElementById("logoutBtn")?.addEventListener("click", endSession);

    document.getElementById("loginForm")?.addEventListener("submit", async (e) => {
        e.preventDefault();
        const errEl = document.getElementById("loginError");
        errEl.classList.add("hidden");

        const username = document.getElementById("adminUsername").value.trim();
        const password = document.getElementById("adminPassword").value;

        try {
            const res = await fetch("/api/admin/login", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ username, password }),
            });

            if (res.status === 503) {
                throw new Error("Admin sign-in is disabled. Configure admin credentials on the server.");
            }
            if (!res.ok) {
                throw new Error("Invalid admin username or password.");
            }

            const data = await res.json();
            document.getElementById("adminPassword").value = "";
            setToken(data.token);
            showLoginModal(false);
            if (page === "dashboard") loadDashboard();
        } catch (err) {
            errEl.textContent = err.message;
            errEl.classList.remove("hidden");
        }
    });

    if (page === "dashboard") {
        document.getElementById("refreshBtn")?.addEventListener("click", loadDashboard);
    } else if (page === "users") {
        document.getElementById("userSearchForm")?.addEventListener("submit", handleUserSearch);
        document.getElementById("softDeleteBtn")?.addEventListener("click", handleAccountStatusChange);
        document.getElementById("reactivateBtn")?.addEventListener("click", handleAccountStatusChange);
    }

    if (!getToken()) {
        showLoginModal(true);
    } else if (page === "dashboard") {
        loadDashboard();
    }
});
