(function () {
    const root = document.documentElement;
    const savedTheme = localStorage.getItem("shms-theme") || "light";
    root.setAttribute("data-theme", savedTheme);

    function updateClock() {
        const clock = document.querySelector("[data-clock]");
        if (!clock) {
            return;
        }
        const now = new Date();
        const date = now.toLocaleDateString("en-IN", {
            weekday: "short",
            day: "2-digit",
            month: "short",
            year: "numeric"
        });
        const time = now.toLocaleTimeString("en-IN", {
            hour: "2-digit",
            minute: "2-digit",
            second: "2-digit"
        });
        clock.textContent = date + " | " + time;
    }

    function bindThemeToggle() {
        const button = document.querySelector("[data-theme-toggle]");
        if (!button) {
            return;
        }
        button.textContent = savedTheme === "dark" ? "Light mode" : "Dark mode";
        button.setAttribute("aria-label", savedTheme === "dark" ? "Switch to light mode" : "Switch to dark mode");
        button.setAttribute("aria-pressed", String(savedTheme === "dark"));
        button.addEventListener("click", function () {
            const next = root.getAttribute("data-theme") === "dark" ? "light" : "dark";
            root.setAttribute("data-theme", next);
            localStorage.setItem("shms-theme", next);
            button.textContent = next === "dark" ? "Light mode" : "Dark mode";
            button.setAttribute("aria-label", next === "dark" ? "Switch to light mode" : "Switch to dark mode");
            button.setAttribute("aria-pressed", String(next === "dark"));
        });
    }

    function bindAdminNavigation() {
        const sidebar = document.querySelector("[data-sidebar-open]");
        if (!sidebar) return;
        const panel = document.getElementById(sidebar.getAttribute("aria-controls") || "admin-sidebar");
        const scrim = document.querySelector("[data-sidebar-close]");
        if (!panel || !scrim) return;
        const close = function () { panel.classList.remove("is-open"); scrim.classList.remove("is-visible"); sidebar.setAttribute("aria-expanded", "false"); };
        sidebar.addEventListener("click", function () { panel.classList.add("is-open"); scrim.classList.add("is-visible"); sidebar.setAttribute("aria-expanded", "true"); });
        scrim.addEventListener("click", close);
        document.addEventListener("keydown", function (event) { if (event.key === "Escape") close(); });
    }

    function bindTableSearchAndFilters() {
        const search = document.querySelector("[data-global-search]");
        const statusFilter = document.querySelector("[data-status-filter]");
        const tables = [...document.querySelectorAll("[data-search-table]")];
        const apply = function () {
            const query = search ? search.value.trim().toLocaleLowerCase() : "";
            const status = statusFilter ? statusFilter.value : "";
            tables.forEach(function (table) {
                const rows = [...table.querySelectorAll("tbody tr[data-filter-row]")];
                let visible = 0;
                rows.forEach(function (row) {
                    const matches = (!query || row.textContent.toLocaleLowerCase().includes(query)) && (!status || row.dataset.status === status);
                    row.hidden = !matches;
                    if (matches) visible++;
                });
                let empty = table.parentElement.querySelector(".search-empty");
                if (!empty && rows.length > 0) {
                    empty = document.createElement("p");
                    empty.className = "empty-state search-empty";
                    empty.textContent = "No matching records.";
                    table.parentElement.appendChild(empty);
                }
                if (empty && rows.length > 0) empty.hidden = visible > 0;
            });
        };
        if (search) search.addEventListener("input", apply);
        if (statusFilter) statusFilter.addEventListener("change", apply);
        document.addEventListener("keydown", function (event) {
            if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "k" && search) { event.preventDefault(); search.focus(); }
        });
    }

    function bindDepartmentDoctorFilters() {
        document.querySelectorAll("[data-department-filter]").forEach(function (departmentSelect) {
            const form = departmentSelect.closest("form");
            const doctorSelect = form && form.querySelector("[data-doctor-select]");
            if (!doctorSelect) return;

            const hint = form.querySelector("[data-doctor-filter-hint]");
            const applyFilter = function () {
                const department = departmentSelect.value.trim().toLocaleLowerCase();
                const showAll = department === "__all";
                let availableCount = 0;
                let onLeaveCount = 0;
                [...doctorSelect.options].forEach(function (option) {
                    if (!option.value) return;
                    const matches = showAll || (!!department && (option.dataset.department || "").trim().toLocaleLowerCase() === department);
                    option.hidden = !matches;
                    if (matches && option.dataset.onLeave === "true") onLeaveCount++;
                    else if (matches) availableCount++;
                });

                const selected = doctorSelect.selectedOptions[0];
                if (selected && selected.value && selected.hidden) doctorSelect.value = "";
                if (hint) {
                    hint.textContent = !department
                        ? "Choose a department to see doctors."
                        : availableCount === 0
                            ? (onLeaveCount > 0 ? "All doctors in this department are on leave. Choose another department." : "No doctors are listed for this department. Choose another department.")
                            : (showAll ? "Showing doctors from all departments." : availableCount + (availableCount === 1 ? " doctor available." : " doctors available.")) + (onLeaveCount > 0 ? " " + onLeaveCount + (onLeaveCount === 1 ? " doctor is" : " doctors are") + " marked ON LEAVE." : "");
                }
            };

            departmentSelect.addEventListener("change", applyFilter);
            applyFilter();
        });
    }

    function bindLoginForm() {
        const form = document.querySelector("[data-login-form]");
        if (!form) return;
        form.addEventListener("submit", function (event) {
            if (!form.checkValidity()) {
                event.preventDefault();
                form.classList.add("was-validated");
                const invalid = form.querySelector(":invalid");
                if (invalid) invalid.focus();
                return;
            }
            const button = form.querySelector(".login-submit");
            const label = form.querySelector("[data-submit-label]");
            if (button) { button.disabled = true; button.setAttribute("aria-busy", "true"); }
            if (label) label.textContent = "Signing in…";
        });
    }

    function bindPasswordToggle() {
        document.querySelectorAll("[data-password-toggle]").forEach(function (button) {
            const input = document.getElementById(button.getAttribute("data-target") || "password");
            if (!input) return;
            const fieldName = button.getAttribute("aria-label") || "password";
            button.addEventListener("click", function () {
                const reveal = input.type === "password";
                input.type = reveal ? "text" : "password";
                button.textContent = reveal ? "Hide" : "Show";
                button.setAttribute("aria-label", (reveal ? "Hide " : "Show ") + fieldName.replace(/^(Show|Hide) /, ""));
                button.setAttribute("aria-pressed", String(reveal));
            });
        });
    }

    function bindAttendanceReportMode() {
        const mode = document.getElementById("attendance-report-mode");
        if (!mode) return;
        const update = function () {
            const dayMode = mode.value === "DAY";
            const monthMode = mode.value === "MONTH";
            document.querySelectorAll("[data-attendance-day]").forEach(function (field) { field.hidden = !dayMode; });
            document.querySelectorAll("[data-attendance-month]").forEach(function (field) { field.hidden = !monthMode; });
            document.querySelectorAll("[data-attendance-range]").forEach(function (field) { field.hidden = dayMode || monthMode; });
        };
        mode.addEventListener("change", update);
        update();
    }

    function bindAppointmentSlots() {
        document.querySelectorAll("[data-slot-form]").forEach(function (form) {
            const doctor=form.querySelector("[data-doctor-select]"), date=form.querySelector("input[name='appointmentDate']"), time=form.querySelector("select[name='appointmentTime']");
            if(!doctor||!date||!time)return;
            let sequence=0;
            const refresh=async function(){
                const id=++sequence; time.replaceChildren(new Option("Loading available times…","")); time.disabled=true;
                if(!doctor.value||!date.value){time.replaceChildren(new Option("Select a doctor and date",""));return;}
                try{
                    const url=new URL(form.dataset.slotsUrl,location.href);url.searchParams.set("doctorId",doctor.value);url.searchParams.set("date",date.value);
                    const response=await fetch(url,{headers:{"Accept":"application/json"},credentials:"same-origin"}); if(!response.ok)throw new Error();
                    const slots=await response.json(); if(id!==sequence)return;
                    time.replaceChildren(new Option(slots.length?"Select an available time":"No available slots",""));
                    slots.forEach(function(slot){time.add(new Option(slot,slot));});
                }catch(e){if(id===sequence)time.replaceChildren(new Option("Times unavailable; try again",""));}
                finally{if(id===sequence)time.disabled=false;}
            };
            doctor.addEventListener("change",refresh);date.addEventListener("change",refresh);
        });
    }

    document.addEventListener("DOMContentLoaded", function () {
        document.body.classList.add("theme-ready");
        bindThemeToggle();
        bindPasswordToggle();
        bindLoginForm();
        bindAdminNavigation();
        bindTableSearchAndFilters();
        bindDepartmentDoctorFilters();
        bindAttendanceReportMode();
        bindAppointmentSlots();
        updateClock();
        setInterval(updateClock, 1000);
    });
}());
