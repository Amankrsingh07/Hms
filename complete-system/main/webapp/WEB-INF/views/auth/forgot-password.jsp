<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<% String role = String.valueOf(request.getAttribute("requestedRole") == null ? "PATIENT" : request.getAttribute("requestedRole")); %>
<!doctype html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Forgot password | Smart HMS</title>
    <link href="${pageContext.request.contextPath}/assets/css/bootstrap-5.3.8.min.css" rel="stylesheet">
    <link href="${pageContext.request.contextPath}/assets/css/app.css?v=20261024-password-recovery" rel="stylesheet">
</head>
<body class="login-page">
<main class="auth-shell">
    <section class="auth-panel">
        <div class="welcome-icon" aria-hidden="true">✳</div>
        <p class="login-kicker">ACCOUNT RECOVERY</p>
        <h1 class="h3 mb-2">Forgot your password?</h1>
        <p class="text-muted mb-4" id="recovery-help">Use your registered mobile number to receive a verification code and reset your password.</p>
        <% if(request.getAttribute("error") != null){ %><div class="alert alert-danger" role="alert"><%= request.getAttribute("error") %></div><% } %>
        <% if(request.getAttribute("success") != null){ %><div class="alert alert-success" role="status"><%= request.getAttribute("success") %></div><% } %>
        <form method="post" action="${pageContext.request.contextPath}/password/forgot" novalidate>
            <%@ include file="/WEB-INF/views/shared/csrf-field.jspf" %>
            <% if(Boolean.TRUE.equals(request.getAttribute("otpStage"))){ %><input type="hidden" name="role" value="<%= role %>"><% } %>
            <div class="mb-3"><label class="form-label" for="role">Account type</label><select class="form-select" id="role" name="role" <%= Boolean.TRUE.equals(request.getAttribute("otpStage")) ? "disabled" : "" %>><option value="ADMIN" <%= "ADMIN".equals(role)?"selected":"" %>>Admin</option><option value="DOCTOR" <%= "DOCTOR".equals(role)?"selected":"" %>>Doctor</option><option value="PATIENT" <%= "PATIENT".equals(role)?"selected":"" %>>Patient</option></select></div>
            <div id="otp-recovery" <%= "PATIENT".equals(role) || "DOCTOR".equals(role) ? "" : "hidden" %>>
              <% if(Boolean.TRUE.equals(request.getAttribute("otpStage"))){ %>
                <input type="hidden" name="action" value="verifyOtp"><input type="hidden" name="method" value="phone"><input type="hidden" name="contact" value="<c:out value='${requestScope.contact}'/>">
                <p class="text-muted">Enter the verification code and choose a new password.</p>
                <div class="mb-3"><label class="form-label" for="otp">6-digit verification code</label><input class="form-control" id="otp" name="otp" inputmode="numeric" autocomplete="one-time-code" pattern="[0-9]{6}" maxlength="6" required></div>
                <div class="mb-3"><label class="form-label" for="newPassword">New password</label><input class="form-control" id="newPassword" name="newPassword" type="password" minlength="8" autocomplete="new-password" required></div>
                <div class="mb-3"><label class="form-label" for="confirmPassword">Confirm new password</label><input class="form-control" id="confirmPassword" name="confirmPassword" type="password" minlength="8" autocomplete="new-password" required></div>
                <button class="btn btn-primary w-100" type="submit">Reset password</button>
              <% } else { %>
                <input type="hidden" name="action" value="sendOtp">
                <div class="mb-3"><label class="form-label" for="contact">Registered mobile number</label><input class="form-control" id="contact" name="contact" type="tel" maxlength="20" autocomplete="tel" required></div>
                <button class="btn btn-primary w-100" type="submit">Send verification code</button>
              <% } %>
            </div>
            <div id="staff-recovery" <%= "PATIENT".equals(role) || "DOCTOR".equals(role) ? "hidden" : "" %>>
              <p class="text-muted">Verification-code recovery is available for Patient and Doctor accounts. Please contact system support for this account type.</p>
            </div>
        </form>
        <p class="mt-3 mb-0 text-center">Remembered your password? <a href="${pageContext.request.contextPath}/<%= role.toLowerCase() %>/login">Back to sign in</a></p>
    </section>
</main>
<script>
  const roleSelect = document.getElementById('role');
  const otpRecovery = document.getElementById('otp-recovery');
  const staffRecovery = document.getElementById('staff-recovery');
  roleSelect.addEventListener('change', () => {
    const otp = roleSelect.value === 'PATIENT' || roleSelect.value === 'DOCTOR';
    otpRecovery.hidden = !otp;
    staffRecovery.hidden = otp;
  });
</script>
</body>
</html>
