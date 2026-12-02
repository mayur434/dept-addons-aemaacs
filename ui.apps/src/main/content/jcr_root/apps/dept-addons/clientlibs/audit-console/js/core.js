/*
 * Component Audit console, shared helpers. The other files of this library add one part of the console each to DeptAudit;
 * console.js starts them. Everything the server sends is inserted as text, and nothing technical is ever shown: a request
 * that fails is answered with one sentence for people.
 */
(function (window, document) {
    "use strict";

    var API = "/apps/dept-addons/consoles/audit-api";
    var audit = window.DeptAudit = { zone: "Asia/Kolkata", zoneName: "IST", roles: {} };
    var serial = 0;

    audit.UNREACHABLE = "The server cannot be reached. Check your connection, then try again.";
    audit.SIGNED_OUT = "The server did not answer as expected. Your session may have ended: reload the page.";

    /* The tooltip of every field, each with an example; a test of the build keeps it so. */
    audit.TIPS = {
        projects: "One run covers 1 to 4 projects. Example: choose brand-a and brand-b to see where one's components are used on the other's pages.",
        siteFolders: "Pages below these folders are read. Example: /content/brand-a, or /content/brand-a/en to audit the English pages only.",
        fragmentFolders: "The fragment folders that are read. Example: /content/experience-fragments/brand-a.",
        leaveOut: "These folders are not read at all. Example: /content/brand-a/en/archive. A component used only there shows as unused.",
        sample: "For folders of pages made by code from the same components. The first 5 pages are read and stand for all of them, so the numbers for components used there are lower than the real ones. Example: /content/brand-a/en/store-locator.",
        when: "Now starts at once; a scheduled run starts later, once. Example: schedule it for the night to keep the load away from authors.",
        date: "The day it starts, up to 30 days ahead. Example: tomorrow.",
        time: "The time at which it starts, in the time zone shown. Example: 01:00, when authors are away.",
        keepRuns: "The newest reports that stay; older ones are removed by the daily clean-up. Example: 10.",
        keepDays: "Reports older than this are removed, even if there are few. Example: 90 days.",
        emailEnabled: "The email holds the summary of the run, without any file attached. Example: switch it on to keep a team lead informed.",
        recipients: "Press Enter or comma after each address, or paste a list. Example: lead@example.com.",
        health: "100 is best. A score covers the rated measures of its area. Example: 75 with “1 to act on” means one measure needs work now."
    };

    // ------------------------------------------------------------- the page

    function append(node, child) {
        if (Array.isArray(child)) {
            child.forEach(function (c) { append(node, c); });
        } else if (child !== null && child !== undefined && child !== false) {
            node.appendChild(child.nodeType ? child : document.createTextNode(String(child)));
        }
    }

    /** An element with its attributes and children; a string child is text. */
    audit.el = function (tag, attrs, children) {
        var node = document.createElement(tag);
        Object.keys(attrs || {}).forEach(function (k) {
            if (attrs[k] !== null && attrs[k] !== undefined && attrs[k] !== false) { node.setAttribute(k, attrs[k]); }
        });
        append(node, children);
        return node;
    };

    audit.add = function (node, children) { append(node, children); return node; };

    audit.byId = function (id) { return document.getElementById(id); };

    audit.all = function (root, selector) { return Array.prototype.slice.call(root.querySelectorAll(selector)); };

    audit.clear = function (node) { while (node.firstChild) { node.removeChild(node.firstChild); } };

    audit.show = function (node, visible) {
        if (!node) { return; }
        if (visible) { node.removeAttribute("hidden"); } else { node.setAttribute("hidden", "hidden"); }
    };

    audit.id = function (prefix) { serial += 1; return "dept-audit-" + prefix + "-" + serial; };

    /** Replaces the content only when it would differ, so that focus and what a screen reader reads stay put. */
    audit.redraw = function (node, signature, build) {
        if (node.deptSignature === signature) { return false; }
        node.deptSignature = signature;
        audit.clear(node);
        build(node);
        return true;
    };

    /** Moves the focus to a node that does not take it by itself, and brings it into view. */
    audit.focus = function (node) {
        if (!node) { return; }
        var target = node;
        var selector = "input:not([type=hidden]):not([disabled]), button:not([disabled]), a[href], [tabindex]:not([tabindex='-1'])";
        if (!target.matches(selector)) { target = node.querySelector(selector) || node; }
        if (target === node && !target.matches(selector)) { target.setAttribute("tabindex", "-1"); }
        node.scrollIntoView({ block: "center" });
        target.focus({ preventScroll: true });
    };

    /** Back to the start of the console, whichever element of the AEM page does the scrolling. */
    audit.toTop = function () {
        var node = audit.byId("dept-audit");
        for (var parent = node && node.parentNode; parent && parent.nodeType === 1; parent = parent.parentNode) {
            if (parent.scrollTop) { parent.scrollTop = 0; }
        }
    };

    // ------------------------------------------------------------- the server

    /** A path of this instance, with the context path AEM may run under. */
    audit.url = function (path) {
        var http = window.Granite && window.Granite.HTTP;
        return http && http.externalize ? http.externalize(path) : path;
    };

    function read(response) {
        return response.text().then(function (text) {
            var body = null;
            try { body = JSON.parse(text); } catch (e) { body = null; }
            return { status: response.status, body: body };
        });
    }

    /** Parameters as AEM must be told to read them: UTF-8. */
    audit.parameters = function () {
        var out = new URLSearchParams();
        out.append("_charset_", "utf-8");
        return out;
    };

    audit.params = function (values) {
        var out = audit.parameters();
        Object.keys(values || {}).forEach(function (k) { out.append(k, values[k]); });
        return out;
    };

    audit.get = function (view, params) {
        var query = params ? "?" + params.toString() : "";
        return fetch(audit.url(API + "." + view + ".json") + query,
            { credentials: "same-origin", cache: "no-store", headers: { "Accept": "application/json" } }).then(read);
    };

    /** A change, with AEM's own protection against requests from other sites (the CSRF token). */
    audit.post = function (action, data) {
        return fetch(audit.url("/libs/granite/csrf/token.json"), { credentials: "same-origin", cache: "no-store" })
            .then(function (r) { return r.json(); })
            .then(function (j) {
                return fetch(audit.url(API + "." + action + ".json"), {
                    method: "POST",
                    credentials: "same-origin",
                    headers: { "CSRF-Token": j.token, "Content-Type": "application/x-www-form-urlencoded; charset=UTF-8", "Accept": "application/json" },
                    body: data.toString()
                });
            })
            .then(read);
    };

    /** What to tell a person about an answer that is not the expected one. */
    audit.problem = function (result) {
        if (!result) { return audit.UNREACHABLE; }
        return result.body && result.body.message ? result.body.message : audit.SIGNED_OUT;
    };

    // ------------------------------------------------------------- words, numbers and times

    function format(iso, options) {
        if (!iso) { return ""; }
        var d = new Date(iso);
        if (isNaN(d.getTime())) { return ""; }
        try {
            options.timeZone = audit.zone;
            return d.toLocaleString("en-GB", options);
        } catch (e) {
            delete options.timeZone;
            return d.toLocaleString("en-GB", options);
        }
    }

    audit.day = function (iso) { return format(iso, { day: "numeric", month: "short", year: "numeric" }); };

    audit.clock = function (iso) { return format(iso, { hour: "2-digit", minute: "2-digit", hourCycle: "h23" }); };

    /** A moment in the time zone of this environment, so everybody reads the same time. */
    audit.when = function (iso) {
        var day = audit.day(iso);
        return day ? day + ", " + audit.clock(iso) + " " + audit.zoneName : "";
    };

    /** Who a run came from, as it follows a date: "by jane" or the repeating audit; null when the record says neither. */
    audit.startedBy = function (run) {
        return run.repeating ? "repeating audit " + run.repeating : run.requestedBy ? "by " + run.requestedBy : null;
    };

    audit.useZone = function (schedule) {
        if (schedule) { audit.zone = schedule.zone; audit.zoneName = schedule.zoneName; }
    };

    audit.number = function (n) { return Number(n).toLocaleString("en-GB", { maximumFractionDigits: 1 }); };

    audit.count = function (n, one, many) { return audit.number(n) + " " + (n === 1 ? one : many); };

    audit.duration = function (seconds) {
        if (seconds === undefined || seconds === null) { return ""; }
        if (seconds < 1) { return "Under 1 s"; }
        if (seconds < 60) { return seconds + " s"; }
        var minutes = Math.floor(seconds / 60);
        return minutes < 60 ? minutes + " min " + (seconds % 60) + " s" : Math.floor(minutes / 60) + " h " + (minutes % 60) + " min";
    };

    audit.list = function (values, most) {
        var shown = values.slice(0, most || 3).join(", ");
        return values.length > (most || 3) ? shown + " and " + (values.length - (most || 3)) + " more" : shown;
    };

    // ------------------------------------------------------------- parts of the console (Coral)

    audit.icon = function (name, size) {
        var icon = new window.Coral.Icon();
        icon.icon = name;
        icon.size = size || "S";
        icon.setAttribute("aria-hidden", "true");
        return icon;
    };

    /**
     * A Coral tooltip (hover and keyboard focus) that lives beside its target, so that it goes when the target goes. Returns
     * both, to be put on the page together.
     */
    audit.tipped = function (target, text, placement) {
        var tip = new window.Coral.Tooltip();
        tip.content.textContent = text;
        tip.target = target;
        tip.placement = placement || "top";
        tip.delay = 250;
        return audit.el("span", { "class": "dept-audit-tipped" }, [target, tip]);
    };

    /** The round "i" after a label: its text is read out, and shown on hover and keyboard focus. */
    audit.help = function (text) {
        var button = audit.el("button", { type: "button", "class": "dept-audit-help", "aria-label": text }, audit.icon("infoCircle", "S"));
        button.addEventListener("click", function (e) { e.preventDefault(); e.stopPropagation(); });
        return audit.tipped(button, text, "right");
    };

    /**
     * @param o {label, variant, icon, name (for screen readers), onClick, hideLabel}
     */
    audit.button = function (o) {
        var b = new window.Coral.Button();
        b.variant = o.variant || "secondary";
        if (o.icon) { b.icon = o.icon; b.iconSize = "S"; }
        if (!o.hideLabel) { b.label.textContent = o.label; }
        b.setAttribute("type", "button");
        b.setAttribute("aria-label", o.name || o.label);
        if (o.onClick) { b.addEventListener("click", function (e) { e.preventDefault(); o.onClick(b); }); }
        return b;
    };

    audit.download = function (file, variant) {
        var a = new window.Coral.AnchorButton();
        a.variant = variant || "secondary";
        a.icon = "download";
        a.iconSize = "S";
        var label = /\.zip$/.test(file.name) ? "Download ZIP" : "Download Excel";
        a.label.textContent = label;
        a.setAttribute("href", audit.url(encodeURI(file.href)));
        a.setAttribute("download", file.name);
        a.setAttribute("aria-label", label + ": " + file.name);
        return a;
    };

    audit.checkbox = function (value, checked) {
        var box = new window.Coral.Checkbox();
        box.value = value;
        box.checked = Boolean(checked);
        return box;
    };

    /**
     * A choice drawn as a card: a real radio button, so arrow keys and screen readers work.
     *
     * @param o {name, value, title, text, checked}
     */
    audit.card = function (o) {
        var radio = new window.Coral.Radio();
        radio.name = o.name;
        radio.value = o.value;
        radio.checked = Boolean(o.checked);
        radio.classList.add("dept-audit-card");
        audit.add(radio.label, [audit.el("span", { "class": "dept-audit-card-title" }, o.title),
            o.text ? audit.el("span", { "class": "dept-audit-card-text" }, o.text) : null]);
        return radio;
    };

    /** A short notice with an icon; {@code tone} is info, success, warning or error. */
    audit.notice = function (tone, title, content, actions) {
        var icons = { info: "infoCircle", success: "checkCircle", warning: "alert", error: "alert" };
        return audit.el("div", { "class": "dept-audit-notice dept-audit-notice--" + tone, role: tone === "error" ? "alert" : "status" }, [
            audit.icon(icons[tone], "S"),
            audit.el("div", { "class": "dept-audit-notice-body" }, [
                title ? audit.el("strong", {}, title) : null,
                content ? (content.nodeType || Array.isArray(content) ? content : audit.el("span", {}, content)) : null]),
            actions ? audit.el("div", { "class": "dept-audit-notice-actions" }, actions) : null]);
    };

    audit.empty = function (icon, title, text, action) {
        return audit.el("div", { "class": "dept-audit-empty" }, [audit.icon(icon, "L"), audit.el("h3", {}, title),
            text ? audit.el("p", {}, text) : null, action]);
    };

    audit.loading = function (text) {
        var wait = new window.Coral.Wait();
        wait.size = "L";
        return audit.el("div", { "class": "dept-audit-empty", role: "status" }, [wait, audit.el("p", {}, text)]);
    };

    var STATES = {
        SCHEDULED: ["Scheduled", "calendar", "info"], QUEUED: ["Queued", "clock", "info"], RUNNING: ["Running", "play", "info"],
        SUCCEEDED: ["Finished", "checkCircle", "success"], FAILED: ["Failed", "alert", "error"],
        STOPPED: ["Stopped", "stop", "neutral"], REJECTED: ["Not started", "alert", "warning"]
    };

    /** A badge that says its meaning in words; the colour and sign only repeat it. */
    audit.badge = function (tone, icon, text) {
        return audit.el("span", { "class": "dept-audit-badge dept-audit-badge--" + tone }, [audit.icon(icon, "XS"), audit.el("span", {}, text)]);
    };

    audit.stateBadge = function (run) {
        var known = STATES[run.state] || [run.state, "infoCircle", "neutral"];
        var stopping = run.stopRequestedBy && !run.finishedAt;
        return audit.badge(known[2], known[1], run.deleteRequestedBy ? "Deleting" : stopping ? "Stopping" : known[0]);
    };

    /** AEM's own confirmation dialog. */
    audit.confirm = function (title, message, confirmLabel, onConfirm) {
        var ui = window.jQuery && window.jQuery(window).adaptTo("foundation-ui");
        if (!ui) {
            if (window.confirm(message)) { onConfirm(); }
            return;
        }
        ui.prompt(title, message, "warning", [
            { text: "Keep it" },
            { text: confirmLabel, warning: true, handler: onConfirm }
        ]);
    };

    /** A table with a caption for screen readers. Each cell is a text or a node; narrow windows stack the cells. */
    audit.table = function (caption, headings, rows) {
        var body = audit.el("tbody", {}, rows.map(function (cells) {
            return audit.el("tr", {}, cells.map(function (cell, i) {
                return audit.el(i ? "td" : "th", { scope: i ? null : "row", "data-label": headings[i] },
                    cell === null || cell === undefined || cell === "" ? "–" : cell);
            }));
        }));
        return audit.el("table", { "class": "dept-audit-table" }, [audit.el("caption", { "class": "dept-audit-sr" }, caption),
            audit.el("thead", {}, audit.el("tr", {}, headings.map(function (h) { return audit.el("th", { scope: "col" }, h); }))), body]);
    };

    // ------------------------------------------------------------- tabs

    /** The tab that holds this panel content. */
    audit.tabOf = function (panelId) {
        var inside = audit.byId(panelId);
        var view = audit.byId("dept-audit-tabs");
        var panel = inside && inside.closest("coral-panel");
        if (!panel || !view) { return null; }
        var panels = audit.all(view, "coral-panelstack > coral-panel");
        return audit.all(view, "coral-tablist > coral-tab")[panels.indexOf(panel)] || null;
    };

    audit.selectTab = function (panelId) {
        var tab = audit.tabOf(panelId);
        if (tab) { tab.selected = true; }
    };

    audit.isSelected = function (panelId) {
        var tab = audit.tabOf(panelId);
        return Boolean(tab && tab.selected);
    };

    /** Remembers where the person is in the address, so a reload or a link opens the same place. */
    audit.remember = function (place) {
        if (window.history && window.history.replaceState) {
            window.history.replaceState(window.history.state, "", window.location.pathname + window.location.search + (place ? "#" + place : ""));
        }
    };
}(window, document));
