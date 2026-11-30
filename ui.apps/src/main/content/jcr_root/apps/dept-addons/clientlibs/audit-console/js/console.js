/*
 * Component Audit console. The form is a standard Granite form in tabs (see the console page). This script:
 *   - asks the server which projects the person can read and offers them, at most as many as a run allows;
 *   - fills in each chosen project's folders and shows only the fields the chosen question needs;
 *   - checks the choices with the server while they change, shows each problem on its own field and keeps Run disabled,
 *     with the reason, until a run may start;
 *   - runs an audit now or schedules it once, in the hours this environment allows;
 *   - starts, stops, cancels and deletes runs and shows the stored ones, refreshing while one is waiting or running;
 *   - says when audits are paused after repeated failures, with the errors, and resumes them on request;
 *   - says so, with the steps to enable it, when the audit is switched off here.
 * Everything the server sends is inserted as text.
 */
(function (window, document) {
    "use strict";

    var API = "/apps/dept-addons/consoles/audit-api";
    var STATES = { SCHEDULED: "Scheduled", QUEUED: "Waiting to start", RUNNING: "Running", SUCCEEDED: "Finished", FAILED: "Failed", STOPPED: "Stopped", REJECTED: "Not started" };
    var STEPS = { prepare: "Checks", components: "Components", usage: "Where used", templates: "Templates", fragments: "Experience Fragments",
        analyse: "Analysis", report: "Reports", finalise: "Finishing" };
    var PAGES = { all: "All pages", live: "Live pages only", "not-live": "Pages that are not live" };
    var WRAPPERS = { focus: "dept-audit-focushelp", projects: "dept-audit-projects", contentRoots: "dept-audit-folders",
        experienceFragmentRoots: "dept-audit-xf", pageStatus: "dept-audit-status", scheduledFor: "dept-audit-schedule" };
    var ENABLE_STEPS = [
        "In Cloud Manager, open your program, then Environments, then this environment, then Configuration.",
        "Add the variable DEPT_ADDONS_AUDIT_ENABLED with the value true (type Variable, service Author).",
        "Save, and wait until Cloud Manager has finished updating the environment.",
        "Reload this page."
    ];

    var form, runButton, reasonEl, listEl, choices = null, touched = false, sequence = 0, timer = null, poll = null;
    var zone = "Asia/Kolkata", zoneName = "IST";

    function el(tag, attrs, text) {
        var node = document.createElement(tag);
        Object.keys(attrs || {}).forEach(function (k) { node.setAttribute(k, attrs[k]); });
        if (text !== undefined && text !== null) { node.textContent = text; }
        return node;
    }

    function byId(id) { return document.getElementById(id); }

    function clear(node) { while (node.firstChild) { node.removeChild(node.firstChild); } }

    function show(node, visible) {
        if (!node) { return; }
        if (visible) { node.removeAttribute("hidden"); } else { node.setAttribute("hidden", "hidden"); }
    }

    function read(response) {
        return response.text().then(function (text) {
            var body = null;
            try { body = JSON.parse(text); } catch (e) { body = null; }
            return { status: response.status, body: body };
        });
    }

    function get(view) {
        return fetch(API + "." + view + ".json", { credentials: "same-origin", headers: { "Accept": "application/json" } }).then(read);
    }

    function post(action, data) {
        return fetch("/libs/granite/csrf/token.json", { credentials: "same-origin" })
            .then(function (r) { return r.json(); })
            .then(function (j) {
                return fetch(API + "." + action + ".json", {
                    method: "POST",
                    credentials: "same-origin",
                    headers: { "CSRF-Token": j.token, "Content-Type": "application/x-www-form-urlencoded", "Accept": "application/json" },
                    body: data.toString()
                });
            })
            .then(read);
    }

    /** A moment in the time zone of this environment, so everybody reads the same time. */
    function when(iso) {
        if (!iso) { return ""; }
        var d = new Date(iso);
        if (isNaN(d.getTime())) { return iso; }
        var options = { day: "numeric", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit", hourCycle: "h23" };
        try {
            options.timeZone = zone;
            return d.toLocaleString("en-GB", options) + " " + zoneName;
        } catch (e) {
            delete options.timeZone;
            return d.toLocaleString("en-GB", options);
        }
    }

    function useZone(schedule) {
        if (schedule) { zone = schedule.zone; zoneName = schedule.zoneName; }
    }

    function scheduling() { return new FormData(form).get("when") === "schedule"; }

    /** A message instead of the console: no permission, switched off, or the server cannot be reached. */
    function replaceConsole(title, text, steps) {
        var box = byId("dept-audit-message");
        clear(box);
        var panel = el("div", { "class": "dept-audit-off", role: "status" });
        panel.appendChild(el("h2", {}, title));
        if (text) { panel.appendChild(el("p", {}, text)); }
        if (steps) {
            var list = el("ol");
            steps.forEach(function (s) { list.appendChild(el("li", {}, s)); });
            panel.appendChild(list);
        }
        box.appendChild(panel);
        show(form, false);
        show(byId("dept-audit-preview"), false);
        window.clearTimeout(poll);
    }

    function refused(result) {
        if (result.status === 403 || result.status === 404) {
            replaceConsole("You cannot use Component Audit",
                "You need to be in the dept-addons-audit-admins group. Ask your AEM administrator.");
            return true;
        }
        if (!result.body) {
            replaceConsole("Component Audit cannot be reached", "Reload the page. If it stays like this, ask your AEM administrator.");
            return true;
        }
        if (result.body.enabled === false) {
            replaceConsole("Component Audit is not available on this environment",
                "It is switched off here. An administrator can switch it on:", ENABLE_STEPS);
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------- the choices

    function focusId() {
        var value = new FormData(form).get("focus");
        return value ? String(value) : "component-usage";
    }

    function focusOf(id) {
        return choices.focuses.filter(function (f) { return f.id === id; })[0] || choices.focuses[0];
    }

    function renderProjects() {
        var box = byId("dept-audit-projects");
        clear(box);
        box.appendChild(el("span", { "class": "dept-audit-label", id: "dept-audit-projects-label" }, "Projects"));
        if (!choices.projects.length) {
            box.appendChild(el("p", { "class": "dept-warning" },
                "No project can be listed. You need read access to the code of the projects you audit; ask your AEM administrator."));
            return;
        }
        var grid = el("div", { "class": "dept-audit-choices", role: "group", "aria-labelledby": "dept-audit-projects-label" });
        choices.projects.forEach(function (p) {
            var box2 = new window.Coral.Checkbox();
            box2.name = "project";
            box2.value = p.name;
            box2.label.textContent = p.name;
            grid.appendChild(box2);
        });
        box.appendChild(grid);
        box.appendChild(el("p", { "class": "dept-help", id: "dept-audit-count" }));
        countProjects();
    }

    function projectBoxes() {
        return Array.prototype.slice.call(byId("dept-audit-projects").querySelectorAll("coral-checkbox"));
    }

    /** At most so many projects: the others cannot be ticked once the limit is reached. */
    function countProjects() {
        var boxes = projectBoxes();
        var chosen = boxes.filter(function (b) { return b.checked; }).length;
        boxes.forEach(function (b) { b.disabled = !b.checked && chosen >= choices.maxProjects; });
        var help = byId("dept-audit-count");
        if (help) {
            help.textContent = chosen + " of " + choices.maxProjects + " selected. One run covers at most " + choices.maxProjects
                + " projects. Pick several to see where one project's components are used on another's sites.";
        }
    }

    function folderItems(multifield) {
        return Array.prototype.slice.call(multifield.querySelectorAll("coral-multifield-item"));
    }

    function pathOf(item) { return item.querySelector("foundation-autocomplete"); }

    /** Adds a folder to a multifield and remembers that the console added it for this project. */
    function addFolder(multifield, project, path) {
        var add = multifield.querySelector("[coral-multifield-add]");
        if (!add) { return; }
        var before = folderItems(multifield);
        add.click();
        window.Coral.commons.nextFrame(function () {
            var item = folderItems(multifield).filter(function (i) { return before.indexOf(i) < 0; })[0];
            if (!item) { return; }
            item.setAttribute("data-dept-project", project);
            window.Coral.commons.ready(item, function () {
                var field = pathOf(item);
                if (field) { field.value = path; }
                scheduleCheck();
            });
        });
    }

    function syncFolders(multifield, project, path, chosen) {
        var mine = folderItems(multifield).filter(function (i) { return i.getAttribute("data-dept-project") === project; });
        if (chosen && !mine.length && path) {
            var present = folderItems(multifield).some(function (i) { var f = pathOf(i); return f && f.value === path; });
            if (!present) { addFolder(multifield, project, path); }
        } else if (!chosen) {
            mine.forEach(function (i) { i.remove(); });
        }
    }

    function projectChanged(box) {
        var project = choices.projects.filter(function (p) { return p.name === box.value; })[0];
        if (!project) { return; }
        syncFolders(byId("dept-audit-content"), project.name, project.contentFolder, box.checked);
        syncFolders(byId("dept-audit-xfroots"), project.name, project.experienceFragmentFolder, box.checked);
        countProjects();
        showMissing("dept-audit-folders", "contentFolder", "No site folder was found for: ",
            ". Add it above if its pages live under another name; otherwise its pages are not read.");
        showMissing("dept-audit-xf", "experienceFragmentFolder", "No Experience Fragment folder was found for: ",
            ". Add it above if it lives under another name.");
    }

    /** Names the chosen projects whose folder could not be filled in, so that nothing is left out without being told. */
    function showMissing(blockId, key, before, after) {
        var block = byId(blockId);
        var note = block.querySelector(".dept-audit-missing");
        var chosen = projectBoxes().filter(function (b) { return b.checked; }).map(function (b) { return b.value; });
        var names = choices.projects.filter(function (p) { return chosen.indexOf(p.name) >= 0 && !p[key]; }).map(function (p) { return p.name; });
        if (!note) {
            note = el("p", { "class": "dept-warning dept-audit-missing", role: "status" });
            block.appendChild(note);
        }
        note.textContent = names.length ? before + names.join(", ") + after : "";
        show(note, names.length > 0);
    }

    function includesFragments() {
        var focus = focusId();
        return focus === "experience-fragments"
            || (focus === "complete" && new FormData(form).get("includeExperienceFragments") === "true");
    }

    /** Only the fields the chosen question needs are shown, and only those are sent. */
    function showFields() {
        var focus = focusOf(focusId());
        var help = byId("dept-audit-focushelp");
        var text = help.querySelector(".dept-help");
        if (!text) { text = el("p", { "class": "dept-help" }); help.insertBefore(text, help.firstChild); }
        text.textContent = focus.description;
        show(byId("dept-audit-folders"), focus.readsContent);
        show(byId("dept-audit-status"), focus.readsContent);
        show(byId("dept-audit-include"), focus.id === "complete");
        show(byId("dept-audit-xf"), includesFragments());
        show(byId("dept-audit-schedule"), scheduling());
        runButton.label.textContent = scheduling() ? "Schedule audit" : "Run audit now";
    }

    /** Says in which hours, and in which time zone, a scheduled audit may start here. */
    function showHours() {
        var block = byId("dept-audit-schedule");
        var note = block.querySelector(".dept-audit-zone");
        if (!note) {
            note = el("p", { "class": "dept-help dept-audit-zone" });
            block.insertBefore(note, block.firstChild);
        }
        note.textContent = "On this environment a scheduled audit can start " + choices.schedule.allowed + ". Date and time are in "
            + choices.schedule.zoneName + " (" + choices.schedule.zone + "). Scheduling is only about keeping load off the instance when it is busy.";
    }

    function parameters() {
        var fd = new FormData(form);
        var out = new URLSearchParams();
        var focus = focusOf(focusId());
        out.append("focus", focus.id);
        projectBoxes().forEach(function (b) { if (b.checked) { out.append("project", b.value); } });
        var add = function (name) {
            fd.getAll(name).map(String).map(function (v) { return v.trim(); }).filter(Boolean)
                .forEach(function (v) { out.append(name, v); });
        };
        if (focus.readsContent) {
            add("contentRoot");
            out.append("pageStatus", String(fd.get("pageStatus") || "all"));
        }
        if (focus.id === "complete" && includesFragments()) { out.append("includeExperienceFragments", "true"); }
        if (includesFragments()) { add("experienceFragmentRoot"); }
        if (scheduling()) {
            out.append("when", "schedule");
            out.append("scheduledDate", String(fd.get("scheduledDate") || ""));
            out.append("scheduledTime", String(fd.get("scheduledTime") || ""));
        }
        return out;
    }

    // ------------------------------------------------------------- checking and running

    function setReason(text, blocked) {
        reasonEl.textContent = text;
        reasonEl.className = "dept-audit-reason" + (blocked ? " dept-audit-reason--blocked" : "");
    }

    function showIssues(issues) {
        Array.prototype.slice.call(form.querySelectorAll(".dept-field-error")).forEach(function (n) { n.remove(); });
        if (!touched) { return; }
        var seen = {};
        issues.forEach(function (issue) {
            var wrapper = byId(WRAPPERS[issue.field] || "dept-audit-projects");
            if (!wrapper || seen[issue.field + issue.message]) { return; }
            seen[issue.field + issue.message] = true;
            wrapper.appendChild(el("div", { "class": "dept-field-error", role: "alert" }, issue.message));
        });
    }

    function applyCheck(body) {
        showIssues(body.issues || []);
        runButton.disabled = !body.canStart;
        if (body.blockedBy) {
            setReason(body.blockedBy + (body.nextAllowedAt ? " The next run is allowed from " + when(body.nextAllowedAt) + "." : ""), true);
        } else if (!body.valid) {
            setReason(body.issues[0].message, false);
        } else if (scheduling()) {
            setReason("Ready to schedule. The run limit (" + body.limit + ") is checked again when it starts.", false);
        } else {
            setReason("Ready. " + body.runsLeft + (body.runsLeft === 1 ? " run is" : " runs are") + " left of this environment's limit ("
                + body.limit + ")." + (body.scheduledAlready ? " An audit is scheduled for " + body.scheduledAlready
                + "; running now may use up the limit it needs." : ""), false);
        }
    }

    function check() {
        var mine = ++sequence;
        post("validate", parameters()).then(function (result) {
            if (mine !== sequence || refused(result)) { return; }
            if (result.status !== 200) {
                runButton.disabled = true;
                setReason(result.body.message || "The choices could not be checked.", true);
                return;
            }
            applyCheck(result.body);
        }).catch(function () {
            if (mine === sequence) { runButton.disabled = true; setReason("The server cannot be reached.", true); }
        });
    }

    function scheduleCheck() {
        window.clearTimeout(timer);
        timer = window.setTimeout(check, 400);
    }

    function start() {
        runButton.disabled = true;
        setReason("Starting…", false);
        post("start", parameters()).then(function (result) {
            if (refused(result)) { return; }
            setReason(result.body.message || "", result.status !== 202);
            if (result.status === 202) {
                listEl.removeAttribute("data-signature");
                var tabs = byId("dept-audit-tabs");
                var tab = tabs.querySelectorAll("coral-tablist > coral-tab")[1];
                if (tab) { tab.selected = true; }
                loadRuns();
            } else {
                touched = true;
                check();
            }
        }).catch(function () { setReason("The server cannot be reached. The audit may not have started; look at Reports.", true); });
    }

    // ------------------------------------------------------------- the stored runs

    function line(parent, label, value) {
        if (value) { parent.appendChild(el("p", {}, label + ": " + value)); }
    }

    /** The headline numbers of the result, in words. Empty until the run has analysed its components. */
    function foundText(counts) {
        if (!counts || counts.components === undefined) { return ""; }
        var number = function (n, one, many) { return n + " " + (n === 1 ? one : many); };
        var kinds = [["custom", "custom"], ["proxied", "unchanged proxies"], ["proxied-customized", "changed proxies"], ["ootb", "overlays"]]
            .filter(function (k) { return counts[k[0]]; })
            .map(function (k) { return counts[k[0]] + " " + k[1]; });
        var text = number(counts.components, "component", "components") + (kinds.length ? " (" + kinds.join(", ") + ")" : "");
        if (counts.exactDuplicates !== undefined) {
            text += "; " + number(counts.exactDuplicates, "exact duplicate pair", "exact duplicate pairs") +
                ", " + number(counts.nearDuplicates, "near duplicate pair", "near duplicate pairs") +
                "; " + number(counts.sharedNames, "component name", "component names") + " used by more than one project";
        }
        return text;
    }

    function stepList(run) {
        var done = (run.steps || []).map(function (s) { return s.split("@")[0]; });
        var list = el("ul", { "class": "dept-audit-steps", "aria-label": "Steps" });
        (run.plan || []).forEach(function (step) {
            var current = run.state === "RUNNING" && run.stage === step;
            var item = el("li", {}, STEPS[step] || step);
            if (done.indexOf(step) >= 0) { item.className = "is-done"; item.setAttribute("title", "Done"); }
            else if (current) { item.className = "is-current"; item.setAttribute("title", "In progress"); }
            list.appendChild(item);
        });
        return list;
    }

    /** Sends one action about a run (or about the pause) and shows its answer. */
    function act(action, data, button) {
        button.disabled = true;
        post(action, new URLSearchParams(data)).then(function (result) {
            if (refused(result)) { return; }
            if (result.status !== 202) { setReason(result.body.message || "That did not work.", true); }
            listEl.removeAttribute("data-signature");
            loadRuns();
            window.setTimeout(check, 1500);
        }).catch(function () { button.disabled = false; setReason("The server cannot be reached.", true); });
    }

    function button(label, variant, name, onClick) {
        var b = new window.Coral.Button();
        b.variant = variant;
        b.label.textContent = label;
        b.setAttribute("type", "button");
        b.setAttribute("aria-label", name);
        b.addEventListener("click", function () { onClick(b); });
        return b;
    }

    /** AEM's own confirmation dialog. */
    function confirmThen(title, message, confirmLabel, onConfirm) {
        var ui = window.jQuery && window.jQuery(window).adaptTo("foundation-ui");
        if (!ui) {
            if (window.confirm(message)) { onConfirm(); }
            return;
        }
        ui.prompt(title, message, "warning", [
            { text: "Keep it" },
            { text: confirmLabel, warning: true, handler: onConfirm }
        ]);
    }

    function renderPause(pause) {
        var box = byId("dept-audit-pause");
        var signature = JSON.stringify(pause || null);
        if (box.getAttribute("data-signature") === signature) { return; }
        box.setAttribute("data-signature", signature);
        clear(box);
        if (!pause) { return; }
        var panel = el("div", { "class": "dept-audit-paused", role: "alert" });
        panel.appendChild(el("h3", {}, "Audits are paused"));
        panel.appendChild(el("p", {}, "Two audits in a row failed (paused " + when(pause.since) + "). No audit can start until you resume. Fix the cause first."));
        var list = el("ul");
        pause.failures.forEach(function (f) { list.appendChild(el("li", {}, when(f.at) + ", run " + f.runId + ": " + f.message)); });
        panel.appendChild(list);
        panel.appendChild(button("Resume audits", "primary", "Resume audits", function (b) { act("resume", {}, b); }));
        box.appendChild(panel);
    }

    function renderRun(run) {
        var item = el("li", { "class": "dept-run dept-audit-run dept-run--" + run.state.toLowerCase() });
        item.appendChild(el("h3", {}, (STATES[run.state] || run.state) + " · " + (run.focus || "Audit") + " · " + when(run.createdAt)));
        line(item, "Projects", (run.projects || []).join(", "));
        line(item, "Site folders", (run.contentRoots || []).join(", "));
        line(item, "Experience Fragment folders", (run.experienceFragmentRoots || []).join(", "));
        if (run.contentRoots && run.contentRoots.length) { line(item, "Pages", PAGES[run.pageStatus]); }
        line(item, "Scheduled for", when(run.scheduledFor));
        line(item, "Started by", run.requestedBy);
        line(item, "Finished", when(run.finishedAt));
        line(item, "Result", run.message);
        line(item, "Found", foundText(run.counts));
        line(item, "Stop requested by", run.finishedAt ? "" : run.stopRequestedBy);
        line(item, "Notifications", run.notificationProblem || (run.notifications ? run.notifications + " sent to the Inbox" : ""));
        item.appendChild(stepList(run));
        line(item, "Run", run.id);
        var actions = el("div", { "class": "dept-audit-run-actions" });
        if (run.deleteRequestedBy) {
            actions.appendChild(el("p", {}, "Being removed, asked for by " + run.deleteRequestedBy + "."));
        } else if (!run.finishedAt && !run.stopRequestedBy) {
            var scheduled = run.state === "SCHEDULED";
            actions.appendChild(button(scheduled ? "Cancel schedule" : "Stop", "secondary",
                (scheduled ? "Cancel scheduled run " : "Stop run ") + run.id, function (b) { act("stop", { runId: run.id }, b); }));
        } else if (run.finishedAt) {
            actions.appendChild(button("Delete", "quiet", "Delete run " + run.id, function (b) {
                confirmThen("Delete this audit?", "The record of this audit and its Inbox notifications are removed. This cannot be undone.",
                    "Delete", function () { act("delete", { runId: run.id }, b); });
            }));
        }
        item.appendChild(actions);
        return item;
    }

    /** True while something is about to change: queued, running, being cancelled or being removed. */
    function waiting(r) {
        return Boolean(r.deleteRequestedBy) || (!r.finishedAt && (r.state !== "SCHEDULED" || Boolean(r.stopRequestedBy)));
    }

    function loadRuns() {
        window.clearTimeout(poll);
        get("runs").then(function (result) {
            if (refused(result)) { return; }
            if (result.status !== 200) {
                clear(listEl);
                listEl.appendChild(el("p", { "class": "dept-warning" }, result.body.message || "The runs could not be read."));
                return;
            }
            var runs = result.body.runs || [];
            useZone(result.body.schedule);
            renderPause(result.body.pause);
            var signature = JSON.stringify(runs);
            if (listEl.getAttribute("data-signature") !== signature) {
                var wasBusy = listEl.getAttribute("data-busy") === "true";
                var busy = runs.some(waiting);
                listEl.setAttribute("data-signature", signature);
                listEl.setAttribute("data-busy", String(busy));
                clear(listEl);
                if (!runs.length) {
                    listEl.appendChild(el("p", { "class": "dept-help" }, "No audit has run yet."));
                } else {
                    var list = el("ul", { "class": "dept-runs" });
                    runs.forEach(function (r) { list.appendChild(renderRun(r)); });
                    listEl.appendChild(list);
                }
                // a run that ended changes what may start next
                if (wasBusy && !busy) { check(); }
            }
            if (runs.some(waiting)) { poll = window.setTimeout(loadRuns, 4000); }
            // a scheduled run changes by itself later: look now and then
            else if (runs.some(function (r) { return r.state === "SCHEDULED"; })) { poll = window.setTimeout(loadRuns, 60000); }
        }).catch(function () { poll = window.setTimeout(loadRuns, 15000); });
    }

    // ------------------------------------------------------------- start up

    function init() {
        form = byId("dept-audit-form");
        if (!form || form.getAttribute("data-dept-ready")) { return; }
        form.setAttribute("data-dept-ready", "true");
        runButton = byId("dept-audit-start");
        listEl = byId("dept-audit-runs");
        reasonEl = el("p", { "class": "dept-audit-reason", id: "dept-audit-reason", role: "status", "aria-live": "polite" });
        byId("dept-audit-bar").appendChild(reasonEl);
        runButton.setAttribute("aria-describedby", "dept-audit-reason");
        form.addEventListener("submit", function (e) { e.preventDefault(); });

        get("projects").then(function (result) {
            if (refused(result)) { return; }
            if (result.status !== 200) {
                replaceConsole("Component Audit cannot be shown", result.body.message);
                return;
            }
            choices = result.body;
            useZone(choices.schedule);
            renderProjects();
            show(form, true);
            show(byId("dept-audit-preview"), true);
            showHours();
            showFields();

            var changed = function (event) {
                touched = true;
                var box = event.target.closest ? event.target.closest("coral-checkbox") : null;
                if (box && box.name === "project") { projectChanged(box); }
                showFields();
                scheduleCheck();
            };
            form.addEventListener("change", changed);
            // Granite's path fields announce a new value through jQuery, and removing a folder through the collection
            if (window.jQuery) { window.jQuery(form).on("foundation-field-change", function () { touched = true; scheduleCheck(); }); }
            form.addEventListener("coral-collection:remove", scheduleCheck);
            form.addEventListener("input", scheduleCheck);
            runButton.addEventListener("click", function (e) { e.preventDefault(); start(); });
            check();
            loadRuns();
        }).catch(function () {
            replaceConsole("Component Audit cannot be reached", "Reload the page. If it stays like this, ask your AEM administrator.");
        });
    }

    function whenReady() { window.Coral.commons.ready(document.body, init); }

    if (window.jQuery) { window.jQuery(document).on("foundation-contentloaded", whenReady); }
    if (document.readyState !== "loading") { window.setTimeout(whenReady, 0); } else { document.addEventListener("DOMContentLoaded", whenReady); }
}(window, document));
