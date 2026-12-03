<%@ page import="com.shms.model.User" %>
<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<% User currentUser = (User) session.getAttribute("currentUser"); %>
<!doctype html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Admin Dashboard | Smart HMS</title>
    <link href="${pageContext.request.contextPath}/assets/css/bootstrap-5.3.8.min.css" rel="stylesheet">
    <link href="${pageContext.request.contextPath}/assets/css/app.css" rel="stylesheet">
</head>
<body>
<div class="dashboard-layout">
    <aside class="sidebar">
        <h1 class="h5 brand-mark">Smart HMS</h1>
        <a class="active" href="${pageContext.request.contextPath}/admin/dashboard">Dashboard</a>
        <a href="#">Patients</a>
        <a href="#">Doctors</a>
        <a href="#">Departments</a>
        <a href="#">Appointments</a>
        <a href="#">Bed Management</a>
        <form method="post" action="${pageContext.request.contextPath}/logout"><%@ include file="/WEB-INF/views/shared/csrf-field.jspf" %><button class="btn btn-link text-start p-0 text-decoration-none" type="submit">Logout</button></form>
    </aside>
    <main class="content-area">
        <h2 class="h3">Administrator Dashboard</h2>
        <p class="text-muted">Logged in as <%= currentUser.getFullName() %>. Live statistics will be populated from MySQL DAO queries.</p>
        <section class="stat-grid">
            <div class="stat-card"><span>Total patients</span><strong>0</strong></div>
            <div class="stat-card"><span>Total doctors</span><strong>0</strong></div>
            <div class="stat-card"><span>Free beds</span><strong>0</strong></div>
            <div class="stat-card"><span>Maintenance beds</span><strong>0</strong></div>
        </section>
    </main>
</div>
</body>
</html>
