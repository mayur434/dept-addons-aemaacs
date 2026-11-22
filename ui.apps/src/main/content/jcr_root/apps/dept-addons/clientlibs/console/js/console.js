/*
 * Component Library Setup console. Builds its form from plain DOM elements (the Granite shell page supplies the chrome and
 * the Coral styles) and talks to /apps/dept-addons/consoles/api: settings, projects and schedule preview (GET), save (POST).
 * Everything the server sends is inserted as text, never as markup.
 */
(function (window, document) {
    "use strict";

    var root, api, state = { settings: null, projects: [], server: { zone: "UTC", minRefreshMinutes: 60 }, canWrite: false, active: null };
    var fields = {};

    function el(tag, attrs, children) {
        var node = document.createElement(tag);
        Object.keys(attrs || {}).forEach(function (k) {
            if (k === "class") { node.className = attrs[k]; }
            else if (k === "text") { node.textContent = attrs[k]; }
            else { node.setAttribute(k, attrs[k]); }
        });
        (children || []).forEach(function (c) { if (c) { node.appendChild(c); } });
        return node;
    }

    function get(url) {
        return fetch(url, { credentials: "same-origin", headers: { "Accept": "application/json" } }).then(function (r) {
            return r.json().then(function (body) { return { status: r.status, body: body }; });
        });
    }

    function csrfToken() {
        return fetch("/libs/granite/csrf/token.json", { credentials: "same-origin" })
            .then(function (r) { return r.json(); })
            .then(function (j) { return j.token; });
    }

    function post(url, data) {
        return csrfToken().then(function (token) {
            return fetch(url, {
                method: "POST",
                credentials: "same-origin",
                headers: { "CSRF-Token": token, "Content-Type": "application/x-www-form-urlencoded", "Accept": "application/json" },
                body: new URLSearchParams(data).toString()
            });
        }).then(function (r) {
            return r.json().then(function (body) { return { status: r.status, body: body }; });
        });
    }

    // ------------------------------------------------------------------ form building

    function field(id, label, input, help) {
        return el("div", { "class": "dept-field" }, [
            el("label", { "class": "coral-Form-fieldlabel", "for": id, text: label }),
            input,
            help ? el("div", { "class": "dept-help", text: help }) : null,
            el("div", { "class": "dept-error", id: id + "-error", role: "alert" })
        ]);
    }

    function textInput(id, extra) {
        var attrs = { id: id, type: "text", "class": "coral-Form-field coral3-Textfield dept-input" };
        Object.keys(extra || {}).forEach(function (k) { attrs[k] = extra[k]; });
        fields[id] = el("input", attrs);
        return fields[id];
    }

    function numberInput(id, min, max) {
        fields[id] = el("input", { id: id, type: "number", min: String(min), max: String(max), "class": "coral-Form-field coral3-Textfield dept-input dept-input--short" });
        return fields[id];
    }

    function checkbox(id, text) {
        fields[id] = el("input", { id: id, type: "checkbox" });
        return el("label", { "class": "dept-check" }, [fields[id], el("span", { text: " " + text })]);
    }

    function section(title, intro, children) {
        return el("section", { "class": "dept-section" }, [el("h2", { text: title }), intro ? el("p", { "class": "dept-help", text: intro }) : null].concat(children));
    }

    function build() {
        fields.description = el("textarea", { id: "description", rows: "3", "class": "coral-Form-field coral3-Textarea dept-input" });
        fields.whereUsed = el("select", { id: "whereUsed", "class": "coral-Form-field dept-input" }, [
            el("option", { value: "PUBLISHED", text: "Published pages only (recommended)" }),
            el("option", { value: "ALL", text: "All pages on Author (lists unpublished page paths)" }),
            el("option", { value: "COUNTS_ONLY", text: "Counts only, no page list" })
        ]);
        fields.projects = el("div", { id: "dept-projects", "class": "dept-projects" });
        fields.preview = el("ul", { id: "dept-preview", "class": "dept-preview" });
        fields.status = el("div", { id: "dept-status", role: "status", "class": "dept-status" });
        fields.issues = el("ul", { id: "dept-issues", "class": "dept-issues" });
        fields.save = el("button", { id: "dept-save", type: "button", "class": "coral3-Button coral3-Button--primary", text: "Save" });

        root.appendChild(el("div", { "class": "dept-intro" }, [
            el("p", { text: "Set up the component library micro-site. The library page is created from the title and description below, and the data behind it is generated on Author on the schedule you choose." }),
            el("p", { id: "dept-readonly", "class": "dept-warning", hidden: "hidden", text: "You can view these settings but not change them. Ask an administrator in the dept-addons-administrators group." })
        ]));
        root.appendChild(section("Library page", "Created once in Sites. After that authors edit it like any other page.", [
            field("title", "Title", textInput("title", { maxlength: "120", required: "required" })),
            field("description", "Description", fields.description),
            field("pageParentPath", "Parent path", textInput("pageParentPath"), "Where the page is created. The default keeps it outside every client site."),
            field("pageName", "Page name", textInput("pageName"), "Lower-case letters, digits and hyphens.")
        ]));
        root.appendChild(section("Projects", "Projects found under /apps that contain components. The paths default from the project name; change them where a project is laid out differently. Several paths are separated by commas.", [fields.projects]));
        root.appendChild(section("Where used and limits", null, [
            field("whereUsed", "What \"where used\" shows", fields.whereUsed),
            field("pageCap", "Pages listed per component", numberInput("pageCap", 1, 5000)),
            field("maxRunMinutes", "Longest a refresh may run (minutes)", numberInput("maxRunMinutes", 1, 240)),
            field("excludedGroups", "Component groups to leave out", textInput("excludedGroups"), "Comma separated. .hidden is left out by default; removing it here is a deliberate choice.")
        ]));
        root.appendChild(section("Automatic refresh", null, [
            checkbox("scheduleEnabled", "Refresh automatically"),
            field("scheduleCron", "Schedule (cron expression)", textInput("scheduleCron", { spellcheck: "false" }), "Sling scheduled job, Quartz syntax, for example 0 0 2 * * ? for every night at 02:00. At most once an hour."),
            fields.preview
        ]));
        root.appendChild(section("Publishing", null, [
            checkbox("publishEnabled", "Publish the library page and its data"),
            el("p", { "class": "dept-warning", text: "When enabled, the library page and the component data are published to the Publish tier. Anyone who can reach that site can read them. Leave this off until the audience is agreed." })
        ]));
        fields.run = el("button", { id: "dept-run", type: "button", "class": "coral3-Button", text: "Run now" });
        fields.stop = el("button", { id: "dept-stop", type: "button", "class": "coral3-Button", text: "Stop", hidden: "hidden" });
        fields.runStatus = el("div", { id: "dept-run-status", role: "status", "class": "dept-status" });
        fields.runs = el("ul", { id: "dept-runs", "class": "dept-runs" });
        root.appendChild(section("Refresh", "A refresh scans the selected projects, writes the data and, when publishing is on, publishes it. It uses the saved settings, so save first. Only one refresh runs at a time.", [
            el("div", { "class": "dept-actions" }, [fields.run, fields.stop, fields.runStatus]),
            fields.runs
        ]));
        root.appendChild(el("div", { "class": "dept-actions" }, [fields.save, fields.status]));
        root.appendChild(fields.issues);
    }

    // --------------------------------------------------------------------- projects

    function splitList(text) {
        return (text || "").split(",").map(function (s) { return s.trim(); }).filter(function (s) { return s.length > 0; });
    }

    function rootsRow(label, id, paths, existence) {
        var input = el("input", { type: "text", id: id, value: paths.join(", "), "class": "coral-Form-field coral3-Textfield dept-input", "aria-label": label });
        var marks = el("span", { "class": "dept-marks" });
        (existence || []).forEach(function (e) {
            marks.appendChild(el("span", { "class": e.exists ? "dept-ok" : "dept-missing", title: e.path, text: e.exists ? " ✓" : " ✗ not found" }));
        });
        return el("td", {}, [input, marks]);
    }

    function renderProjects() {
        var table = el("table", { "class": "coral-Table dept-table" }, [
            el("thead", {}, [el("tr", {}, ["", "Project", "Pages (/content)", "Assets (/content/dam)", "Configuration (/conf)"].map(function (h) { return el("th", { text: h }); }))])
        ]);
        var body = el("tbody");
        state.projects.forEach(function (p, i) {
            var pick = el("input", { type: "checkbox", id: "p" + i + "-pick", "aria-label": "Use " + p.name });
            pick.checked = p.selected;
            pick.addEventListener("change", function () { p.selected = pick.checked; });
            var row = el("tr", {}, [
                el("td", {}, [pick]),
                el("td", {}, [el("strong", { text: p.name }), p.missingFromApps ? el("div", { "class": "dept-missing", text: "not found under /apps any more" }) : null]),
                rootsRow("Pages for " + p.name, "p" + i + "-content", p.contentRoots, p.exists && p.exists.contentRoots),
                rootsRow("Assets for " + p.name, "p" + i + "-dam", p.damRoots, p.exists && p.exists.damRoots),
                rootsRow("Configuration for " + p.name, "p" + i + "-conf", p.confRoots, p.exists && p.exists.confRoots)
            ]);
            body.appendChild(row);
        });
        table.appendChild(body);
        fields.projects.textContent = "";
        if (state.projects.length === 0) {
            fields.projects.appendChild(el("p", { "class": "dept-warning", text: "No project with components was found under /apps." }));
        } else {
            fields.projects.appendChild(table);
        }
    }

    function mergeProjects(saved, discovered) {
        var byName = {};
        saved.forEach(function (p) { byName[p.name] = p; });
        var out = discovered.map(function (d) {
            var s = byName[d.name];
            delete byName[d.name];
            return {
                name: d.name, selected: !!s,
                contentRoots: s ? s.contentRoots : d.defaults.contentRoots,
                damRoots: s ? s.damRoots : d.defaults.damRoots,
                confRoots: s ? s.confRoots : d.defaults.confRoots,
                exists: d.exists
            };
        });
        Object.keys(byName).forEach(function (name) {
            var s = byName[name];
            out.push({ name: name, selected: true, contentRoots: s.contentRoots, damRoots: s.damRoots, confRoots: s.confRoots, missingFromApps: true });
        });
        return out;
    }

    // ---------------------------------------------------------------------- values

    function fill(s) {
        fields.title.value = s.title;
        fields.description.value = s.description;
        fields.pageParentPath.value = s.pageParentPath;
        fields.pageName.value = s.pageName;
        fields.whereUsed.value = s.whereUsed;
        fields.pageCap.value = s.pageCap;
        fields.maxRunMinutes.value = s.maxRunMinutes;
        fields.excludedGroups.value = s.excludedGroups.join(", ");
        fields.scheduleEnabled.checked = s.schedule.enabled;
        fields.scheduleCron.value = s.schedule.cron;
        fields.publishEnabled.checked = s.publishEnabled;
    }

    function collect() {
        var projects = [];
        state.projects.forEach(function (p, i) {
            if (!p.selected) { return; }
            projects.push({
                name: p.name,
                contentRoots: splitList(document.getElementById("p" + i + "-content").value),
                damRoots: splitList(document.getElementById("p" + i + "-dam").value),
                confRoots: splitList(document.getElementById("p" + i + "-conf").value)
            });
        });
        return {
            version: state.settings.version,
            title: fields.title.value,
            description: fields.description.value,
            pageParentPath: fields.pageParentPath.value.trim(),
            pageName: fields.pageName.value.trim(),
            projects: projects,
            schedule: { enabled: fields.scheduleEnabled.checked, cron: fields.scheduleCron.value.trim() },
            publishEnabled: fields.publishEnabled.checked,
            excludedGroups: splitList(fields.excludedGroups.value),
            whereUsed: fields.whereUsed.value,
            pageCap: Number(fields.pageCap.value),
            maxRunMinutes: Number(fields.maxRunMinutes.value)
        };
    }

    // --------------------------------------------------------------------- feedback

    function showIssues(issues) {
        Array.prototype.forEach.call(root.querySelectorAll(".dept-error"), function (n) { n.textContent = ""; });
        fields.issues.textContent = "";
        (issues || []).forEach(function (i) {
            var target = document.getElementById(i.field + "-error");
            if (target) { target.textContent = i.message; }
            fields.issues.appendChild(el("li", { text: i.field + ": " + i.message }));
        });
    }

    function setStatus(text, isError) {
        fields.status.textContent = text;
        fields.status.className = "dept-status" + (isError ? " dept-status--error" : "");
    }

    var previewTimer = null;
    function previewSchedule() {
        window.clearTimeout(previewTimer);
        previewTimer = window.setTimeout(function () {
            fields.preview.textContent = "";
            var cron = fields.scheduleCron.value.trim();
            if (!cron) { return; }
            get(api + ".schedule.json?cron=" + encodeURIComponent(cron)).then(function (r) {
                var b = r.body;
                if (!b.valid) {
                    (b.errors || []).forEach(function (m) { fields.preview.appendChild(el("li", { "class": "dept-missing", text: m })); });
                    return;
                }
                fields.preview.appendChild(el("li", { "class": "dept-help", text: "Next runs (server time zone " + b.zone + "):" }));
                b.next.forEach(function (n) {
                    fields.preview.appendChild(el("li", { text: n.local.replace("T", " ") + "  (" + new Date(n.iso).toLocaleString() + " in your browser)" }));
                });
            });
        }, 300);
    }

    function save() {
        setStatus("Saving…", false);
        post(api + ".save.json", { payload: JSON.stringify(collect()) }).then(function (r) {
            var b = r.body;
            if (r.status === 200 && b.saved) {
                state.settings.version = b.version;
                showIssues([]);
                var notes = ["Saved (version " + b.version + ")."];
                if (fields.scheduleEnabled.checked) {
                    notes.push(b.scheduled ? "The refresh is scheduled." : "The schedule was not set: " + (b.scheduleErrors || []).join("; "));
                } else {
                    notes.push("No automatic refresh.");
                }
                if (b.publishQueued) { notes.push(fields.publishEnabled.checked ? "Publishing started." : "Unpublishing started."); }
                setStatus(notes.join(" "), !!(fields.scheduleEnabled.checked && !b.scheduled));
                refreshStatus();
            } else if (r.status === 422) {
                showIssues(b.issues);
                setStatus("Not saved: please fix the highlighted fields.", true);
            } else {
                setStatus(b.error || "Not saved.", true);
            }
        }).catch(function () { setStatus("Not saved: the server could not be reached.", true); });
    }

    // ---------------------------------------------------------------------- refresh

    var statusTimer = null;

    function stateText(r) {
        var map = { SUCCEEDED: "Done", KEPT_PREVIOUS: "Nothing changed", FAILED: "Failed", CANCELLED: "Stopped", ACTIVE: "Running" };
        return map[r.state] || r.state;
    }

    function renderRuns(runs) {
        fields.runs.textContent = "";
        (runs || []).forEach(function (r) {
            var head = el("div", {}, [
                el("strong", { text: stateText(r) }),
                el("span", { text: " \u2013 " + new Date(r.startedAt).toLocaleString() + (r.trigger ? " (" + r.trigger + (r.requestedBy ? ", " + r.requestedBy : "") + ")" : "") })
            ]);
            var li = el("li", { "class": "dept-run dept-run--" + String(r.state).toLowerCase() }, [head, el("div", { "class": "dept-help", text: r.message || "" })]);
            if (r.state === "SUCCEEDED") {
                li.appendChild(el("div", { "class": "dept-help", text: r.components + " components, " + r.pagesCounted + " pages counted" + (r.published ? ", published" : "") }));
            }
            (r.projects || []).forEach(function (p) {
                if (p.state !== "OK") {
                    li.appendChild(el("div", { "class": p.state === "FAILED" ? "dept-missing" : "dept-help", text: p.name + ": " + p.state.toLowerCase() + (p.message ? " \u2013 " + p.message : "") }));
                }
            });
            (r.warnings || []).forEach(function (w) { li.appendChild(el("div", { "class": "dept-help", text: w })); });
            fields.runs.appendChild(li);
        });
    }

    function refreshStatus() {
        window.clearTimeout(statusTimer);
        get(api + ".status.json").then(function (r) {
            var b = r.body;
            state.active = b.active || null;
            fields.stop.hidden = !state.active;
            fields.run.disabled = !!state.active || !state.canWrite;
            if (state.active) {
                fields.runStatus.textContent = state.active.state === "ACTIVE" ? "Refreshing\u2026" : "Waiting for its turn\u2026";
                statusTimer = window.setTimeout(refreshStatus, 3000);
            } else {
                fields.runStatus.textContent = b.scheduled ? "An automatic refresh is scheduled." : "";
            }
            renderRuns(b.runs);
        }).catch(function () { fields.runStatus.textContent = "The status could not be loaded."; });
    }

    function runNow() {
        fields.runStatus.textContent = "Starting\u2026";
        post(api + ".run.json", {}).then(function (r) {
            if (r.status === 200) {
                refreshStatus();
            } else {
                fields.runStatus.textContent = (r.body && (r.body.error || "Not started.")) || "Not started.";
            }
        }).catch(function () { fields.runStatus.textContent = "Not started: the server could not be reached."; });
    }

    function stopRun() {
        if (!state.active) { return; }
        post(api + ".stop.json", { jobId: state.active.jobId }).then(function () { refreshStatus(); });
    }

    // ------------------------------------------------------------------------ start

    function start() {
        root = document.getElementById("dept-setup-root");
        if (!root) { return; }
        api = root.getAttribute("data-api") || "/apps/dept-addons/consoles/api";
        build();
        Promise.all([get(api + ".settings.json"), get(api + ".projects.json")]).then(function (results) {
            var s = results[0].body, p = results[1].body;
            if (!s.settings) { setStatus(s.error || "The settings could not be loaded.", true); return; }
            state.settings = s.settings;
            state.server = s.server;
            state.canWrite = s.canWrite;
            state.projects = mergeProjects(s.settings.projects, p.projects || []);
            fill(s.settings);
            renderProjects();
            previewSchedule();
            if (!s.canWrite) {
                document.getElementById("dept-readonly").hidden = false;
                fields.save.disabled = true;
            }
            refreshStatus();
            if (s.settings.version === 0) {
                setStatus("Nothing has been saved yet. Select at least one project and save.", false);
            }
        }).catch(function () { setStatus("The console could not load its data.", true); });
        fields.scheduleCron.addEventListener("input", previewSchedule);
        fields.save.addEventListener("click", save);
        fields.run.addEventListener("click", runNow);
        fields.stop.addEventListener("click", stopRun);
    }

    if (document.readyState === "loading") { document.addEventListener("DOMContentLoaded", start); } else { start(); }
})(window, document);
