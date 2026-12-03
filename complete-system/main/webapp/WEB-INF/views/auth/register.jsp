<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ page import="java.util.List,java.util.Map" %>
<% String registrationRole = String.valueOf(request.getAttribute("registrationRole") == null ? "PATIENT" : request.getAttribute("registrationRole")); boolean doctorRegistration = "DOCTOR".equals(registrationRole); boolean nurseRegistration = "NURSE".equals(registrationRole); List<Map<String,Object>> departments = (List<Map<String,Object>>) request.getAttribute("departments"); String selectedDepartment = request.getParameter("departmentId"); String enteredDepartmentName = request.getParameter("newDepartmentName"); if (enteredDepartmentName == null) enteredDepartmentName = ""; String escapedDepartmentName = escapeHtml(enteredDepartmentName); String escapedFullName = escapeHtml(request.getParameter("fullName")); String escapedEmail = escapeHtml(request.getParameter("email")); String escapedPhone = escapeHtml(request.getParameter("phone")); String escapedSpecialization = escapeHtml(request.getParameter("specialization")); String escapedQualification = escapeHtml(request.getParameter("qualification")); String escapedDesignation = escapeHtml(request.getParameter("designation")); String selectedStaffType = request.getParameter("staffType"); if (selectedStaffType == null) selectedStaffType = "NURSE"; String escapedShift = escapeHtml(request.getParameter("shift")); %>
<%! private String escapeHtml(String value) { if (value == null) return ""; return value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;"); } %>
<!doctype html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Register | Smart HMS</title>
    <link href="${pageContext.request.contextPath}/assets/css/bootstrap-5.3.8.min.css" rel="stylesheet">
    <link href="${pageContext.request.contextPath}/assets/css/app.css?v=20261103-register-polish" rel="stylesheet">
</head>
<body class="login-page">
<main class="login-shell registration-shell">
    <section class="login-visual" aria-label="Smart HMS information">
        <a class="visual-brand" href="${pageContext.request.contextPath}/login"><span class="brand-symbol" aria-hidden="true">✚</span><span>Smart HMS<small>SMART HOSPITAL MANAGEMENT</small></span></a>
        <div class="visual-copy">
            <span class="live-pill"><i aria-hidden="true"></i> CARE, CONNECTED</span>
            <h1>Care starts<br><em>with you.</em></h1>
            <p>Create a secure account to manage appointments, keep track of your health records, and stay connected with your care team.</p>
            <div class="visual-services"><span>♡ &nbsp; Patient-first care</span><span>✚ &nbsp; Connected clinicians</span><span>⌑ &nbsp; Private health records</span></div>
        </div>
        <div class="visual-footer"><span>Smart Hospital Management System</span><span>Secure portal</span></div>
    </section>
    <section class="login-side registration-side">
        <div class="login-topline"><span>Already have an account?</span><a href="${pageContext.request.contextPath}/login">Sign in <b aria-hidden="true">→</b></a><button class="login-theme-toggle" type="button" data-theme-toggle aria-label="Switch to dark mode">Dark mode</button></div>
        <div class="auth-panel login-card registration-card">
            <div class="welcome-icon" aria-hidden="true">✳</div>
            <p class="login-kicker">JOIN SMART HMS</p>
            <h1 class="login-heading"><%= doctorRegistration ? "Doctor Registration" : nurseRegistration ? "Nursing Staff Registration" : "Patient Registration" %></h1>
            <p class="text-muted mb-4"><%= doctorRegistration || nurseRegistration ? "Submit your details for hospital administrator approval." : "Create your secure patient account to get started." %></p>

        <% if (request.getAttribute("error") != null) { %>
            <div class="alert alert-danger" role="alert"><%= request.getAttribute("error") %></div>
        <% } %>

        <form class="registration-form" method="post" action="${pageContext.request.contextPath}<%= doctorRegistration ? "/register/doctor" : nurseRegistration ? "/register/nurse" : "/register" %>" data-registration-form><%@ include file="/WEB-INF/views/shared/csrf-field.jspf" %>
            <% if (nurseRegistration) { %>
                <div class="mb-3"><label class="form-label" for="staffType">Staff role</label><select class="form-select" id="staffType" name="staffType" required><option value="NURSE" <%= "NURSE".equals(selectedStaffType) ? "selected" : "" %>>Nurse</option><option value="PARAMEDICAL" <%= "PARAMEDICAL".equals(selectedStaffType) ? "selected" : "" %>>Paramedical staff</option></select></div>
                <div class="mb-3"><label class="form-label" for="designation">Designation</label><input class="form-control" id="designation" name="designation" maxlength="120" value="<%= escapedDesignation %>" required></div>
                <div class="mb-3"><label class="form-label" for="nurseDepartment">Department</label><select class="form-select" id="nurseDepartment" name="departmentId"><option value="0" <%= selectedDepartment == null || "0".equals(selectedDepartment) ? "selected" : "" %>>Choose department (optional)</option><% if(departments != null) for(Map<String,Object> department:departments){ String departmentId=String.valueOf(department.get("department_id")); %><option value="<%= departmentId %>" <%= departmentId.equals(selectedDepartment) ? "selected" : "" %>><%= escapeHtml(String.valueOf(department.get("name"))) %></option><% } %><option value="other" <%= "other".equals(selectedDepartment) ? "selected" : "" %>>Other</option></select></div>
                <div class="mb-3" id="nurseNewDepartmentField" hidden><label class="form-label" for="nurseNewDepartmentName">Department name</label><input class="form-control" id="nurseNewDepartmentName" name="newDepartmentName" maxlength="100" autocomplete="organization-title" placeholder="Enter department name" value="<%= escapedDepartmentName %>" disabled></div>
                <div class="mb-3"><label class="form-label" for="shift">Preferred shift</label><input class="form-control" id="shift" name="shift" maxlength="40" value="<%= escapedShift %>" placeholder="Day / Evening / Night"></div>
            <% } %>
            <div class="mb-3">
                <label class="form-label" for="fullName">Full name</label>
                <input class="form-control" id="fullName" name="fullName" maxlength="120" value="<%= escapedFullName %>" required>
            </div>
            <div class="mb-3">
                <label class="form-label" for="email">Email</label>
                <input class="form-control" id="email" name="email" type="email" maxlength="160" value="<%= escapedEmail %>" required>
            </div>
            <div class="mb-3">
                <label class="form-label" for="phone">Phone</label>
                <input class="form-control" id="phone" name="phone" type="tel" value="<%= escapedPhone %>" <%= doctorRegistration || nurseRegistration ? "required inputmode=\"tel\" maxlength=\"24\" placeholder=\"Phone number (any country)\"" : "" %>>
                <% if (doctorRegistration) { %><div class="form-text">Enter any phone number using digits. Country code is optional.</div><% } else if (nurseRegistration) { %><div class="form-text">Use a local number or include any country code. Spaces, +, parentheses and hyphens are accepted.</div><% } %>
            </div>
            <% if (doctorRegistration) { %>
                <div class="mb-3">
                    <label class="form-label" for="departmentId">Department</label>
                    <select class="form-select" id="departmentId" name="departmentId"><option value="" <%= selectedDepartment == null || selectedDepartment.isBlank() ? "selected" : "" %>>Choose department (optional)</option><% if(departments != null) for(Map<String,Object> department:departments){ String departmentId = String.valueOf(department.get("department_id")); %><option value="<%= departmentId %>" <%= departmentId.equals(selectedDepartment) ? "selected" : "" %>><%= department.get("name") %></option><% } %><option value="other" <%= "other".equals(selectedDepartment) ? "selected" : "" %>>Other</option></select>
                </div>
                <div class="mb-3" id="newDepartmentField" hidden>
                    <label class="form-label" for="newDepartmentName">Department name</label>
                    <input class="form-control" id="newDepartmentName" name="newDepartmentName" maxlength="100" autocomplete="organization-title" placeholder="Enter department name" value="<%= escapedDepartmentName %>">
                </div>
                <div class="mb-3"><label class="form-label" for="specialization">Specialization</label><input class="form-control" id="specialization" name="specialization" maxlength="120" value="<%= escapedSpecialization %>" required></div>
                <div class="mb-3"><label class="form-label" for="qualification">Qualification</label><input class="form-control" id="qualification" name="qualification" maxlength="120" value="<%= escapedQualification %>"></div>
            <% } %>
            <div class="mb-3">
                <label class="form-label" for="password">Password</label>
                <input class="form-control" id="password" name="password" type="password" minlength="8" required>
                <div class="form-text"><%= doctorRegistration || nurseRegistration ? "Use 8+ characters with uppercase, lowercase, and a number." : "Use at least 8 characters." %></div>
            </div>
            <button class="btn btn-primary w-100 login-submit" type="submit"><span><%= doctorRegistration ? "Submit doctor registration" : nurseRegistration ? "Submit nursing staff registration" : "Create patient account" %></span><span class="submit-arrow" aria-hidden="true">→</span></button>
        </form>
        <% if(doctorRegistration || nurseRegistration){ %><p class="form-text mt-3 registration-approval">Your account will remain pending until a hospital administrator approves it. You will not be able to sign in before approval.</p><% } %>
        <p class="patient-signup-prompt registration-login-prompt">Already registered? <a href="${pageContext.request.contextPath}/login">Sign in</a></p>
        <div class="secure-note"><span aria-hidden="true">⌑</span> Your health information is protected and secure</div>
        </div>
        <div class="mobile-brand"><span class="brand-symbol">✚</span> Smart HMS <small>SMART HOSPITAL MANAGEMENT</small></div>
    </section>
</main>
<script src="${pageContext.request.contextPath}/assets/js/app.js?v=20261103-register-theme"></script>
<script>
    (function () {
        var doctorRegistration = document.getElementById("departmentId");
        var department = doctorRegistration || document.getElementById("nurseDepartment");
        var field = doctorRegistration ? document.getElementById("newDepartmentField") : document.getElementById("nurseNewDepartmentField");
        var name = doctorRegistration ? document.getElementById("newDepartmentName") : document.getElementById("nurseNewDepartmentName");
        if (!department || !field || !name) return;
        function syncDepartmentField() {
            var isOther = department.value === "other";
            field.hidden = !isOther;
            name.required = isOther;
            name.disabled = !isOther;
            if (!isOther) name.value = "";
        }
        department.addEventListener("change", syncDepartmentField);
        syncDepartmentField();
    }());
</script>
<script>
    (function () {
        var form = document.querySelector('[data-registration-form]');
        if (!form) return;
        form.addEventListener('submit', function () {
            var submit = form.querySelector('button[type="submit"]');
            if (submit && form.checkValidity()) { submit.disabled = true; submit.setAttribute('aria-busy', 'true'); }
        });
    }());
</script>
</body>
</html>

