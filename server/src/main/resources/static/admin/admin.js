const TOKEN_KEY = "pending_admin_token";
const EXPIRED_KEY = "pending_admin_session_expired";
const byId = (id) => document.getElementById(id);
const number = new Intl.NumberFormat();
const date = new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" });
const page = document.body.dataset.page;

let uptimeTimer;
let currentUser;

function setText(id, text) {
    byId(id).textContent = text;
}

function showNotice(id, message, error = false) {
    const notice = byId(id);
    notice.textContent = message;
    notice.classList.toggle("notice-error", error);
    notice.hidden = !message;
}

function setBusy(button, busy, label) {
    button.disabled = busy;
    (button.querySelector("span") || button).textContent = label;
}

function endSession(expired = false) {
    sessionStorage.removeItem(TOKEN_KEY);
    if (expired) sessionStorage.setItem(EXPIRED_KEY, "true");
    byId("adminView").hidden = true;
    window.location.reload();
}

function showAdmin() {
    byId("signInView").hidden = true;
    byId("adminView").hidden = false;
    document.title = page === "dashboard" ? "Pending Admin · Dashboard" : "Pending Admin · Users";
    if (page === "dashboard") loadDashboard();
}

function formatDate(value) {
    const timestamp = value ? Date.parse(value) : NaN;
    return Number.isFinite(timestamp) ? date.format(timestamp) : "Unavailable";
}

function formatUptime(ms) {
    const seconds = Math.max(0, Math.floor(ms / 1000));
    const days = Math.floor(seconds / 86400);
    const hours = Math.floor(seconds % 86400 / 3600);
    const minutes = Math.floor(seconds % 3600 / 60);
    return `${days}d ${hours}h ${minutes}m ${seconds % 60}s`;
}

async function adminFetch(url, options, failureMessage) {
    const response = await fetch(url, {
        ...options,
        headers: { "X-Admin-Token": sessionStorage.getItem(TOKEN_KEY) },
        cache: "no-store",
    });

    if (response.status === 401 || response.status === 403) {
        endSession(true);
        throw new Error("Your session expired. Please sign in again.");
    }
    if (response.status === 404 && url.startsWith("/api/admin/users/search?")) return null;
    if (response.status === 404) throw new Error("This account is no longer available. Search again to refresh the result.");
    if (!response.ok) throw new Error(failureMessage);
    return response.json();
}

async function signIn(event) {
    event.preventDefault();
    const button = byId("signInBtn");
    if (button.disabled) return;
    showNotice("loginError", "");
    setBusy(button, true, "Signing in…");
    const form = event.currentTarget;
    form.setAttribute("aria-busy", "true");

    try {
        const response = await fetch("/api/admin/login", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
                username: byId("adminUsername").value.trim(),
                password: byId("adminPassword").value,
            }),
        });
        if (response.status === 503) {
            showNotice("loginError", "Admin sign-in is disabled. Check the server's admin configuration.", true);
            return;
        }
        if (response.status === 400 || response.status === 401) {
            showNotice("loginError", "Invalid admin username or password.", true);
            byId("adminPassword").focus();
            return;
        }
        if (!response.ok) throw new Error("Sign-in failed");

        const { token } = await response.json();
        if (typeof token !== "string" || !token) throw new Error("Missing admin token");
        sessionStorage.setItem(TOKEN_KEY, token);
        form.reset();
        setPasswordVisible(false);
        showAdmin();
        byId("pageTitle").focus();
    } catch {
        showNotice("loginError", "Could not sign in. Check that the server is running and try again.", true);
    } finally {
        setBusy(button, false, "Sign in");
        form.setAttribute("aria-busy", "false");
    }
}

function setPasswordVisible(visible) {
    byId("adminPassword").type = visible ? "text" : "password";
    byId("passwordToggle").setAttribute("aria-pressed", visible);
}

function renderCategories(categories) {
    const container = byId("categoryList");
    container.replaceChildren();
    if (!categories.length) {
        const empty = document.createElement("p");
        empty.textContent = "No active tasks to categorize yet.";
        container.append(empty);
        return;
    }

    for (const { category, count, percentage } of categories) {
        const row = document.createElement("div");
        row.innerHTML = '<div class="category-meta"><strong></strong><span></span></div>'
            + '<div class="category-track" aria-hidden="true"><span></span></div>';
        row.querySelector("strong").textContent = category;
        row.querySelector(".category-meta span").textContent = `${number.format(count)} · ${percentage}%`;
        row.querySelector(".category-track span").style.width = `${percentage}%`;
        container.append(row);
    }
}

