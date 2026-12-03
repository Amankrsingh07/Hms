<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%!
    private String escapeHtml(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("\"", "&quot;")
                .replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;");
    }
%>
<%
    Object emailAttribute = request.getAttribute("userEmail");
    String userEmail = emailAttribute == null ? "your account" : String.valueOf(emailAttribute);
    Object portalAttribute = request.getAttribute("portalPath");
    String portalPath = portalAttribute == null ? "/login" : String.valueOf(portalAttribute);
%>
<!doctype html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="theme-color" content="#f3f7f7">
    <title>Change password | Smart HMS</title>
    <link href="${pageContext.request.contextPath}/assets/css/bootstrap-5.3.8.min.css" rel="stylesheet">
    <link href="${pageContext.request.contextPath}/assets/css/app.css?v=20261103-password-theme" rel="stylesheet">
</head>
<body class="login-page password-page">
<main class="login-shell password-shell">
    <section class="login-visual password-visual" aria-label="Smart HMS account security">
        <a class="visual-brand" href="${pageContext.request.contextPath}/login">
            <span class="brand-symbol" aria-hidden="true">✚</span>
            <span>Smart HMS<small>SMART HOSPITAL MANAGEMENT</small></span>
        </a>
        <div class="visual-copy password-visual-copy">
            <span class="live-pill"><i aria-hidden="true"></i> ACCOUNT SECURITY</span>
            <h1>Protect your<br><em>care account.</em></h1>
            <p>Your account keeps appointments and health records together. A strong password helps keep that information private.</p>
            <div class="password-assurances" aria-label="Security guidance">
                <div><span aria-hidden="true">✓</span><p><strong>Choose a unique password</strong><small>Avoid reusing a password from another site.</small></p></div>
                <div><span aria-hidden="true">⌑</span><p><strong>Keep it private</strong><small>Smart HMS staff will never ask you to share it.</small></p></div>
            </div>
        </div>
        <div class="visual-footer"><span>Smart Hospital Management System</span><span>Secure portal</span></div>
    </section>

    <section class="login-side password-side">
        <div class="login-topline">
            <a href="${pageContext.request.contextPath}<%= escapeHtml(portalPath) %>">← Back to your portal</a>
            <button class="login-theme-toggle" type="button" data-theme-toggle aria-label="Switch to dark mode">Dark mode</button>
        </div>

        <div class="auth-panel login-card password-card">
            <div class="welcome-icon" aria-hidden="true">⌑</div>
            <p class="login-kicker">ACCOUNT SECURITY</p>
            <h1 class="login-heading">Change your password</h1>
            <p class="password-intro">Signed in as <strong><%= escapeHtml(userEmail) %></strong>. Verify your current password, then set a new one.</p>

            <% if(request.getAttribute("error") != null){ %>
                <div class="alert alert-danger" role="alert"><%= escapeHtml(String.valueOf(request.getAttribute("error"))) %></div>
            <% } %>
            <% if(request.getAttribute("success") != null){ %>
                <div class="alert alert-success" role="status"><%= escapeHtml(String.valueOf(request.getAttribute("success"))) %></div>
            <% } %>

            <form class="password-form" method="post" action="${pageContext.request.contextPath}/account/password" novalidate>
                <%@ include file="/WEB-INF/views/shared/csrf-field.jspf" %>
                <div class="mb-3">
                    <label class="form-label" for="currentPassword">Current password</label>
                    <div class="password-wrap">
                        <input class="form-control" id="currentPassword" name="currentPassword" type="password" autocomplete="current-password" required>
                        <button class="password-toggle" type="button" data-password-toggle data-target="currentPassword" aria-label="Show current password" aria-pressed="false">Show</button>
                    </div>
                </div>
                <div class="mb-3">
                    <label class="form-label" for="newPassword">New password</label>
                    <div class="password-wrap">
                        <input class="form-control" id="newPassword" name="newPassword" type="password" autocomplete="new-password" minlength="8" aria-describedby="password-guidance" required>
                        <button class="password-toggle" type="button" data-password-toggle data-target="newPassword" aria-label="Show new password" aria-pressed="false">Show</button>
                    </div>
                    <div class="form-text" id="password-guidance">At least 8 characters, with uppercase, lowercase, and a number.</div>
                </div>
                <div class="mb-3">
                    <label class="form-label" for="confirmPassword">Confirm new password</label>
                    <div class="password-wrap">
                        <input class="form-control" id="confirmPassword" name="confirmPassword" type="password" autocomplete="new-password" minlength="8" required>
                        <button class="password-toggle" type="button" data-password-toggle data-target="confirmPassword" aria-label="Show password confirmation" aria-pressed="false">Show</button>
                    </div>
                </div>
                <button class="btn btn-primary w-100 login-submit" type="submit"><span>Update password</span><span class="submit-arrow" aria-hidden="true">→</span></button>
            </form>

            <div class="secure-note"><span aria-hidden="true">⌑</span> Your health information is protected and secure</div>
        </div>
        <div class="mobile-brand"><span class="brand-symbol">✚</span> Smart HMS <small>SMART HOSPITAL MANAGEMENT</small></div>
    </section>
</main>
<script src="${pageContext.request.contextPath}/assets/js/app.js?v=20261103-password-theme"></script>
</body>
</html>
