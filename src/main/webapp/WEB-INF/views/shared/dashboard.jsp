<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>Dashboard · SHMS</title><link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/bootstrap-5.3.8.min.css"><link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/app.css"></head>
<body><header class="topbar"><a class="brand" href="${pageContext.request.contextPath}/dashboard">SHMS</a><form method="post" action="${pageContext.request.contextPath}/logout"><input type="hidden" name="csrfToken" value="${csrfToken}"><button class="secondary" type="submit">Sign out</button></form></header>
<main class="dashboard"><p class="eyebrow"><c:out value="${sessionScope.userRole}"/></p><h1>Your dashboard</h1><p class="muted">Signed in as <c:out value="${sessionScope.userEmail}"/>.</p>
<section class="notice"><strong>Welcome to SHMS</strong><p>Use the services below. Clinical guidance is preliminary and does not replace a qualified healthcare professional.</p></section>
<c:if test="${sessionScope.userRole eq 'PATIENT'}"><section class="row g-3 mt-3"><div class="col-md-4"><a class="btn btn-outline-primary w-100" href="${pageContext.request.contextPath}/appointments">Appointments</a></div><div class="col-md-4"><a class="btn btn-outline-primary w-100" href="${pageContext.request.contextPath}/triage">Symptom check</a></div><div class="col-md-4"><a class="btn btn-outline-primary w-100" href="${pageContext.request.contextPath}/chatbot">Hospital help assistant</a></div></section></c:if>
</main></body></html>
