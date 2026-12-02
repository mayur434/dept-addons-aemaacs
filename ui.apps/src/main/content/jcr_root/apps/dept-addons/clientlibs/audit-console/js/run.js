/*
 * The "Run audit" tab: up to four projects, their folders (filled in, editable, checked while typing, with suggestions)
 * and when. Every run makes the one full report. The server checks everything while it changes; the footer says exactly what
 * will happen, or lists what to fix, each item leading to its field. The button works only when the run may start.
 */
(function (window, document) {
    "use strict";

    var audit = window.DeptAudit;
    var el = audit.el, clear = audit.clear, show = audit.show, redraw = audit.redraw;

    var MANY_PROJECTS = 8;

    var choices = null, root = null;
    var state = { projects: [], when: "now", date: "", time: "" };
    var result = null, sent = "", failure = null, sequence = 0, timer = null, checking = false, starting = false, refusal = "";
    var touched = {};
    var ui = {};

    function project(name) { return choices.projects.filter(function (p) { return p.name === name; })[0]; }

    function when() { return state.when; }

    function parameters() {
        var out = audit.parameters();
        state.projects.forEach(function (p) { out.append("project", p); });
        ui.content.values().forEach(function (v) { out.append("contentRoot", v); });
        ui.fragments.values().forEach(function (v) { out.append("experienceFragmentRoot", v); });
        ui.leaveOut.values().forEach(function (v) { out.append("leaveOutFolder", v); });
        ui.sample.values().forEach(function (v) { out.append("sampleFolder", v); });
        if (state.when === "schedule") {
            out.append("when", "schedule");
            out.append("scheduledDate", state.date);
            out.append("scheduledTime", state.time);
        }
        return out;
    }

    // ------------------------------------------------------------- the sections

    function panel(key, title, tip, content, aside) {
        var id = audit.id(key);
        var head = el("div", { "class": "dept-audit-panel-head" }, [el("h2", { id: id }, title), tip ? audit.help(tip) : null, aside]);
        return el("section", { "class": "dept-audit-panel dept-audit-panel--" + key, "aria-labelledby": id }, [head, content]);
    }

    function message(node, text, tone) {
        clear(node);
        if (text) { audit.add(node, [audit.icon(tone === "hint" ? "infoCircle" : "alert", "XS"), el("span", {}, text)]); }
        node.className = "dept-audit-message dept-audit-message--" + (tone || "error");
        show(node, Boolean(text));
    }

    function buildProjects() {
        ui.count = el("span", { "class": "dept-audit-counter", role: "status" });
        ui.grid = el("div", { "class": "dept-audit-projects", role: "group", "aria-label": "Projects" });
        ui.noMatch = el("p", { "class": "dept-audit-hint", hidden: "hidden", role: "status" }, "No project matches your search.");
        ui.projectError = el("p", { hidden: "hidden", role: "alert" });
        ui.search = new window.Coral.Textfield();
        ui.search.setAttribute("type", "search");
        ui.search.setAttribute("aria-label", "Search projects");
        ui.search.setAttribute("placeholder", "Search " + choices.projects.length + " projects");
        ui.search.classList.add("dept-audit-search");
        show(ui.search, choices.projects.length > MANY_PROJECTS);
        ui.search.addEventListener("input", filterProjects);
        ui.search.addEventListener("keydown", function (e) { if (e.key === "Enter") { e.preventDefault(); } });
        choices.projects.forEach(function (p) {
            var box = audit.checkbox(p.name, false);
            box.classList.add("dept-audit-project");
            var many = p.components > choices.maxComponents;
            audit.add(box.label, [el("span", { "class": "dept-audit-project-name" }, p.name), el("span", { "class": "dept-audit-project-count" },
                many ? "Over " + audit.number(choices.maxComponents) + " components" : audit.count(p.components, "component", "components"))]);
            ui.grid.appendChild(box);
        });
        ui.grid.addEventListener("change", function (e) {
            var box = e.target.closest("coral-checkbox");
            if (box) { choose(box.value, box.checked); }
        });
        var content = choices.projects.length ? [ui.search, ui.grid, ui.noMatch, ui.projectError] : [audit.notice("warning", "No project can be listed",
            "You need read access to the code (/apps) of the projects you audit. Ask your AEM administrator."), ui.projectError];
        return panel("projects", "Projects", audit.TIPS.projects, content, ui.count);
    }

    function filterProjects() {
        var words = ui.search.value.trim().toLowerCase();
        var visible = 0;
        audit.all(ui.grid, "coral-checkbox").forEach(function (box) {
            var matches = !words || box.value.toLowerCase().indexOf(words) >= 0 || state.projects.indexOf(box.value) >= 0;
            show(box, matches);
            visible += matches ? 1 : 0;
        });
        show(ui.noMatch, visible === 0);
    }

    function choose(name, yes) {
        var at = state.projects.indexOf(name);
        var p = project(name);
        if (yes && at < 0 && state.projects.length < choices.maxProjects) {
            state.projects.push(name);
            if (p.contentFolder) { ui.content.include(p.contentFolder, name); }
            if (p.experienceFragmentFolder) { ui.fragments.include(p.experienceFragmentFolder, name); }
        } else if (!yes && at >= 0) {
            state.projects.splice(at, 1);
            ui.content.drop(name);
            ui.fragments.drop(name);
        }
        touched.projects = true;
        refusal = "";
        changed();
    }

    function countProjects() {
        var full = state.projects.length >= choices.maxProjects;
        audit.all(ui.grid, "coral-checkbox").forEach(function (box) {
            var chosen = state.projects.indexOf(box.value) >= 0;
            if (box.checked !== chosen) { box.checked = chosen; }
            box.disabled = full && !chosen;
        });
        ui.count.textContent = state.projects.length + " of " + choices.maxProjects + " selected" + (full ? " (maximum)" : "");
        ui.count.classList.toggle("is-full", full);
    }

    function buildFolders() {
        ui.content = audit.folderList({ field: "contentRoots", blueprint: "dept-audit-path-content", title: "Site folders", one: "Site folder",
            placeholder: "/content/…", tip: audit.TIPS.siteFolders, onChange: foldersChanged,
            onMove: function (path) { ui.fragments.include(path, null); foldersChanged(); } });
        ui.fragments = audit.folderList({ field: "experienceFragmentRoots", blueprint: "dept-audit-path-fragments", title: "Experience Fragment folders",
            one: "Experience Fragment folder", placeholder: "/content/experience-fragments/…", tip: audit.TIPS.fragmentFolders,
            onChange: foldersChanged, onMove: function (path) { ui.content.include(path, null); foldersChanged(); } });
        ui.leaveOut = audit.folderList({ field: "leaveOutFolders", blueprint: "dept-audit-path-content", title: "Folders to leave out",
            one: "Folder to leave out", placeholder: "/content/…", tip: audit.TIPS.leaveOut, onChange: foldersChanged, onMove: foldersChanged });
        ui.sample = audit.folderList({ field: "sampleFolders", blueprint: "dept-audit-path-content", title: "Folders of generated pages",
            one: "Folder of generated pages", placeholder: "/content/…", tip: audit.TIPS.sample, onChange: foldersChanged, onMove: foldersChanged });
        // for a large site: closed until it is needed
        ui.more = el("details", { "class": "dept-audit-more" }, [
            el("summary", {}, "Large site? Leave out folders, or read generated pages as a sample (optional)"),
            ui.leaveOut.node, ui.sample.node]);
        return panel("folders", "Folders", null, [ui.content.node, ui.fragments.node, ui.more]);
    }

    function foldersChanged() {
        touched.folders = true;
        refusal = "";
        changed();
    }

    // ------------------------------------------------------------- when

    function buildWhen() {
        ui.whenCards = el("div", { "class": "dept-audit-cards dept-audit-cards--when", role: "radiogroup", "aria-label": "When" });
        ui.whenCards.addEventListener("change", function (e) {
            var radio = e.target.closest("coral-radio");
            if (!radio) { return; }
            state.when = radio.value;
            refusal = "";
            if (state.when === "schedule" && !state.date && !state.time) { applySlot(result && result.nextSlot || choices.nextSlot); }
            changed();
        });

        ui.date = picker("date", "YYYY-MM-DD", "D MMM YYYY", "Date", audit.TIPS.date, function (v) { state.date = v; });
        ui.date.control.min = choices.schedule.today;
        ui.date.control.max = choices.schedule.lastDay;
        ui.time = picker("time", "HH:mm", "HH:mm", "Time (" + choices.schedule.zoneName + ")", audit.TIPS.time, function (v) { state.time = v; });
        ui.timeError = el("p", { hidden: "hidden", role: "alert" });
        ui.slot = el("div", { "class": "dept-audit-slot" });
        ui.schedule = el("div", { "class": "dept-audit-schedule", hidden: "hidden" }, [
            el("div", { "class": "dept-audit-datetime" }, [ui.date.node, ui.time.node]), ui.timeError, ui.slot]);
        return panel("when", "When", audit.TIPS.when, [ui.whenCards, ui.schedule]);
    }

    function picker(type, valueFormat, displayFormat, label, tip, set) {
        var id = audit.id(type);
        var control = new window.Coral.Datepicker();
        control.type = type;
        control.valueFormat = valueFormat;
        control.displayFormat = displayFormat;
        control.setAttribute("labelledby", id);
        var error = el("p", { hidden: "hidden", role: "alert", id: id + "-error" });
        control.addEventListener("change", function () {
            set(control.value || "");
            touched.when = true;
            refusal = "";
            changed();
        });
        window.Coral.commons.ready(control, function () {
            var input = control.querySelector("input:not([type=hidden])");
            if (input) { input.setAttribute("aria-label", label); input.setAttribute("aria-describedby", id + "-error"); }
        });
        return {
            control: control,
            error: function (text) {
                message(error, text, "error");
                control.invalid = Boolean(text);
            },
            node: el("div", { "class": "dept-audit-date" }, [
                el("div", { "class": "dept-audit-subhead" }, [el("span", { id: id, "class": "dept-audit-label" }, label), audit.help(tip)]),
                control, error])
        };
    }

    function applySlot(slot) {
        if (!slot) { return; }
        state.date = slot.date;
        state.time = slot.time;
        ui.date.control.value = slot.date;
        ui.time.control.value = slot.time;
    }

    function renderWhen() {
        var left = result && result.runsLeft !== undefined ? result.runsLeft : null;
        redraw(ui.whenCards, left + "|" + (result ? result.limit : ""), function (box) {
            var had = box.contains(document.activeElement);
            box.appendChild(audit.card({ name: "dept-audit-when", value: "now", title: "Now",
                text: left === null ? "Starts at once." : left === 0 ? "No run left in the current window." : "Starts at once. "
                    + audit.count(left, "run", "runs") + " left (limit " + result.limit + ")." }));
            box.appendChild(audit.card({ name: "dept-audit-when", value: "schedule", title: "Schedule once",
                text: "At a date and time, " + choices.schedule.allowed + "." }));
            if (had) { window.setTimeout(function () { var r = box.querySelector("coral-radio[checked] input"); if (r) { r.focus(); } }, 0); }
        });
        audit.all(ui.whenCards, "coral-radio").forEach(function (r) { if (r.checked !== (r.value === state.when)) { r.checked = r.value === state.when; } });
        show(ui.schedule, state.when === "schedule");
        var slot = result && result.nextSlot;
        var differs = slot && (slot.date !== state.date || slot.time !== state.time);
        redraw(ui.slot, JSON.stringify([slot, differs]), function (box) {
            if (!slot) { box.appendChild(el("p", { "class": "dept-audit-hint" }, "No free slot in the next 30 days.")); return; }
            if (!differs) { box.appendChild(el("p", { "class": "dept-audit-hint" }, "This is the next free slot.")); return; }
            var button = el("button", { type: "button", "class": "dept-audit-chip" }, [el("span", { "class": "dept-audit-chip-path" }, slot.label),
                el("span", { "class": "dept-audit-chip-why" }, "Use this time")]);
            button.addEventListener("click", function () {
                applySlot(slot);
                touched.when = true;
                changed();
            });
            audit.add(box, [el("span", { "class": "dept-audit-suggest-label" }, "Next free slot"), button]);
        });
    }

    // ------------------------------------------------------------- problems and the footer

    function target(issue) {
        var field = issue.field;
        if (field === "contentRoots") { return ui.content.target(issue.path); }
        if (field === "experienceFragmentRoots") { return ui.fragments.target(issue.path); }
        if (field === "leaveOutFolders") { ui.more.open = true; return ui.leaveOut.target(issue.path); }
        if (field === "sampleFolders") { ui.more.open = true; return ui.sample.target(issue.path); }
        if (field === "scheduledDate" || field === "scheduledFor") { return ui.date.node.querySelector("input:not([type=hidden])") || ui.date.node; }
        if (field === "scheduledTime") { return ui.time.node.querySelector("input:not([type=hidden])") || ui.time.node; }
        return ui.search.hasAttribute("hidden") ? ui.grid : ui.search;
    }

    /** Everything that keeps the run from starting, in the order of the page. */
    function problems() {
        var found = [];
        var issues = result && result.issues || [];
        var empty = function (list, field, what) {
            if (list.rows().some(function (r) { return !r.value(); })) {
                found.push({ field: field, path: "", message: "Complete or remove the empty " + what + "." });
            }
        };
        empty(ui.content, "contentRoots", "site folder");
        empty(ui.fragments, "experienceFragmentRoots", "fragment folder");
        empty(ui.leaveOut, "leaveOutFolders", "folder to leave out");
        empty(ui.sample, "sampleFolders", "folder of generated pages");
        issues.forEach(function (i) {
            // an empty row already says that a folder is missing
            var repeats = i.code === "required" && found.some(function (f) { return f.field === i.field; });
            if (!repeats) { found.push(i); }
        });
        var order = ["projects", "contentRoots", "experienceFragmentRoots", "leaveOutFolders", "sampleFolders", "scheduledDate", "scheduledTime", "scheduledFor"];
        return found.sort(function (a, b) { return order.indexOf(a.field) - order.indexOf(b.field); });
    }

    function sentence(problem) {
        return problem.path && problem.message.indexOf(problem.path) < 0 ? problem.path + ": " + problem.message : problem.message;
    }

    function showFieldProblems(found) {
        var of = function (fields) {
            var one = found.filter(function (p) { return fields.indexOf(p.field) >= 0 && !p.path; })[0];
            return one ? one.message : "";
        };
        message(ui.projectError, touched.projects ? of(["projects"]) : "", "error");
        var some = state.projects.length > 0;
        var general = function (field, list) {
            var one = found.filter(function (p) { return p.field === field && !p.path && !list.rows().some(function (r) { return !r.value(); }); })[0];
            return some && one ? one.message : "";
        };
        ui.content.error(general("contentRoots", ui.content));
        ui.fragments.error(general("experienceFragmentRoots", ui.fragments));
        ui.leaveOut.error(general("leaveOutFolders", ui.leaveOut));
        ui.sample.error(general("sampleFolders", ui.sample));
        var scheduling = when() === "schedule";
        ui.date.error(scheduling ? of(["scheduledDate"]) : "");
        ui.time.error(scheduling ? of(["scheduledTime"]) : "");
        message(ui.timeError, scheduling ? of(["scheduledFor"]) : "", "error");
    }

    function summaryParts() {
        var folders = ui.content.values().concat(ui.fragments.values());
        var parts = [{ label: state.projects.length === 1 ? "Project" : "Projects", text: audit.list(state.projects, 4) },
            { label: audit.count(folders.length, "folder", "folders"), text: audit.list(folders, 2), title: folders.join("\n") }];
        var left = ui.leaveOut.values(), sampled = ui.sample.values();
        if (left.length) { parts.push({ label: "Left out", text: audit.list(left, 2), title: left.join("\n") }); }
        if (sampled.length) { parts.push({ label: "Sampled", text: audit.list(sampled, 2), title: sampled.join("\n") }); }
        return parts;
    }

    function outcome() {
        if (when() === "schedule") {
            return "Starts " + audit.day(state.date + "T12:00:00Z") + " at " + state.time + " " + choices.schedule.zoneName
                + ". The run limit (" + result.limit + ") applies at that time.";
        }
        return "Starts now and uses 1 of " + audit.count(result.runsLeft, "run left", "runs left") + " (limit " + result.limit + ").";
    }

    /** One quiet line where a report of these projects and folders exists already. */
    function latestLine() {
        var latest = result.latestReport;
        if (!latest) { return null; }
        var link = el("button", { type: "button", "class": "dept-audit-fix" }, "Open the report from " + audit.when(latest.finishedAt));
        link.addEventListener("click", function () { audit.reports.open(latest.runId); });
        return el("p", { "class": "dept-audit-foot-latest" }, link);
    }

    function footerAction(code) {
        if (code === "busy" || code === "same" || code === "scheduled") {
            return audit.button({ label: "View reports", onClick: function () { audit.selectTab("dept-audit-tab-reports"); audit.reports.showList(); } });
        }
        if (code === "paused") {
            return audit.button({ label: "Resume audits", onClick: function (b) { audit.reports.resume(b); } });
        }
        var slot = result.nextSlot;
        if (code === "limit" && slot) {
            return audit.button({ label: "Schedule for " + slot.label, onClick: function () {
                state.when = "schedule";
                applySlot(slot);
                changed();
            } });
        }
        return null;
    }

    function footer(found) {
        var body = ui.footerBody, mode = when();
        var label = mode === "schedule" ? "Schedule audit" : "Run audit";
        ui.start.label.textContent = starting ? "Starting…" : label;
        var ready = false, signature, build;
        var blocked = result && result.blockedBy;
        var code = result && result.blockCode;
        if (failure) {
            signature = "failure" + failure;
            build = function () {
                body.appendChild(audit.notice("error", "The choices could not be checked", failure, audit.button({ label: "Try again", onClick: check })));
            };
        } else if (!state.projects.length && !touched.projects) {
            signature = "start";
            build = function () {
                body.appendChild(el("p", { "class": "dept-audit-foot-title" }, "Choose a project to start"));
                body.appendChild(el("p", { "class": "dept-audit-foot-text" }, "Folders are filled in for you."));
            };
        } else if (!result || checking) {
            signature = "checking";
            build = function () {
                var wait = new window.Coral.Wait();
                body.appendChild(el("p", { "class": "dept-audit-foot-title dept-audit-foot-checking" }, [wait, "Checking your choices…"]));
            };
        } else if (found.length) {
            signature = "problems" + JSON.stringify(found) + ui.expanded;
            build = function () {
                body.appendChild(el("p", { "class": "dept-audit-foot-title is-error" }, [audit.icon("alert", "S"),
                    el("span", {}, audit.count(found.length, "thing to fix", "things to fix"))]));
                var shown = ui.expanded ? found : found.slice(0, 2);
                var list = el("ul", { "class": "dept-audit-fixes" }, shown.map(function (p) {
                    var link = el("button", { type: "button", "class": "dept-audit-fix" }, sentence(p));
                    link.addEventListener("click", function () { audit.focus(target(p)); });
                    return el("li", {}, link);
                }));
                if (found.length > 2) {
                    var more = el("button", { type: "button", "class": "dept-audit-fix dept-audit-fix--more" },
                        ui.expanded ? "Show less" : "Show " + (found.length - 2) + " more");
                    more.addEventListener("click", function () { ui.expanded = !ui.expanded; render(); });
                    list.appendChild(el("li", {}, more));
                }
                body.appendChild(list);
            };
        } else if (blocked) {
            var next = result.nextAllowedAt && code === "limit" ? " The next run is allowed from " + audit.when(result.nextAllowedAt) + "." : "";
            // run ids mean nothing here: the list shows the run
            var words = code === "same" ? "A run for the same projects and folders is already queued or running. Its report will appear in Reports." : blocked;
            signature = "blocked" + words + next + code + JSON.stringify([result.nextSlot, result.latestReport]);
            build = function () {
                audit.add(body, [audit.notice("warning", mode === "schedule" ? "Cannot be scheduled" : "Cannot start yet", words + next, footerAction(code)),
                    latestLine()]);
            };
        } else {
            ready = result.canStart === true;
            var parts = summaryParts();
            var text = outcome();
            var scheduled = result.scheduledAlready && mode === "now"
                ? " An audit is scheduled for " + result.scheduledAlready + "; running now may use up the run it needs." : "";
            signature = "ready" + JSON.stringify([parts, result.latestReport]) + text + scheduled;
            build = function () {
                body.appendChild(el("p", { "class": "dept-audit-foot-title" }, [audit.icon("checkCircle", "S"), el("span", {}, "Ready: full report")]));
                body.appendChild(el("dl", { "class": "dept-audit-foot-facts" }, parts.map(function (p) {
                    return el("div", { title: p.title }, [el("dt", {}, p.label), el("dd", {}, p.text)]);
                })));
                audit.add(body, [el("p", { "class": "dept-audit-foot-text" }, text + scheduled + " You get an Inbox notification when it is finished."),
                    latestLine()]);
            };
        }
        if (refusal) { signature += "|" + refusal; }
        redraw(body, signature, function () {
            if (refusal) { body.appendChild(audit.notice("error", null, refusal)); }
            build();
        });
        ui.start.disabled = !ready || starting;
    }

    // ------------------------------------------------------------- drawing, checking and starting

    function render() {
        countProjects();
        var total = ui.content.rows().length + ui.fragments.rows().length;
        ui.content.canAdd(total < choices.maxFolders);
        ui.fragments.canAdd(total < choices.maxFolders);
        var skipped = ui.leaveOut.rows().length + ui.sample.rows().length;
        ui.leaveOut.canAdd(skipped < choices.maxFolders);
        ui.sample.canAdd(skipped < choices.maxFolders);
        var checks = result && result.folders || [], hints = result && result.missing || [];
        // an answer about other choices says nothing about these
        if (!checking) {
            ui.content.show(checks, hints, touched.folders && state.projects.length > 0);
            ui.fragments.show(checks, hints, touched.folders && state.projects.length > 0);
            ui.leaveOut.show(checks, [], touched.folders && state.projects.length > 0);
            ui.sample.show(checks, [], touched.folders && state.projects.length > 0);
        }
        renderWhen();
        var found = result ? problems() : [];
        if (!checking && result) { showFieldProblems(found); }
        footer(found);
    }

    function check() {
        window.clearTimeout(timer);
        var mine = ++sequence;
        var data = parameters();
        audit.post("validate", data).then(function (answer) {
            if (mine !== sequence || audit.refused(answer)) { return; }
            checking = false;
            if (answer.status !== 200 || !answer.body.issues) {
                failure = audit.problem(answer);
            } else {
                failure = null;
                result = answer.body;
                sent = data.toString();
            }
            render();
        }).catch(function () {
            if (mine !== sequence) { return; }
            checking = false;
            failure = audit.UNREACHABLE;
            render();
        });
    }

    function later(wait) {
        window.clearTimeout(timer);
        sequence += 1;
        timer = window.setTimeout(check, wait);
    }

    function changed() {
        if (parameters().toString() !== sent) {
            checking = true;
            failure = null;
            render();
            later(350);
        } else {
            checking = false;
            sequence += 1;
            window.clearTimeout(timer);
            render();
        }
    }

    function start() {
        var data = parameters();
        starting = true;
        refusal = "";
        render();
        var done = function (words) {
            starting = false;
            refusal = words;
            sent = "";
            changed();
        };
        audit.post("start", data).then(function (answer) {
            if (audit.refused(answer)) { return; }
            if (answer.status === 202) {
                starting = false;
                state.when = "now";
                sent = "";
                touched = {};
                audit.reports.started(answer.body.runId, answer.body.message);
                changed();
            } else {
                done(audit.problem(answer));
            }
        }).catch(function () { done("The server cannot be reached. The audit may not have started: look at Reports before you try again."); });
    }

    audit.run = {
        init: function (answer) {
            choices = answer;
            root = audit.byId("dept-audit-run");
            clear(root);
            ui.footerBody = el("div", { "class": "dept-audit-foot-body", id: "dept-audit-foot", "aria-live": "polite" });
            ui.start = audit.button({ label: "Run audit", variant: "cta", onClick: start });
            ui.start.id = "dept-audit-start";
            ui.start.setAttribute("aria-describedby", "dept-audit-foot");
            ui.start.removeAttribute("aria-label");
            ui.start.disabled = true;
            audit.add(root, [buildProjects(), buildFolders(), buildWhen(),
                el("div", { "class": "dept-audit-footer" }, el("div", { "class": "dept-audit-footer-inner" }, [ui.footerBody, ui.start]))]);
            changed();
        },
        /** Something outside this tab changed whether a run may start. */
        refresh: function () {
            if (!choices) { return; }
            sent = "";
            later(200);
        },
        /** Fills the form with the projects and folders of an earlier run. */
        load: function (run) {
            if (!choices) { return; }
            state.projects = (run.projects || []).filter(project).slice(0, choices.maxProjects);
            state.when = "now";
            ui.content.reset(run.contentRoots || []);
            var fragments = run.experienceFragmentRoots || [];
            ui.fragments.reset(fragments.length ? fragments : state.projects.map(function (p) { return project(p).experienceFragmentFolder; }).filter(Boolean));
            ui.leaveOut.reset(run.leaveOutFolders || []);
            ui.sample.reset(run.sampleFolders || []);
            ui.more.open = Boolean((run.leaveOutFolders || []).length || (run.sampleFolders || []).length);
            touched = { projects: true, folders: true };
            refusal = "";
            sent = "";
            changed();
            audit.selectTab("dept-audit-tab-run");
            audit.toTop();
        }
    };
}(window, document));