function renderDashboard(data) {
    const verifiedPercent = data.totalUsers ? (data.verifiedUsers / data.totalUsers * 100).toFixed(1) : "0.0";
    setText("totalUsers", number.format(data.totalUsers));
    setText("softDeletedUsers", `${number.format(data.softDeletedUsers)} soft-deleted`);
    setText("verifiedUsers", number.format(data.verifiedUsers));
    setText("verifiedPercent", `${verifiedPercent}% of all users`);
    setText("totalTasks", number.format(data.totalTasks));
    setText("taskBreakdown", `${number.format(data.pendingTasks)} pending · ${number.format(data.completedTasks)} completed`);

    clearInterval(uptimeTimer);
    const receivedAt = Date.now();
    const updateClock = () => setText("serverUptime", formatUptime(data.uptimeMillis + Date.now() - receivedAt));
    setText("serverStartedAt", `Started ${formatDate(data.serverStartedAt)}`);
    updateClock();
    uptimeTimer = setInterval(updateClock, 1000);

    let ratio = "No active tasks yet";
    if (data.pendingToCompletedRatio != null) {
        ratio = `${data.pendingToCompletedRatio} : 1 pending to completed`;
    } else if (data.pendingTasks > 0) {
        ratio = `${number.format(data.pendingTasks)} : 0 pending to completed`;
    }
    setText("ratioSummary", ratio);
    byId("pendingBar").style.width = `${data.pendingPercentage}%`;
    byId("completedBar").style.width = `${data.completedPercentage}%`;
    setText("pendingLegend", `${number.format(data.pendingTasks)} · ${data.pendingPercentage}%`);
    setText("completedLegend", `${number.format(data.completedTasks)} · ${data.completedPercentage}%`);
    renderCategories(data.categoryBreakdown ?? []);
}

async function loadDashboard() {
    const button = byId("refreshBtn");
    if (button.disabled) return;
    showNotice("statusMessage", "");
    setBusy(button, true, "Refreshing…");
    byId("dashboardContent").setAttribute("aria-busy", "true");

    try {
        const data = await adminFetch("/api/admin/dashboard", {}, "Could not load dashboard metrics. Try refreshing.");
        renderDashboard(data);
        setText("announcement", "Dashboard metrics updated.");
    } catch (error) {
        showNotice("statusMessage", error instanceof TypeError ? "Could not reach the server. Try refreshing." : error.message, true);
        if (!uptimeTimer) renderCategoriesUnavailable();
    } finally {
        setBusy(button, false, "Refresh");
        byId("dashboardContent").setAttribute("aria-busy", "false");
    }
}

function renderCategoriesUnavailable() {
    const unavailable = document.createElement("p");
    unavailable.textContent = "Category data is unavailable.";
    byId("categoryList").replaceChildren(unavailable);
}

function setBadge(id, text, style) {
    const badge = byId(id);
    badge.textContent = text;
    badge.className = style ? `badge badge-${style}` : "badge";
}

function renderUser(user) {
    currentUser = user;
    const names = [user.firstName, user.lastName].filter(Boolean);
    const name = names.join(" ");
    setText("userInitials", names.map((part) => Array.from(part)[0]).join("").toLocaleUpperCase() || "?");
    setText("userName", name || "Unnamed user");
    setText("userEmail", user.email);
    setText("userId", `User #${user.id}`);
    setBadge("accountStatusBadge", user.deleted ? "Soft-deleted" : "Active", user.deleted ? "deleted" : "positive");
    setText("verifiedBadge", user.verified ? "Email verified" : "Email unverified");
    setBadge("userGoogleStatus", user.googleCalendarConnected ? "Connected" : "Not connected",
        user.googleCalendarConnected ? "positive" : "");
    setText("userGoogleSync", user.googleCalendarConnected ? `Sync ${user.googleCalendarSyncEnabled ? "on" : "off"}` : "");
    setText("userGoogleEmail", user.googleCalendarEmail || "Not connected");
    setText("userCreatedAt", formatDate(user.createdAt));
    setText("userLastUsage", user.lastTaskUpdatedAt ? formatDate(user.lastTaskUpdatedAt) : "No activity yet");
    setText("userTotalTasks", number.format(user.totalTaskCount));
    setText("userCompletedTasks", number.format(user.completedTaskCount));
    setText("userPendingTasks", number.format(user.pendingTaskCount));
    let ratio = "No active tasks";
    if (user.completedToPendingRatio != null) {
        ratio = `${user.completedToPendingRatio} : 1 (${user.completedPercentage}% / ${user.pendingPercentage}%)`;
    } else if (user.completedTaskCount > 0) {
        ratio = `${number.format(user.completedTaskCount)} : 0 (all completed)`;
    }
    setText("userRatio", ratio);
    setText("deletedInfo", user.deleted
        ? `Soft-deleted on ${formatDate(user.deletedAt)}. Eligible for permanent deletion after 10 days.`
        : user.verified ? "This account is active." : "Email verification is required before this account can sign in.");

    const action = byId("accountActionBtn");
    action.className = `button ${user.deleted ? "button-primary" : "button-danger-outline"}`;
    action.textContent = user.deleted ? "Reactivate account" : "Soft-delete account";
    byId("searchEmpty").hidden = true;
    byId("userTable").hidden = false;
    byId("userDetails").hidden = false;
}

