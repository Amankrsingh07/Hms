<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%
    String selectedRole = request.getAttribute("selectedRole") == null ? "ANY" : String.valueOf(request.getAttribute("selectedRole"));
    String roleTitle = "ANY".equals(selectedRole) ? "Staff and Patient Login" : selectedRole.substring(0, 1) + selectedRole.substring(1).toLowerCase() + " Login";
    String actionPath = "ANY".equals(selectedRole) ? "/login" : "/" + selectedRole.toLowerCase() + "/login";
    String csrfToken = (String) request.getAttribute("csrfToken");
    if (csrfToken == null || csrfToken.isBlank()) csrfToken = (String) session.getAttribute("csrfToken");
    if (csrfToken == null || csrfToken.isBlank()) {
        csrfToken = java.util.UUID.randomUUID().toString();
        session.setAttribute("csrfToken", csrfToken);
    }
%>
<!doctype html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="theme-color" content="#f4f8fb">
    <title>Sign in | Smart Hospital Management System</title>
    <link href="${pageContext.request.contextPath}/assets/css/bootstrap-5.3.8.min.css" rel="stylesheet">
    <link href="${pageContext.request.contextPath}/assets/css/app.css?v=20261026-nurse-role-row" rel="stylesheet">
</head>
<body class="login-page">
<main class="login-shell">
    <section class="login-visual" aria-label="Smart Hospital Management System">
        <a class="visual-brand" href="${pageContext.request.contextPath}/login"><span class="brand-symbol" aria-hidden="true">✚</span><span>Smart HMS<small>SMART HOSPITAL MANAGEMENT</small></span></a>
        <div class="visual-copy">
            <span class="live-pill"><i aria-hidden="true"></i> CARE, CONNECTED</span>
            <h1>Better care.<br><em>Closer to you.</em></h1>
            <p>A secure place for your care team to coordinate appointments, records and hospital operations.</p>
            <div class="visual-services"><span>♡ &nbsp; Patient-first care</span><span>✚ &nbsp; Trusted clinicians</span><span>◷ &nbsp; Connected care teams</span></div>
        </div>
        <div class="visual-footer"><span>Smart Hospital Management System</span><span>Secure portal</span></div>
    </section>
    <section class="login-side">
        <div class="login-topline"><span>Need access?</span><a href="${pageContext.request.contextPath}/admin/portal?tab=administrators">Create an Admin account <b aria-hidden="true">↗</b></a><button class="login-theme-toggle" type="button" data-theme-toggle aria-label="Switch to dark mode">Dark mode</button></div>
        <div class="auth-panel login-card">
            <div class="welcome-icon" aria-hidden="true">✳</div>
            <p class="login-kicker">WELCOME BACK</p>
            <h2 class="login-heading">Sign in to your account</h2>
            <p class="text-muted mb-4">Use your registered email and password to continue.</p>
            <% if (request.getAttribute("roleMismatchNotice") != null) { %><div class="alert alert-info" role="status"><%= request.getAttribute("roleMismatchNotice") %></div><% } %>
            <div class="role-switch mb-4" aria-label="Choose login role">
                <a class="<%= "ADMIN".equals(selectedRole) ? "active" : "" %>" href="${pageContext.request.contextPath}/admin/login" <%= "ADMIN".equals(selectedRole) ? "aria-current=\"page\"" : "" %>>Admin</a>
                <a class="<%= "DOCTOR".equals(selectedRole) ? "active" : "" %>" href="${pageContext.request.contextPath}/doctor/login" <%= "DOCTOR".equals(selectedRole) ? "aria-current=\"page\"" : "" %>>Doctor</a>
                <a class="<%= "PATIENT".equals(selectedRole) ? "active" : "" %>" href="${pageContext.request.contextPath}/patient/login" <%= "PATIENT".equals(selectedRole) ? "aria-current=\"page\"" : "" %>>Patient</a>
                <a class="<%= "NURSE".equals(selectedRole) ? "active" : "" %>" href="${pageContext.request.contextPath}/nurse/login" <%= "NURSE".equals(selectedRole) ? "aria-current=\"page\"" : "" %>>Nurse</a>
            </div>
            <% if (request.getAttribute("error") != null) { %><div class="alert alert-danger" role="alert"><%= request.getAttribute("error") %></div><% } %>
            <% if (request.getAttribute("success") != null) { %><div class="alert alert-success" role="status"><%= request.getAttribute("success") %></div><% } %>
            <form method="post" action="${pageContext.request.contextPath}<%= actionPath %>" data-login-form novalidate>
                <input type="hidden" name="csrfToken" value="<%= csrfToken %>">
                <div class="mb-3"><label class="form-label" for="email">Email address</label><input class="form-control" id="email" name="email" type="email" autocomplete="username" inputmode="email" maxlength="160" required><div class="invalid-feedback">Enter a valid email address.</div></div>
                <div class="mb-2"><div class="form-label-row"><label class="form-label" for="password">Password</label></div><div class="password-wrap"><input class="form-control" id="password" name="password" type="password" autocomplete="current-password" required><button class="password-toggle" type="button" data-password-toggle aria-label="Show password" aria-pressed="false">Show</button><div class="invalid-feedback">Enter your password.</div></div></div>
                <button class="btn btn-primary w-100 login-submit" type="submit"><span data-submit-label>Sign in securely</span><span class="submit-arrow" aria-hidden="true">→</span></button>
            </form>
            <div class="small text-muted mt-3 mb-0 text-center demo-hint" aria-label="Local development demo accounts">
                <strong>Local demo accounts</strong><br>
                Admin: <code>admin@shms.local</code><br>
                Doctor: <code>doctor@shms.local</code><br>
                Patient: <code>patient@shms.local</code><br>
                Nurse: <code>nurse@shms.local</code><br>
                Password for all: <code>Password@123</code>
            </div>
            <% if ("PATIENT".equals(selectedRole) || "ANY".equals(selectedRole)) { %>
                <p class="patient-signup-prompt">New patient? <a href="${pageContext.request.contextPath}/register">Create your patient account</a></p>
            <% } else if ("DOCTOR".equals(selectedRole)) { %>
                <p class="patient-signup-prompt">New doctor? <a href="${pageContext.request.contextPath}/register/doctor">Submit your doctor registration for Admin approval</a></p>
            <% } else if ("NURSE".equals(selectedRole)) { %>
                <p class="patient-signup-prompt">New nursing staff? <a href="${pageContext.request.contextPath}/register/nurse">Register as Nurse or Paramedical staff for Admin approval</a></p>
            <% } else if ("ADMIN".equals(selectedRole)) { %>
                <p class="patient-signup-prompt">Need an admin account? <a href="${pageContext.request.contextPath}/admin/portal?tab=administrators">Create an Admin account</a></p>
            <% } %>
            <div class="secure-note"><span aria-hidden="true">⌑</span> Your health information is protected and secure</div>
        </div>
        <div class="mobile-brand"><span class="brand-symbol">✚</span> Smart HMS <small>SMART HOSPITAL MANAGEMENT</small></div>
    </section>
</main>
<script src="${pageContext.request.contextPath}/assets/js/app.js?v=20261030-no-email-preference"></script>
</body>
</html>
