<%@ page import="com.shms.model.User" %>
<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<% User currentUser = (User) session.getAttribute("currentUser"); %>
<!doctype html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Patient Dashboard | Smart HMS</title>
    <link href="${pageContext.request.contextPath}/assets/css/bootstrap-5.3.8.min.css" rel="stylesheet">
    <link href="${pageContext.request.contextPath}/assets/css/app.css" rel="stylesheet">
</head>
<body>
<div class="dashboard-layout">
    <aside class="sidebar">
        <h1 class="h5 brand-mark">Smart HMS</h1>
        <a class="active" href="${pageContext.request.contextPath}/patient/dashboard">Dashboard</a>
        <a href="#">Appointments</a>
        <a href="#">Medical Records</a>
        <a href="#">Reports</a>
        <a href="#">AI Assistant</a>
        <a href="#">Symptom Triage</a>
        <form method="post" action="${pageContext.request.contextPath}/logout"><%@ include file="/WEB-INF/views/shared/csrf-field.jspf" %><button class="btn btn-link text-start p-0 text-decoration-none" type="submit">Logout</button></form>
    </aside>
    <main class="content-area">
        <h2 class="h3">Welcome, <%= currentUser.getFullName() %></h2>
        <p class="text-muted">Your patient tools will appear here as each module is completed.</p>
        <section class="stat-grid">
            <div class="stat-card"><span>Upcoming appointments</span><strong>0</strong></div>
            <div class="stat-card"><span>Reports</span><strong>0</strong></div>
            <div class="stat-card"><span>Active admissions</span><strong>0</strong></div>
        </section>
    </main>
</div>
</body>
</html>