async function searchUsers(event) {
    event.preventDefault();
    const button = byId("searchBtn");
    const email = byId("emailInput").value.trim();
    if (!email || button.disabled || byId("accountDialog").open) return;

    showNotice("statusMessage", "");
    showNotice("accountNotice", "");
    setText("announcement", "");
    currentUser = null;
    byId("userTable").hidden = true;
    byId("userDetails").hidden = true;
    setText("searchEmpty", "Searching for the account…");
    byId("searchEmpty").hidden = false;
    setBusy(button, true, "Searching…");
    byId("searchResults").setAttribute("aria-busy", "true");

    try {
        const user = await adminFetch(`/api/admin/users/search?email=${encodeURIComponent(email)}`, {},
            "Could not search for the account. Try again.");
        if (user) {
            renderUser(user);
            setText("announcement", `One account found for ${user.email}.`);
        } else {
            setText("searchEmpty", `No account found for ${email}.`);
            setText("announcement", "No matching account.");
        }
    } catch (error) {
        showNotice("statusMessage", error instanceof TypeError ? "Could not reach the server. Try searching again." : error.message, true);
        setText("searchEmpty", "Search again to load an account.");
    } finally {
        byId("searchResults").setAttribute("aria-busy", "false");
        setBusy(button, false, "Search");
    }
}

function openAccountDialog() {
    if (!currentUser) return;
    const { deleted, email } = currentUser;
    const button = byId("confirmActionBtn");
    showNotice("dialogError", "");
    setText("dialogTitle", deleted ? "Reactivate this account?" : "Soft-delete this account?");
    setText("dialogDescription", deleted
        ? `This restores access for ${email}.`
        : `This blocks access for ${email}. The account becomes eligible for permanent deletion after 10 days.`);
    button.className = `button ${deleted ? "button-primary" : "button-danger"}`;
    button.textContent = deleted ? "Reactivate account" : "Soft-delete account";
    byId("accountDialog").showModal();
}

async function changeAccountStatus(event) {
    event.preventDefault();
    const button = byId("confirmActionBtn");
    if (!currentUser || button.disabled) return;

    const { id, deleted } = currentUser;
    const dialog = byId("accountDialog");
    const cancel = byId("cancelActionBtn");
    const label = button.textContent;
    showNotice("accountNotice", "");
    showNotice("dialogError", "");
    cancel.disabled = true;
    setBusy(button, true, deleted ? "Reactivating…" : "Deleting…");
    event.currentTarget.setAttribute("aria-busy", "true");

    try {
        const url = `/api/admin/users/${id}${deleted ? "/reactivate" : ""}`;
        const user = await adminFetch(url, { method: deleted ? "POST" : "DELETE" },
            "Could not update this account. Try again.");
        renderUser(user);
        showNotice("accountNotice", `Account ${user.email} ${user.deleted ? "marked as deleted" : "reactivated"}.`);
        dialog.close();
        byId("accountActionBtn").focus();
    } catch (error) {
        showNotice("dialogError", error instanceof TypeError ? "Could not reach the server. Try again." : error.message, true);
    } finally {
        byId("accountActionForm").setAttribute("aria-busy", "false");
        cancel.disabled = false;
        setBusy(button, false, label);
        if (dialog.open) button.focus();
    }
}

byId("logoutBtn").addEventListener("click", () => endSession());
byId("loginForm").addEventListener("submit", signIn);
byId("passwordToggle").addEventListener("click", () => {
    setPasswordVisible(byId("adminPassword").type === "password");
});

if (page === "dashboard") {
    byId("refreshBtn").addEventListener("click", loadDashboard);
} else {
    const dialog = byId("accountDialog");
    byId("userSearchForm").addEventListener("submit", searchUsers);
    byId("accountActionBtn").addEventListener("click", openAccountDialog);
    byId("accountActionForm").addEventListener("submit", changeAccountStatus);
    byId("cancelActionBtn").addEventListener("click", () => dialog.close());
    dialog.addEventListener("cancel", (event) => {
        if (byId("confirmActionBtn").disabled) event.preventDefault();
    });
}

if (sessionStorage.getItem(TOKEN_KEY)) {
    showAdmin();
} else {
    document.title = "Pending Admin · Sign in";
    byId("signInView").hidden = false;
    if (sessionStorage.getItem(EXPIRED_KEY)) {
        sessionStorage.removeItem(EXPIRED_KEY);
        showNotice("loginError", "Your session expired. Please sign in again.", true);
    }
}
