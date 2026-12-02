/*
 * The results of one run, read from what it stored: health scores, what needs attention and what to do about it, the key
 * numbers, the sites, and everything technical behind one control.
 */
(function (window, document) {
    "use strict";

    var audit = window.DeptAudit;
    var el = audit.el, clear = audit.clear;

    var STEPS = { prepare: "Checks", components: "Components", usage: "Where used", templates: "Templates", fragments: "Experience Fragments",
        derive: "Earlier results", analyse: "Analysis", report: "Report", finalise: "Finishing" };
    var STEP_STATES = { done: "Done", current: "In progress", failed: "Failed here", stopped: "Stopped here", refused: "Not started",
        pending: "Waiting", "not-run": "Not run" };
    /* the key numbers, in the order shown; the rest is among the technical details */
    var KEY = ["pages", "livePages", "components", "usedComponents", "unusedComponents", "custom", "templates", "unusedTemplates", "fragments",
        "unusedFragments", "identicalComponents", "nearComponents", "unresolvedTypes"];
    var COUNTS = { components: "Components", custom: "Custom components", proxied: "Unchanged proxies", "proxied-customized": "Changed proxies",
        ootb: "Overlays", identicalComponents: "Components with an identical copy", nearComponents: "Components with a near-identical copy",
        exactDuplicates: "Identical pairs", nearDuplicates: "Other pairs of copies", sharedNames: "Names used by several projects",
        pages: "Pages", livePages: "Live pages", notLivePages: "Pages not live", usedComponents: "Components used", indirectComponents: "Used through others",
        unusedComponents: "Unused components", unresolvedTypes: "Missing components in content", legacyTypes: "Old AEM building blocks in content",
        templates: "Templates", unusedTemplates: "Unused templates", draftTemplates: "Draft templates", disabledTemplates: "Disabled templates",
        unresolvedTemplates: "Missing templates", pagesWithoutTemplate: "Pages without a template", fragments: "Experience Fragments",
        unusedFragments: "Unused fragments" };
    var EFFORT = { S: "Small", M: "Medium", L: "Large" };
    var TRENDS = { better: "Better", worse: "Worse", same: "Same", up: "Up", down: "Down" };

    function words(id) { return String(id).charAt(0).toUpperCase() + String(id).slice(1).replace(/[-_.]/g, " "); }

    /* a step this version has no name for is never shown by its internal id */
    /** What a report is called: its projects. */
    audit.title = function (run) { return audit.list(run.projects || [], 4) || "Report"; };

    audit.stepName = function (id) { return STEPS[id] || "Could not finish"; };

    /** How far a running run is: the share of its steps that are done, and what it does now. */
    audit.progress = function (run) {
        var steps = run.steps || [];
        var done = steps.filter(function (s) { return s.state === "done"; }).length;
        var current = steps.filter(function (s) { return s.state === "current"; })[0] || steps.filter(function (s) { return s.state === "pending"; })[0];
        var name = current ? STEPS[current.id] || "Working" : "Finishing";
        var text = run.state === "QUEUED" ? "Waiting to start" : current ? name + " (" + (done + 1) + " of " + steps.length + ")" : name;
        var bar = new window.Coral.Progress();
        bar.value = steps.length ? Math.round(done / steps.length * 100) : 0;
        bar.size = "S";
        bar.setAttribute("aria-label", "Progress: " + text);
        return el("div", { "class": "dept-audit-progress" }, [bar, el("span", { "class": "dept-audit-sub" }, text)]);
    };

    function section(title, content, aside) {
        var id = audit.id("result");
        return el("section", { "class": "dept-audit-panel", "aria-labelledby": id }, [
            el("div", { "class": "dept-audit-panel-head" }, [el("h3", { id: id }, title), aside]), content]);
    }

    function measured(unit, value, count, total) {
        if (value === undefined || value === null) { return "–"; }
        if (unit === "percent") {
            return audit.number(value) + "%" + (total !== undefined && total !== null ? " (" + audit.number(count) + " of " + audit.number(total) + ")" : "");
        }
        return unit === "score" ? audit.number(value) + " of 100" : audit.number(value);
    }

    function status(metric) {
        return metric.status === "red" ? audit.badge("error", "alert", "Act")
            : metric.status === "amber" ? audit.badge("warning", "alert", "Watch")
                : metric.status === "green" ? audit.badge("success", "checkCircle", "Good") : audit.badge("neutral", "infoCircle", "Info");
    }

    function standing(metrics) {
        var red = metrics.filter(function (m) { return m.status === "red"; }).length;
        var amber = metrics.filter(function (m) { return m.status === "amber"; }).length;
        var rated = metrics.some(function (m) { return m.status === "red" || m.status === "amber" || m.status === "green"; });
        var tone = red ? "error" : amber ? "warning" : rated ? "success" : "neutral";
        var text = [red ? red + " to act on" : "", amber ? amber + " to watch" : ""].filter(Boolean).join(" · ")
            || (rated ? "All good" : "Not rated");
        return { tone: tone, text: text, icon: red || amber ? "alert" : rated ? "checkCircle" : "infoCircle" };
    }

    function score(label, value, metrics, overall) {
        var known = value !== undefined && value !== null;
        var how = standing(metrics);
        var figure = el("div", { "class": "dept-audit-score-figure" }, [el("strong", {}, known ? String(value) : "–"),
            el("span", {}, known ? "/ 100" : "")]);
        var card = el("li", { "class": "dept-audit-score dept-audit-score--" + how.tone + (overall ? " dept-audit-score--overall" : "") }, [
            el("span", { "class": "dept-audit-score-label" }, label), figure,
            el("span", { "class": "dept-audit-score-standing" }, [audit.icon(how.icon, "XS"), el("span", {}, how.text)])]);
        var meter = el("span", { "class": "dept-audit-meter", "aria-hidden": "true" }, el("span"));
        meter.firstChild.style.width = (known ? Math.max(0, Math.min(100, value)) : 0) + "%";
        card.appendChild(meter);
        return card;
    }

    function health(summary) {
        var metrics = summary.metrics || [];
        var cards = [score("Overall health", summary.overallScore, metrics, true)];
        (summary.areas || []).forEach(function (a) {
            cards.push(score(a.label, a.score, metrics.filter(function (m) { return m.area === a.id; }), false));
        });
        return section("Health", el("ul", { "class": "dept-audit-scores" }, cards), audit.help(audit.TIPS.health));
    }

    function attention(summary) {
        var found = (summary.metrics || []).filter(function (m) { return m.status === "red" || m.status === "amber"; })
            .sort(function (a, b) { return (a.status === "red" ? 0 : 1) - (b.status === "red" ? 0 : 1); });
        var content = found.length ? audit.table("What needs attention", ["Status", "Measure", "Value", "What to do", "Effort"], found.map(function (m) {
            return [status(m), el("div", {}, [el("div", { "class": "dept-audit-strong" }, m.label), el("div", { "class": "dept-audit-sub" }, m.impact)]),
                measured(m.unit, m.value, m.count, m.total), m.action, EFFORT[m.effort] || m.effort];
        })) : audit.notice("success", "Nothing needs attention", "No rated measure of this run asks for action.");
        return section("Needs attention", content, found.length ? el("span", { "class": "dept-audit-counter" }, String(found.length)) : null);
    }

    function numbers(counts) {
        var tiles = KEY.filter(function (k) { return counts[k] !== undefined; }).map(function (k) {
            return el("div", { "class": "dept-audit-tile" }, [el("dt", {}, COUNTS[k]), el("dd", {}, audit.number(counts[k]))]);
        });
        return tiles.length ? section("Key numbers", el("dl", { "class": "dept-audit-tiles" }, tiles)) : null;
    }

    function sites(summary) {
        if (!summary.sites || !summary.sites.length) { return null; }
        var units = {};
        (summary.metrics || []).forEach(function (m) { units[m.id] = m.unit; });
        // one column for each site and one row for each measure: a run has few sites and many measures
        var measures = [["Pages", function (row) { return audit.number(row.pages); }],
            ["Live pages", function (row) { return audit.number(row.livePages); }]].concat((summary.siteMetrics || []).map(function (id) {
            return [(summary.siteLabels || {})[id] || id, function (row) { return measured(units[id], (row.values || {})[id]); }];
        }));
        var table = audit.table("Sites", ["Measure"].concat(summary.sites.map(function (row) { return row.site; })), measures.map(function (m) {
            return [m[0]].concat(summary.sites.map(m[1]));
        }));
        table.classList.add("dept-audit-table--sites");
        return section("Sites", el("div", { "class": "dept-audit-scroll", tabindex: "0", role: "region", "aria-label": "Sites" }, table),
            el("span", { "class": "dept-audit-counter" }, audit.count(summary.sites.length, "site", "sites")));
    }

    function facts(entries) {
        return el("dl", { "class": "dept-audit-facts" }, entries.filter(function (e) { return e[1] !== undefined && e[1] !== null && e[1] !== ""; })
            .map(function (e) { return el("div", {}, [el("dt", {}, e[0]), el("dd", {}, e[1])]); }));
    }

    function lines(values) {
        return values && values.length ? values.map(function (v) { return el("div", {}, v); }) : null;
    }

    function details(run) {
        var summary = run.summary || {};
        var parts = [];
        function part(title, content) { if (content) { parts.push(el("h4", {}, title), content); } }
        part("This run", facts([
            ["Requested by", run.repeating ? "Repeating audit " + run.repeating : run.requestedBy],
            ["Scheduled for", audit.when(run.scheduledFor)],
            ["Started", audit.when(run.startedAt)],
            ["Finished", audit.when(run.finishedAt)],
            ["Duration", audit.duration(run.durationSeconds)],
            ["Site folders", lines(run.contentRoots)],
            ["Experience Fragment folders", lines(run.experienceFragmentRoots)],
            ["Folders left out", lines(run.leaveOutFolders)],
            ["Folders read as a sample", lines(run.sampleFolders)],
            ["Inbox notification", run.notificationProblem || (run.notifications && run.requestedBy ? "Sent to " + run.requestedBy : null)],
            ["Email", run.email ? run.email.message + (run.email.at ? " (" + audit.when(run.email.at) + ")" : "") : null],
            ["Run ID", run.id]]));
        part("Steps", el("ol", { "class": "dept-audit-steps" }, (run.steps || []).map(function (s) {
            return el("li", { "class": "is-" + s.state }, [el("span", { "class": "dept-audit-strong" }, audit.stepName(s.id)),
                el("span", { "class": "dept-audit-sub" }, (STEP_STATES[s.state] || s.state) + (s.at ? " " + audit.clock(s.at) : ""))]);
        })));
        var areas = {};
        (summary.areas || []).forEach(function (a) { areas[a.id] = a.label; });
        if (summary.metrics && summary.metrics.length) {
            part("All measures", audit.table("All measures", ["Status", "Measure", "Area", "Value", "Since the last run"], summary.metrics.map(function (m) {
                var before = m.previousValue === undefined || m.previousValue === null ? "" : " (was " + measured(m.unit, m.previousValue) + ")";
                return [status(m), m.label, areas[m.area] || words(m.area), measured(m.unit, m.value, m.count, m.total),
                    m.trend ? (TRENDS[m.trend] || m.trend) + before : "No earlier value"];
            })));
        }
        if (summary.topComponents && summary.topComponents.length) {
            part("Most used components", audit.table("Most used components", ["Component", "Project", "Pages", "Live pages"],
                summary.topComponents.map(function (c) { return [c.title, c.project, audit.number(c.pages), audit.number(c.livePages)]; })));
        }
        if (summary.projectUse && summary.projectUse.length) {
            part("Use across projects", audit.table("Use across projects", ["Components of", "Used on", "Components", "Live pages", "Pages not live"],
                summary.projectUse.map(function (u) { return [u.ownerProject, u.usingSite, audit.number(u.components), audit.number(u.livePages),
                    audit.number(u.notLivePages)]; })));
        }
        var v = run.volume;
        if (v) {
            part("Read from the repository", facts([
                ["Pages", audit.number(v.pages || 0)], ["Resource types", audit.number(v.resourceTypes || 0)],
                ["Search results", audit.number(v.indexHits || 0)],
                /* a run that read only what changed says so, and when everything was last read */
                ["Pages read again", v.incremental ? audit.number(v.pagesReread || 0) + " changed or new" : undefined],
                ["Pages taken from the earlier audit", v.incremental ? audit.number(v.pagesCarried || 0) : undefined],
                ["Everything last read", v.incremental && v.fullReadAt ? audit.when(v.fullReadAt) : undefined],
                ["Pauses for a busy server", v.pauses ? v.pauses + " (" + audit.duration(Math.round(v.millisPaused / 1000)) + ")" : "None"]]));
        }
        var counts = Object.keys(run.counts || {});
        if (counts.length) {
            part("All counts", el("dl", { "class": "dept-audit-tiles dept-audit-tiles--small" }, counts.map(function (k) {
                return el("div", { "class": "dept-audit-tile" }, [el("dt", {}, COUNTS[k] || words(k)), el("dd", {}, audit.number(run.counts[k]))]);
            })));
        }
        if (summary.notes && summary.notes.length) {
            part("Notes", el("ul", { "class": "dept-audit-notes" }, summary.notes.map(function (n) { return el("li", {}, n); })));
        }
        return parts;
    }

    /**
     * Draws a run into the box.
     *
     * @param view {actions (nodes for the head), back (function), technicalOpen, onToggle}
     */
    audit.results = function (box, run, view) {
        clear(box);
        var back = audit.button({ label: "All reports", variant: "quiet", icon: "chevronLeft", onClick: view.back });
        back.setAttribute("data-action", "back");
        var summary = run.summary;
        var read = summary && summary.contentReadAt ? "Content read " + audit.when(summary.contentReadAt) : null;
        var meta = [read, audit.startedBy(run),
            run.finishedAt && run.durationSeconds !== undefined ? "took " + audit.duration(run.durationSeconds).toLowerCase() : null].filter(Boolean);
        var title = el("h2", { tabindex: "-1", "class": "dept-audit-result-title" }, audit.title(run));
        audit.add(box, [back, el("div", { "class": "dept-audit-result-head" }, [
            el("div", { "class": "dept-audit-result-name" }, [el("div", { "class": "dept-audit-result-line" }, [title, audit.stateBadge(run)]),
                el("p", { "class": "dept-audit-sub" }, meta.join(" · "))]),
            el("div", { "class": "dept-audit-actions" }, view.actions)])]);
        if (!run.finishedAt) {
            if (run.state === "SCHEDULED") {
                box.appendChild(audit.notice("info", "Scheduled for " + audit.when(run.scheduledFor), "Results appear here after it has run."));
            } else {
                box.appendChild(section("Progress", [audit.progress(run), el("p", { "class": "dept-audit-hint" },
                    "You can leave this page. " + (run.requestedBy || "The starter") + " gets an Inbox notification when it is finished.")]));
            }
        } else if (run.state !== "SUCCEEDED") {
            var tone = run.state === "FAILED" ? "error" : "warning";
            var heading = run.state === "FAILED" ? "This run failed" : run.state === "STOPPED" ? "This run was stopped" : "This run did not start";
            var next = run.state === "REJECTED" && run.nextAllowedAt ? " The next run is allowed from " + audit.when(run.nextAllowedAt) + "." : "";
            box.appendChild(audit.notice(tone, heading, (run.message || "") + next));
        }
        if (summary) {
            audit.add(box, [health(summary), attention(summary), numbers(run.counts || {}), sites(summary)]);
        } else if (run.state === "SUCCEEDED") {
            audit.add(box, [audit.notice("info", "No summary is stored for this run", run.files && run.files.length ? "The download holds the results." : null),
                numbers(run.counts || {})]);
        }
        var bodyId = audit.id("technical");
        var body = el("div", { id: bodyId, "class": "dept-audit-technical" }, details(run));
        var toggle = el("button", { type: "button", "class": "dept-audit-disclosure", "aria-expanded": String(view.technicalOpen), "aria-controls": bodyId,
            "data-action": "technical" }, [audit.icon(view.technicalOpen ? "chevronDown" : "chevronRight", "XS"),
            el("span", { "class": "dept-audit-disclosure-title" }, "Technical details")]);
        audit.show(body, view.technicalOpen);
        toggle.addEventListener("click", function () {
            var open = body.hasAttribute("hidden");
            audit.show(body, open);
            toggle.setAttribute("aria-expanded", String(open));
            toggle.querySelector("coral-icon").icon = open ? "chevronDown" : "chevronRight";
            view.onToggle(open);
        });
        box.appendChild(el("section", { "class": "dept-audit-panel dept-audit-panel--disclosure" }, [toggle, body]));
        return title;
    };
}(window, document));
