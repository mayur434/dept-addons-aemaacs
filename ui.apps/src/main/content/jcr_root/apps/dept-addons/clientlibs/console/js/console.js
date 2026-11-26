/*
 * Component Library Setup console. The form itself is a standard Granite form (see the console page): Granite renders the
 * fields, fills them from the saved settings (the form's dataPath) and reads the repository for the project list and the path pickers. This script does
 * four small things: turns the form into one JSON request to /apps/dept-addons/consoles/api, previews the refresh
 * schedule, runs and stops a refresh, and shows the last runs. Everything the server sends is inserted as text.
 */
(function (window, document) {
    "use strict";

    var API = "/apps/dept-addons/consoles/api";
    var form, statusEl, issuesEl, previewEl, refreshEl, saveButton, runButton, stopButton, runStatusEl, runsEl;
    var state = { canWrite: false, active: null };

    function el(tag, attrs, text) {
        var node = document.createElement(tag);
        Object.keys(attrs || {}).forEach(function (k) { node.setAttribute(k, attrs[k]); });
        if (text !== undefined) { node.textContent = text; }
        return node;
    }

    /** A Coral button (the platform's own look); a plain button when Coral is not there. */
    function button(id, label, variant) {
        if (window.Coral && window.Coral.Button) {
            var b = new window.Coral.Button();
            b.id = id;
            b.variant = variant;
            b.label.textContent = label;
            return b;
        }
        return el("button", { type: "button", id: id }, label);
    }

    function get(url) {
        return fetch(url, { credentials: "same-origin", headers: { "Accept": "application/json" } }).then(function (r) {
            return r.json().then(function (body) { return { status: r.status, body: body }; });
        });
    }

    function post(url, data) {
        return fetch("/libs/granite/csrf/token.json", { credentials: "same-origin" })
            .then(function (r) { return r.json(); })
            .then(function (j) {
                return fetch(url, {
                    method: "POST",
                    credentials: "same-origin",
                    headers: { "CSRF-Token": j.token, "Content-Type": "application/x-www-form-urlencoded", "Accept": "application/json" },
                    body: new URLSearchParams(data).toString()
                });
            })
            .then(function (r) { return r.json().then(function (body) { return { status: r.status, body: body }; }); });
    }

    function field(name) {
        return form.querySelector('[name="' + name + '"]');
    }

    // ------------------------------------------------------------- form to settings

    function notBlank(v) { return String(v).trim().length > 0; }

    /** The form as the settings JSON. FormData is the browser's own serialisation, so it holds exactly what Granite would post. */
    function collect() {
        var fd = new FormData(form);
        var one = function (n) { return fd.has(n) ? String(fd.get(n)) : ""; };
        var projects = [], byId = {};
        fd.forEach(function (value, key) {
            // Granite names a composite field ./projects/<item>/<field name>, and the field name here starts with ./ itself
            var m = /^\.\/projects\/([^\/]+)\/(?:\.\/)?(name|contentRoots|damRoots|confRoots)$/.exec(key);
            if (!m) { return; }
            if (!byId[m[1]]) {
                byId[m[1]] = { name: "", contentRoots: [], damRoots: [], confRoots: [] };
                projects.push(byId[m[1]]);
            }
            if (m[2] === "name") { byId[m[1]].name = String(value); }
            else if (notBlank(value)) { byId[m[1]][m[2]].push(String(value)); }
        });
        return {
            version: Number(one("./version")) || 0,
            title: one("./title"),
            description: one("./description"),
            pageParentPath: one("./pageParentPath").trim(),
            pageName: one("./pageName").trim(),
            projects: projects.filter(function (p) { return notBlank(p.name); }),
            schedule: { enabled: one("./scheduleEnabled") === "true", cron: one("./scheduleCron").trim() },
            publishEnabled: one("./publishEnabled") === "true",
            excludedGroups: fd.getAll("./excludedGroups").map(String).filter(notBlank),
            hideHelpers: one("./hideHelpers") === "true",
            hiddenComponents: fd.getAll("./hiddenComponents").map(String).map(function (v) { return v.trim(); }).filter(notBlank),
            hiddenSuperTypes: fd.getAll("./hiddenSuperTypes").map(String).map(function (v) { return v.trim(); }).filter(notBlank),
            detailSections: fd.getAll("./detailSections").map(String),
            whereUsed: one("./whereUsed") || "PUBLISHED",
            pageCap: Number(one("./pageCap")),
            maxRunMinutes: Number(one("./maxRunMinutes"))
        };
    }

    /** Ticks the boxes from the saved settings, so they are right whatever Granite did with a stored value or a list of values. */
    function showSavedChoices(settings) {
        if (!settings) { return; }
        var helpers = field("./hideHelpers");
        if (helpers) { helpers.checked = settings.hideHelpers !== false; }
        var sections = settings.detailSections || ["business", "authors", "tech"];
        form.querySelectorAll('[name="./detailSections"]').forEach(function (box) { box.checked = sections.indexOf(box.value) >= 0; });
    }

    // -------------------------------------------------------------------- feedback

    function setStatus(text, isError) {
        statusEl.textContent = text;
        statusEl.className = "dept-status" + (isError ? " dept-status--error" : "");
    }

    function showIssues(issues) {
        issuesEl.textContent = "";
        var list = el("ul", { "class": "dept-issues" });
        (issues || []).forEach(function (i) { list.appendChild(el("li", {}, i.field + ": " + i.message)); });
        issuesEl.appendChild(list);
    }

    function save() {
        setStatus("Saving…", false);
        post(API + ".save.json", { payload: JSON.stringify(collect()) }).then(function (r) {
            var b = r.body;
            if (r.status === 200 && b.saved) {
                var cronOn = collect().schedule.enabled;
                var notes = ["Saved (version " + b.version + ")."];
                notes.push(cronOn ? (b.scheduled ? "The refresh is scheduled." : "The schedule was not set: " + (b.scheduleErrors || []).join("; ")) : "No automatic refresh.");
                if (b.publishQueued) { notes.push("The change of publishing is being applied."); }
                var versionField = field("./version");
                if (versionField) { versionField.value = b.version; }
                showIssues([]);
                setStatus(notes.join(" "), cronOn && !b.scheduled);
                refreshStatus();
            } else if (r.status === 422) {
                showIssues(b.issues);
                setStatus("Not saved: please fix the problems listed below.", true);
            } else {
                setStatus(b.error || "Not saved.", true);
            }
        }).catch(function () { setStatus("Not saved: the server could not be reached.", true); });
    }

    // -------------------------------------------------------------- schedule preview

    var previewTimer = null;
    function previewSchedule() {
        window.clearTimeout(previewTimer);
        previewTimer = window.setTimeout(function () {
            previewEl.textContent = "";
            var cronField = field("./scheduleCron");
            var cron = cronField ? cronField.value.trim() : "";
            if (!cron) { return; }
            get(API + ".schedule.json?cron=" + encodeURIComponent(cron)).then(function (r) {
                var b = r.body, list = el("ul", { "class": "dept-preview" });
                if (!b.valid) {
                    (b.errors || []).forEach(function (m) { list.appendChild(el("li", { "class": "dept-missing" }, m)); });
                } else {
                    list.appendChild(el("li", { "class": "dept-help" }, "Next runs (server time zone " + b.zone + "):"));
                    b.next.forEach(function (n) {
                        list.appendChild(el("li", {}, n.local.replace("T", " ") + "  (" + new Date(n.iso).toLocaleString() + " in your browser)"));
                    });
                }
                previewEl.appendChild(list);
            });
        }, 300);
    }

    // ------------------------------------------------------------------- refresh

    var statusTimer = null;

    function stateText(r) {
        var map = { SUCCEEDED: "Done", KEPT_PREVIOUS: "Nothing changed", FAILED: "Failed", CANCELLED: "Stopped", ACTIVE: "Running" };
        return map[r.state] || r.state;
    }

    function renderRuns(runs) {
        runsEl.textContent = "";
        var list = el("ul", { "class": "dept-runs" });
        (runs || []).forEach(function (r) {
            var li = el("li", { "class": "dept-run dept-run--" + String(r.state).toLowerCase() });
            var head = el("div");
            head.appendChild(el("strong", {}, stateText(r)));
            head.appendChild(el("span", {}, " – " + new Date(r.startedAt).toLocaleString() + (r.trigger ? " (" + r.trigger + (r.requestedBy ? ", " + r.requestedBy : "") + ")" : "")));
            li.appendChild(head);
            li.appendChild(el("div", { "class": "dept-help" }, r.message || ""));
            if (r.state === "SUCCEEDED") {
                li.appendChild(el("div", { "class": "dept-help" }, r.published ? "Queued for publishing" : "Not published"));
            }
            (r.projects || []).forEach(function (p) {
                if (p.state !== "OK") {
                    li.appendChild(el("div", { "class": p.state === "FAILED" ? "dept-missing" : "dept-help" }, p.name + ": " + p.state.toLowerCase() + (p.message ? " – " + p.message : "")));
                }
            });
            (r.warnings || []).forEach(function (w) { li.appendChild(el("div", { "class": "dept-help" }, w)); });
            list.appendChild(li);
        });
        runsEl.appendChild(list);
    }

    function refreshStatus() {
        window.clearTimeout(statusTimer);
        get(API + ".status.json").then(function (r) {
            var b = r.body;
            state.active = b.active || null;
            stopButton.hidden = !state.active;
            runButton.disabled = !!state.active || !state.canWrite;
            if (state.active) {
                runStatusEl.textContent = state.active.state === "ACTIVE" ? "Refreshing…" : "Waiting for its turn…";
                statusTimer = window.setTimeout(refreshStatus, 3000);
            } else {
                runStatusEl.textContent = b.scheduled ? "An automatic refresh is scheduled." : "";
            }
            renderRuns(b.runs);
        }).catch(function () { runStatusEl.textContent = "The status could not be loaded."; });
    }

    function runNow() {
        runStatusEl.textContent = "Starting…";
        post(API + ".run.json", {}).then(function (r) {
            if (r.status === 200) { refreshStatus(); }
            else { runStatusEl.textContent = (r.body && r.body.error) || "Not started."; }
        }).catch(function () { runStatusEl.textContent = "Not started: the server could not be reached."; });
    }

    function stopRun() {
        if (state.active) { post(API + ".stop.json", { jobId: state.active.jobId }).then(refreshStatus); }
    }

    function buildRefreshSection() {
        runButton = button("dept-run", "Run now", "primary");
        stopButton = button("dept-stop", "Stop", "secondary");
        stopButton.hidden = true;
        runStatusEl = el("span", { id: "dept-run-status", role: "status", "class": "dept-status" });
        runsEl = el("div", { id: "dept-runs" });
        refreshEl.appendChild(el("h2", {}, "Refresh"));
        refreshEl.appendChild(el("p", { "class": "dept-help" }, "A refresh scans the selected projects, writes the data and, when publishing is on, publishes it. It uses the saved settings, so save first. Only one refresh runs at a time."));
        var actions = el("div", { "class": "dept-actions" });
        [runButton, stopButton, runStatusEl].forEach(function (n) { actions.appendChild(n); });
        refreshEl.appendChild(actions);
        refreshEl.appendChild(runsEl);
        runButton.addEventListener("click", runNow);
        stopButton.addEventListener("click", stopRun);
    }

    // --------------------------------------------------------------------- start

    function start() {
        form = document.getElementById("dept-setup-form");
        if (!form) { return; }
        statusEl = document.getElementById("dept-status");
        issuesEl = document.getElementById("dept-issues");
        previewEl = document.getElementById("dept-preview");
        refreshEl = document.getElementById("dept-refresh");
        saveButton = document.getElementById("dept-save");
        buildRefreshSection();
        form.addEventListener("submit", function (e) { e.preventDefault(); e.stopPropagation(); }, true);
        saveButton.addEventListener("click", save);
        var cron = field("./scheduleCron");
        if (cron) { cron.addEventListener("input", previewSchedule); }
        get(API + ".settings.json").then(function (r) {
            var b = r.body;
            state.canWrite = !!b.canWrite;
            showSavedChoices(b.settings);
            if (!state.canWrite) {
                document.getElementById("dept-readonly").hidden = false;
                saveButton.disabled = true;
            }
            showIssues(b.settings && b.settings.version === 0 ? [] : b.issues);
            if (b.settings && b.settings.version === 0) {
                setStatus("Nothing has been saved yet. Add at least one project and save.", false);
            }
            previewSchedule();
            refreshStatus();
        }).catch(function () { setStatus("The console could not load its state.", true); });
    }

    if (document.readyState === "loading") { document.addEventListener("DOMContentLoaded", start); } else { start(); }
})(window, document);
