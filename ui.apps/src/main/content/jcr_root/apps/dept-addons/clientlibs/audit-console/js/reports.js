/*
 * The "Reports" tab: what is under way with its progress, the latest report as a card, the earlier reports in a short list,
 * and the runs that did not finish behind one closed section; download, results, stop or cancel, delete and run again. One
 * run's results take the place of the lists. Both refresh by themselves while something is under way. Only what changed is
 * drawn again, so the focus stays where it is.
 */
(function (window, document) {
    "use strict";

    var audit = window.DeptAudit;
    var el = audit.el, clear = audit.clear, show = audit.show;

    var root, listView, resultView, rowsBox, note, counter, pauseBox;
    var started = false, poll = null, runs = null, current = null, detail = null, technicalOpen = false, fresh = null, noteTimer = null;
    var unfinishedOpen = false, groups = null;
    /* the numbers shown on the latest report */
    var FIGURES = [["pages", "Pages"], ["components", "Components"], ["unusedComponents", "Unused components"], ["templates", "Templates"],
        ["fragments", "Experience Fragments"]];

    function say(tone, title, text) {
        window.clearTimeout(noteTimer);
        clear(note);
        if (title || text) { note.appendChild(audit.notice(tone, title, text)); }
        if (tone === "success") { noteTimer = window.setTimeout(function () { clear(note); }, 12000); }
    }

    /** Sends one action about a run (or about the pause) and shows its answer. */
    function act(action, data, button) {
        button.disabled = true;
        audit.post(action, audit.params(data)).then(function (result) {
            if (audit.refused(result)) { return; }
            if (result.status === 202) {
                say("success", null, result.body.message);
                if (action === "delete" && current === data.runId) { showList(); }
            } else {
                // such as a run that ended while the person was deciding
                say("warning", result.status === 409 ? "Nothing to do any more" : "That did not work", audit.problem(result));
                button.disabled = false;
            }
            load();
            if (audit.run) { window.setTimeout(audit.run.refresh, 1500); }
        }).catch(function () {
            button.disabled = false;
            say("error", "That did not work", audit.UNREACHABLE);
        });
    }

    // ------------------------------------------------------------- what can be done with a run

    function iconAction(action, icon, label, name, onClick) {
        var b = audit.button({ label: label, hideLabel: true, variant: "quiet", icon: icon, name: name, onClick: onClick });
        b.setAttribute("data-action", action);
        return audit.tipped(b, label, "top");
    }

    function textAction(action, label, name, onClick, variant) {
        var b = audit.button({ label: label, name: name, variant: variant || "secondary", onClick: onClick });
        b.setAttribute("data-action", action);
        return b;
    }

    /** @param where "list" (a row), "card" (the latest report) or "result" (above the results) */
    function actions(run, where) {
        var out = [];
        var named = "the report of " + audit.title(run) + " from " + audit.when(run.createdAt);
        if (run.deleteRequestedBy) {
            return [el("span", { "class": "dept-audit-sub" }, "Being deleted, asked for by " + run.deleteRequestedBy)];
        }
        var view = null;
        if (where !== "result") {
            var label = run.state === "SUCCEEDED" ? "View results" : "Details";
            view = textAction("view", label, label + ": " + named, function () { open(run.id); });
        }
        var download = null;
        if (run.files && run.files.length) {
            download = audit.download(run.files[0], where === "list" ? "secondary" : "cta");
            download.setAttribute("data-action", "download");
        }
        (where === "card" ? [download, view] : [view, download]).forEach(function (a) { if (a) { out.push(a); } });
        if (!audit.roles.admin) { return out; }
        if (!run.finishedAt) {
            var scheduled = run.state === "SCHEDULED";
            var stop = textAction("stop", scheduled ? "Cancel" : "Stop", (scheduled ? "Cancel the scheduled run of " : "Stop the run of ")
                + audit.title(run), function (b) {
                audit.confirm(scheduled ? "Cancel this scheduled run?" : "Stop this run?",
                    scheduled ? "It will not run." : "It stops at its next step and cannot be continued.", scheduled ? "Cancel run" : "Stop run",
                    function () { act("stop", { runId: run.id }, b); });
            });
            if (run.stopRequestedBy) { stop.disabled = true; }
            out.push(stop);
        } else {
            var again = function () { audit.run.load(run); };
            var remove = function (b) {
                audit.confirm("Delete this run?", "Its results, its report file and its Inbox notification are removed. This cannot be undone.",
                    "Delete", function () { act("delete", { runId: run.id }, b); });
            };
            if (where !== "result") {
                out.push(iconAction("again", "refresh", "Run again", "Run again with the projects and folders of " + named, again));
                out.push(iconAction("delete", "delete", "Delete", "Delete " + named, remove));
            } else {
                out.push(textAction("again", "Run again", "Run again with the same projects and folders", again));
                out.push(textAction("delete", "Delete", "Delete " + named, remove, "quiet"));
            }
        }
        return out;
    }

    // ------------------------------------------------------------- the lists

    function nameButton(run) {
        var button = el("button", { type: "button", "class": "dept-audit-link", "data-action": "title" }, audit.title(run));
        button.addEventListener("click", function () { open(run.id); });
        return button;
    }

    /** @param kind "active", "earlier" or "unfinished" */
    function row(run, kind) {
        var moment = run.state === "SCHEDULED" ? run.scheduledFor : run.finishedAt || run.createdAt;
        var words = null;
        if (kind === "unfinished") {
            words = el("div", { "class": "dept-audit-sub" + (run.state === "FAILED" ? " dept-audit-sub--error" : "") }, run.message || "Could not finish");
        }
        var cells = [];
        if (kind !== "earlier" || run.deleteRequestedBy) {
            cells.push(el("td", { "class": "dept-audit-col-state" }, audit.stateBadge(run)));
        } else {
            cells.push(el("td", { "class": "dept-audit-col-state" }, audit.icon("checkCircle", "S")));
            cells[0].appendChild(el("span", { "class": "dept-audit-sr" }, "Finished"));
        }
        cells.push(el("th", { scope: "row", "class": "dept-audit-col-name" }, [nameButton(run), words]));
        cells.push(el("td", { "class": "dept-audit-col-when" }, [
            el("div", {}, (run.state === "SCHEDULED" ? "Starts " : "") + audit.day(moment) + ", " + audit.clock(moment)),
            el("div", { "class": "dept-audit-sub" }, run.requestedBy ? "by " + run.requestedBy : "")]));
        if (kind === "active") {
            cells.push(el("td", { "class": "dept-audit-col-time" }, run.state === "SCHEDULED"
                ? el("span", { "class": "dept-audit-sub" }, "Not started yet") : audit.progress(run)));
        }
        cells.push(el("td", { "class": "dept-audit-col-actions" }, el("div", { "class": "dept-audit-actions" }, actions(run, "list"))));
        return el("tr", { "data-run": run.id, "class": run.id === fresh ? "is-new" : null }, cells);
    }

    function table(caption, list, kind) {
        var headings = ["Status", "Projects", kind === "active" ? "Started" : "When"].concat(kind === "active" ? ["Progress"] : [], ["Actions"]);
        return el("table", { "class": "dept-audit-runs" }, [el("caption", { "class": "dept-audit-sr" }, caption),
            el("thead", { "class": "dept-audit-sr" }, el("tr", {}, headings.map(function (h) { return el("th", { scope: "col" }, h); }))),
            el("tbody", {}, list.map(function (run) { return row(run, kind); }))]);
    }

    function card(run) {
        var counts = run.counts || {};
        var figures = FIGURES.filter(function (f) { return counts[f[0]] !== undefined; }).map(function (f) {
            return el("div", { "class": "dept-audit-tile" }, [el("dt", {}, f[1]), el("dd", {}, audit.number(counts[f[0]]))]);
        });
        var meta = ["Finished " + audit.when(run.finishedAt), run.requestedBy ? "by " + run.requestedBy : null,
            run.durationSeconds !== undefined ? "took " + audit.duration(run.durationSeconds).toLowerCase() : null].filter(Boolean);
        return el("article", { "class": "dept-audit-panel dept-audit-latest", "data-run": run.id }, [
            el("div", { "class": "dept-audit-latest-head" }, [
                el("div", { "class": "dept-audit-latest-name" }, [el("p", { "class": "dept-audit-latest-label" }, "Latest report"),
                    el("h3", {}, nameButton(run)), el("p", { "class": "dept-audit-sub" }, meta.join(" · "))]),
                el("div", { "class": "dept-audit-actions" }, actions(run, "card"))]),
            figures.length ? el("dl", { "class": "dept-audit-tiles dept-audit-tiles--small" }, figures) : null]);
    }

    function focusedAction(box) {
        var focused = document.activeElement;
        if (!focused || !box.contains(focused)) { return null; }
        var action = focused.closest("[data-action]");
        var item = focused.closest("[data-run]");
        return action ? { action: action.getAttribute("data-action"), run: item && item.getAttribute("data-run") } : null;
    }

    function refocus(box, was) {
        if (!was) { return; }
        var scope = was.run && box.querySelector("[data-run='" + was.run + "']") || box;
        var target = scope.querySelector("[data-action='" + was.action + "']") || scope.querySelector("[data-action]");
        if (target) { window.Coral.commons.ready(target, function () { target.focus(); }); }
    }

    /** Draws one group again only when it changed, and puts the focus back where it was. */
    function group(box, content, build) {
        var was = focusedAction(box);
        if (audit.redraw(box, JSON.stringify([content, fresh, audit.roles.admin]), build)) { refocus(box, was); }
        show(box, box.childNodes.length > 0);
    }

    function unfinished(box, list) {
        if (!list.length) { return; }
        var bodyId = "dept-audit-unfinished";
        var body = el("div", { id: bodyId }, table("Runs that did not finish, newest first", list, "unfinished"));
        var toggle = el("button", { type: "button", "class": "dept-audit-disclosure", "aria-expanded": String(unfinishedOpen), "aria-controls": bodyId,
            "data-action": "unfinished" }, [audit.icon(unfinishedOpen ? "chevronDown" : "chevronRight", "XS"),
            el("span", { "class": "dept-audit-disclosure-title" }, "Unfinished runs (" + list.length + ")")]);
        show(body, unfinishedOpen);
        toggle.addEventListener("click", function () {
            unfinishedOpen = !unfinishedOpen;
            show(body, unfinishedOpen);
            toggle.setAttribute("aria-expanded", String(unfinishedOpen));
            toggle.querySelector("coral-icon").icon = unfinishedOpen ? "chevronDown" : "chevronRight";
        });
        box.appendChild(el("div", { "class": "dept-audit-panel dept-audit-panel--flush dept-audit-unfinished" }, [toggle, body]));
    }

    function drawList() {
        if (!groups) {
            clear(rowsBox);
            groups = {};
            ["active", "latest", "earlier", "unfinished"].forEach(function (name) {
                groups[name] = rowsBox.appendChild(el("div", { "class": "dept-audit-group", hidden: "hidden" }));
            });
        }
        var open_ = runs.filter(function (r) { return !r.finishedAt; });
        var done = runs.filter(function (r) { return r.finishedAt && r.state === "SUCCEEDED"; })
            .sort(function (a, b) { return String(b.finishedAt).localeCompare(String(a.finishedAt)); });
        var failed = runs.filter(function (r) { return r.finishedAt && r.state !== "SUCCEEDED"; });
        var latest = done.filter(function (r) { return !r.deleteRequestedBy; })[0] || null;
        var earlier = done.filter(function (r) { return r !== latest; });
        counter.textContent = done.length ? audit.count(done.length, "report", "reports") + " kept" : "";
        group(groups.active, open_, function (box) {
            if (!open_.length) { return; }
            box.appendChild(el("h3", {}, "In progress"));
            box.appendChild(el("div", { "class": "dept-audit-panel dept-audit-panel--flush" }, table("Runs in progress", open_, "active")));
        });
        group(groups.latest, [latest, !done.length && !open_.length], function (box) {
            if (latest) { box.appendChild(card(latest)); return; }
            if (done.length || open_.length) { return; }
            var action = audit.roles.admin ? audit.button({ label: "Run an audit", variant: "cta", onClick: function () {
                audit.selectTab("dept-audit-tab-run");
            } }) : null;
            box.appendChild(el("div", { "class": "dept-audit-panel" }, audit.empty("viewList", "No report yet", audit.roles.admin
                ? "Choose projects and folders; the report appears here." : "Reports appear here when an audit administrator has run an audit.", action)));
        });
        group(groups.earlier, earlier, function (box) {
            if (!earlier.length) { return; }
            box.appendChild(el("h3", {}, "Earlier reports"));
            box.appendChild(el("div", { "class": "dept-audit-panel dept-audit-panel--flush" }, table("Earlier reports, newest first", earlier, "earlier")));
        });
        group(groups.unfinished, failed, function (box) { unfinished(box, failed); });
        var mine = failed.filter(function (r) { return r.id === fresh; })[0];
        if (mine) {
            fresh = null;
            say("warning", "The run did not finish", (mine.message || "Could not finish.") + " It is listed under Unfinished runs.");
        }
    }

    function renderPause(pause) {
        audit.redraw(pauseBox, JSON.stringify(pause || null), function (box) {
            if (!pause) { return; }
            var failures = el("ul", {}, (pause.failures || []).map(function (f) { return el("li", {}, audit.when(f.at) + ": " + f.message); }));
            box.appendChild(audit.notice("error", "Audits are paused after two failures in a row", [el("span", {}, "Fix the cause, then resume."), failures],
                audit.button({ label: "Resume audits", variant: "primary", onClick: function (b) { act("resume", {}, b); } })));
        });
    }

    // ------------------------------------------------------------- one run

    function drawResult(focusTitle) {
        var signature = JSON.stringify(detail) + audit.roles.admin;
        var action = focusedAction(resultView);
        var title = null;
        var drawn = audit.redraw(resultView, signature, function (box) {
            title = audit.results(box, detail, { actions: actions(detail, "result"), back: showList, technicalOpen: technicalOpen,
                onToggle: function (value) { technicalOpen = value; } });
        });
        if (focusTitle && title) { title.focus(); } else if (drawn) { refocus(resultView, action); }
    }

    function loadResult(focusTitle) {
        var id = current;
        audit.get("run", audit.params({ runId: id })).then(function (result) {
            if (id !== current || audit.refused(result)) { return; }
            if (result.status !== 200) {
                detail = null;
                resultView.deptSignature = null;
                clear(resultView);
                resultView.appendChild(audit.empty("alert", result.status === 404 ? "This report is no longer kept" : "The results could not be read",
                    audit.problem(result), audit.button({ label: "All reports", onClick: showList })));
                return;
            }
            detail = result.body;
            drawResult(focusTitle);
            if (!detail.finishedAt) { schedulePoll(detail.state === "SCHEDULED" ? 60000 : 4000); }
        }).catch(function () {
            if (id !== current) { return; }
            if (detail) { schedulePoll(15000); return; }
            resultView.deptSignature = null;
            clear(resultView);
            resultView.appendChild(audit.empty("alert", "The results could not be read", audit.UNREACHABLE,
                audit.button({ label: "Try again", onClick: function () { open(id); } })));
        });
    }

    function open(id) {
        current = id;
        detail = null;
        technicalOpen = false;
        show(listView, false);
        show(resultView, true);
        resultView.deptSignature = null;
        clear(resultView);
        resultView.appendChild(audit.loading("Reading the results…"));
        audit.selectTab("dept-audit-tab-reports");
        audit.remember("results=" + encodeURIComponent(id));
        audit.toTop();
        loadResult(true);
    }

    function showList() {
        var from = current;
        current = null;
        detail = null;
        show(resultView, false);
        show(listView, true);
        if (audit.isSelected("dept-audit-tab-reports")) { audit.remember("reports"); }
        if (from && runs) {
            var title = rowsBox.querySelector("[data-run='" + from + "'] [data-action='title']");
            if (title) { title.focus(); }
        }
        load();
    }

    // ------------------------------------------------------------- reading

    /** True while a run is about to change: queued, running or being cancelled. */
    function active(r) {
        return !r.finishedAt && (r.state !== "SCHEDULED" || Boolean(r.stopRequestedBy));
    }

    function schedulePoll(wait) {
        window.clearTimeout(poll);
        if (started) { poll = window.setTimeout(load, wait); }
    }

    function load() {
        window.clearTimeout(poll);
        audit.get("runs").then(function (result) {
            if (audit.refused(result)) { return; }
            if (result.status !== 200 || !result.body.runs) {
                fail(audit.problem(result));
                return;
            }
            var before = runs;
            runs = result.body.runs;
            audit.useZone(result.body.schedule);
            renderPause(result.body.pause);
            drawList();
            var busy = runs.some(active);
            var deleting = runs.some(function (r) { return r.deleteRequestedBy; });
            // a run that ended or was removed changes what may start next
            var was = before && (before.some(active) || before.some(function (r) { return r.deleteRequestedBy; }));
            if (was && !busy && !deleting && audit.run) { audit.run.refresh(); }
            if (busy) { schedulePoll(4000); }
            else if (deleting) { schedulePoll(20000); }
            else if (runs.some(function (r) { return r.state === "SCHEDULED"; })) { schedulePoll(60000); }
            if (current) { loadResult(false); }
        }).catch(function () {
            fail(audit.UNREACHABLE);
            schedulePoll(15000);
        });
    }

    function fail(words) {
        if (runs) { say("warning", "The list may be out of date", words); return; }
        groups = null;
        clear(rowsBox);
        rowsBox.appendChild(audit.empty("alert", "The reports could not be read", words, audit.button({ label: "Try again", onClick: load })));
    }

    audit.reports = {
        init: function () {
            root = audit.byId("dept-audit-reports");
            pauseBox = audit.byId("dept-audit-pause");
            clear(root);
            counter = el("span", { "class": "dept-audit-sub", role: "status" });
            note = el("div", { "class": "dept-audit-note", "aria-live": "polite" });
            groups = null;
            rowsBox = el("div", {}, audit.loading("Reading the reports…"));
            var refresh = audit.button({ label: "Refresh", variant: "quiet", icon: "refresh", name: "Refresh the list of reports", onClick: load });
            listView = el("div", {}, [el("div", { "class": "dept-audit-toolbar" }, [el("div", {}, [el("h2", {}, "Reports"), counter]), refresh]), rowsBox]);
            resultView = el("div", { "class": "dept-audit-result", hidden: "hidden" });
            audit.add(root, [note, listView, resultView]);
            started = true;
            load();
        },
        open: open,
        showList: showList,
        /** A run was just started from the other tab. */
        started: function (runId, message) {
            fresh = runId;
            showList();
            audit.selectTab("dept-audit-tab-reports");
            audit.remember("reports");
            audit.toTop();
            say("success", "Run accepted", message);
        },
        resume: function (button) { act("resume", {}, button); },
        reload: function () { if (started) { load(); } },
        stop: function () { started = false; window.clearTimeout(poll); }
    };
}(window, document));
