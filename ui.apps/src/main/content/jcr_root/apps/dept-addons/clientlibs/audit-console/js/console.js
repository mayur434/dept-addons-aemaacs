/*
 * Component Audit console, start-up. It asks the server what this person may do here, then starts the tabs of their role:
 *   - audit administrators: Run audit, Reports and Settings;
 *   - developers and business readers: Reports;
 *   - nobody else: a panel that says why.
 * While the audit is switched off, it says so, with the steps to switch it on.
 */
(function (window, document) {
    "use strict";

    var audit = window.DeptAudit;
    var el = audit.el, byId = audit.byId, show = audit.show, clear = audit.clear;
    var PLACES = { run: "dept-audit-tab-run", reports: "dept-audit-tab-reports", settings: "dept-audit-tab-settings" };
    var ended = false;

    /** A panel instead of the console: no permission, switched off, or the server cannot be reached. */
    function replaceConsole(icon, title, text, extra) {
        var box = byId("dept-audit-message");
        clear(box);
        box.appendChild(el("div", { "class": "dept-audit-panel dept-audit-blocked", role: "status" }, audit.empty(icon, title, text, extra)));
        show(byId("dept-audit-console"), false);
        if (audit.reports) { audit.reports.stop(); }
        ended = true;
    }

    function cannotUse() {
        replaceConsole("lockClosed", "You do not have access to Component Audit",
            "Ask your AEM administrator to add you to one of these groups: dept-addons-audit-admins, dept-addons-audit-tech or dept-addons-audit-business.");
    }

    function unreachable() {
        replaceConsole("alert", "Component Audit cannot be shown", audit.UNREACHABLE,
            audit.button({ label: "Reload", variant: "primary", onClick: function () { window.location.reload(); } }));
    }

    function switchedOff(body) {
        var steps = body.steps;
        var list = steps ? el("ol", { "class": "dept-audit-howto" }, steps.map(function (s) { return el("li", {}, s); })) : null;
        var reload = audit.button({ label: "Check again", variant: "primary", onClick: function () { window.location.reload(); } });
        replaceConsole("pause", "Component Audit is switched off", steps ? "It is not available on this environment yet. To switch it on:"
            : "It is not available on this environment. Ask your AEM administrator to switch it on.", el("div", {}, [list, reload]));
    }

    /** True when the answer ended the console. A refusal of one action keeps it and shows the message there. */
    audit.refused = function (result) {
        if (ended) { return true; }
        // a sign-in page or a fault page is not an answer of the audit
        if (!result.body) {
            if (result.status === 404 || result.status === 403) { cannotUse(); return true; }
            return false;
        }
        if (result.status === 403) { cannotUse(); return true; }
        if (result.body.enabled === false) { switchedOff(result.body); return true; }
        return false;
    };

    function selected() {
        return Object.keys(PLACES).filter(function (k) { return audit.byId(PLACES[k]) && audit.isSelected(PLACES[k]); })[0];
    }

    var lastTab = null;

    function tabChanged() {
        var now = selected();
        if (!now || now === lastTab) { return; }
        lastTab = now;
        audit.toTop();
        if (now !== "reports" || window.location.hash.indexOf("#results=") !== 0) { audit.remember(now); }
        if (now === "settings" && audit.settings) { audit.settings.refresh(); }
        if (now === "run" && audit.run) { audit.run.refresh(); }
        if (now === "reports") { audit.reports.reload(); }
    }

    /** Opens what the address names, within what this person may see. */
    function openPlace(hash) {
        var admin = audit.roles.admin;
        if (hash.indexOf("#results=") === 0) { audit.reports.open(decodeURIComponent(hash.slice(9))); return; }
        var wanted = PLACES[hash.slice(1)] && byId(PLACES[hash.slice(1)]) ? hash.slice(1) : admin ? "run" : "reports";
        lastTab = wanted;
        audit.selectTab(PLACES[wanted]);
        audit.remember(wanted);
    }

    function start(context) {
        audit.roles = context.roles;
        audit.useZone(context.schedule);
        var tabs = byId("dept-audit-tabs");
        var hash = window.location.hash;
        show(byId("dept-audit-console"), true);
        window.Coral.commons.ready(tabs, function () {
            var admin = audit.roles.admin && Boolean(byId("dept-audit-run"));
            // one tab alone is no choice
            if (audit.all(tabs, "coral-tablist > coral-tab").length < 2) { byId("dept-audit-console").classList.add("is-reader"); }
            audit.reports.init();
            if (admin) {
                byId("dept-audit-run").appendChild(audit.loading("Reading the projects…"));
                audit.settings.init();
                audit.get("projects").then(function (result) {
                    if (audit.refused(result)) { return; }
                    if (result.status !== 200) { runFailed(audit.problem(result)); return; }
                    audit.run.init(result.body);
                }).catch(function () { runFailed(audit.UNREACHABLE); });
            }
            window.setTimeout(function () {
                openPlace(hash);
                tabs.addEventListener("coral-tabview:change", tabChanged);
                tabs.addEventListener("coral-tablist:change", tabChanged);
                tabs.addEventListener("click", function () { window.setTimeout(tabChanged, 0); });
            }, 0);
        });
    }

    function runFailed(words) {
        var box = byId("dept-audit-run");
        clear(box);
        box.appendChild(audit.empty("alert", "The projects could not be read", words,
            audit.button({ label: "Reload", variant: "primary", onClick: function () { window.location.reload(); } })));
    }

    function init() {
        var message = byId("dept-audit-message");
        if (!message || message.getAttribute("data-dept-ready")) { return; }
        message.setAttribute("data-dept-ready", "true");
        // the console is rendered for the three audit groups only
        if (!byId("dept-audit-console")) { cannotUse(); return; }
        message.appendChild(audit.loading("Opening Component Audit…"));
        audit.get("context").then(function (result) {
            if (audit.refused(result)) { return; }
            if (result.status !== 200 || !result.body) { replaceConsole("alert", "Component Audit cannot be shown", audit.problem(result)); return; }
            clear(message);
            start(result.body);
        }).catch(unreachable);
    }

    function whenReady() { window.Coral.commons.ready(document.body, init); }

    if (window.jQuery) { window.jQuery(document).on("foundation-contentloaded", whenReady); }
    if (document.readyState !== "loading") { window.setTimeout(whenReady, 0); } else { document.addEventListener("DOMContentLoaded", whenReady); }
}(window, document));
