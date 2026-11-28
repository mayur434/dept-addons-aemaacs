/*
 * Component Library Setup console. The form itself is a standard Granite form in tabs (see the console page): Granite renders the
 * fields, fills them from the saved settings (the form's dataPath) and reads the repository for the project list and the path
 * pickers. This script adds what Granite does not do:
 *   - turns the form into one JSON request to /apps/dept-addons/consoles/api;
 *   - validates the form against the server while it is edited (shape, and folders that must exist), shows each problem on its
 *     own field, marks the tab that holds it, and does not save while there is one;
 *   - when a project is chosen, fills in its page, asset and configuration folders and says which exist;
 *   - previews the refresh schedule, runs and stops a refresh, and shows the last runs;
 *   - says whether the page template is the latest and, on request, updates it (an install never replaces an existing template);
 *   - shows the manual (a Markdown file of the add-on, turned into HTML on the server by CommonMark, which escapes raw HTML).
 * Everything the server sends is inserted as text, except the manual's HTML.
 */
(function (window, document) {
    "use strict";

    var API = "/apps/dept-addons/consoles/api";
    var actionBar, dirtyEl, openEl, form, statusEl, issuesEl, previewEl, refreshEl, saveButton, runButton, stopButton, runStatusEl, runsEl, tabview, manualEl, runTip, runWrap, lockTimer, deferRow, deferButton, cancelButton, deferHelp;
    var state = { errorCount: 0, baseline: null, hasRun: false, lastRunId: null, awaiting: null, manual: null, unlockAt: 0, wasLocked: false, openedAnnounce: false, canWrite: false, active: null, validated: false, touched: false, version: 0, sequence: 0, filling: 0 };
    var KINDS = [
        { key: "content", field: "contentRoots", label: "Pages folder" },
        { key: "dam", field: "damRoots", label: "Assets folder" },
        { key: "conf", field: "confRoots", label: "Templates folder" }
    ];

    function el(tag, attrs, text) {
        var node = document.createElement(tag);
        Object.keys(attrs || {}).forEach(function (k) { node.setAttribute(k, attrs[k]); });
        if (text !== undefined) { node.textContent = text; }
        return node;
    }

    /**
     * A tooltip on an element: a Coral tooltip (hover and keyboard focus), or the browser's own title when Coral is not there.
     * Returns the tooltip so the text can change later.
     */
    function tip(target, text, placement) {
        if (!target) { return null; }
        if (!window.Coral || !window.Coral.Tooltip) { target.setAttribute("title", text); return null; }
        var t = new window.Coral.Tooltip();
        t.content.textContent = text;
        t.target = target;
        t.placement = placement || "top";
        t.delay = 200;
        document.body.appendChild(t);
        return t;
    }

    function tipText(t, target, text) {
        if (t) { t.content.textContent = text; } else if (target) { target.setAttribute("title", text); }
    }

    /** A disabled button gets no mouse events, so its tooltip hangs on a wrapper around it. */
    function wrapForTip(node) {
        var wrap = el("span", { "class": "dept-tipwrap" });
        node.parentNode.insertBefore(wrap, node);
        wrap.appendChild(node);
        return wrap;
    }

    var TAB_TIPS = [
        "The page that shows the component library: its title, description and where it lives.",
        "Which projects are shown. Pick a project and its folders are filled in for you.",
        "Which components are shown and which are hidden.",
        "What is shown on the page of each component.",
        "When the library is refreshed, and whether it is sent to the Publish servers.",
        "A short guide: what the library can do and how to set it up."
    ];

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
        var trimmed = function (n) { return fd.getAll(n).map(String).map(function (v) { return v.trim(); }).filter(notBlank); };
        return {
            version: Number(one("./version")) || 0,
            title: one("./title"),
            description: one("./description"),
            pageParentPath: one("./pageParentPath").trim(),
            pageName: one("./pageName").trim(),
            projects: projects.filter(function (p) { return notBlank(p.name); }),
            schedule: { enabled: one("./scheduleEnabled") === "true", cron: one("./scheduleCron").trim() },
            publishEnabled: one("./publishEnabled") === "true",
            excludedGroups: trimmed("./excludedGroups"),
            hideHelpers: one("./hideHelpers") === "true",
            hiddenComponents: trimmed("./hiddenComponents"),
            hiddenSuperTypes: trimmed("./hiddenSuperTypes"),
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

    // ----------------------------------------------------------------- tabs and fields

    function panels() { return tabview ? Array.prototype.slice.call(tabview.querySelectorAll("coral-panelstack > coral-panel")) : []; }
    function tabs() { return tabview ? Array.prototype.slice.call(tabview.querySelectorAll("coral-tablist > coral-tab")) : []; }

    function tabOf(node) {
        var panel = node.closest("coral-panel");
        var i = panels().indexOf(panel);
        return i >= 0 ? tabs()[i] : null;
    }

    function selectTab(tab) {
        if (tab) { tab.selected = true; }
    }

    function projectsField() {
        var p = panels()[1];
        return p ? p.querySelector("coral-multifield") : null;
    }

    function projectItem(i) {
        var mf = projectsField();
        return mf && mf.items ? mf.items.getAll()[i] || null : null;
    }

    function wrapperOf(control) {
        return control.closest(".coral-Form-fieldwrapper") || control;
    }

    /** The control an issue belongs to, and the element after which its message goes. */
    function locate(name) {
        var m = /^projects\[(\d+)\]\.(name|contentRoots|damRoots|confRoots)$/.exec(name);
        if (m) {
            var item = projectItem(Number(m[1]));
            var control = item ? item.querySelector('[name$="./' + m[2] + '"]') : null;
            return control ? { control: control, anchor: wrapperOf(control) } : null;
        }
        if (name === "projects") {
            var mf = projectsField();
            return mf ? { control: mf, anchor: mf } : null;
        }
        var map = { "schedule.cron": "./scheduleCron", detailSections: "./detailSections" };
        var fieldName = map[name] || "./" + name;
        var nodes = form.querySelectorAll('[name="' + fieldName + '"]');
        if (!nodes.length) { return null; }
        var c = nodes[name === "detailSections" ? nodes.length - 1 : 0];
        var multi = c.closest("coral-multifield");
        return multi ? { control: multi, anchor: multi } : { control: c, anchor: wrapperOf(c) };
    }

    function clearMarks() {
        form.querySelectorAll(".dept-field-error").forEach(function (n) { n.parentNode.removeChild(n); });
        form.querySelectorAll(".is-invalid, [aria-invalid]").forEach(function (n) {
            n.classList.remove("is-invalid");
            n.removeAttribute("aria-invalid");
            if ("invalid" in n) { try { n.invalid = false; } catch (e) { /* not a Coral field */ } }
        });
        form.querySelectorAll('[aria-describedby^="dept-err-"]').forEach(function (n) { n.removeAttribute("aria-describedby"); });
        tabs().forEach(function (t) {
            t.classList.remove("dept-tab--invalid");
            t.querySelectorAll(".dept-sr").forEach(function (n) { n.parentNode.removeChild(n); });
        });
    }

    function mark(issue) {
        var where = locate(issue.field);
        if (!where) { return null; }
        var c = where.control;
        c.classList.add("is-invalid");
        c.setAttribute("aria-invalid", "true");
        if ("invalid" in c) { try { c.invalid = true; } catch (e) { /* not a Coral field */ } }
        var note = el("div", { "class": "dept-field-error", role: "alert", id: "dept-err-" + (++state.errorCount) }, issue.message);
        where.anchor.parentNode.insertBefore(note, where.anchor.nextSibling);
        c.setAttribute("aria-describedby", note.id);
        var tab = tabOf(c);
        if (tab) {
            tab.classList.add("dept-tab--invalid");
            var label = tab.querySelector("coral-tab-label");
            if (label && !label.querySelector(".dept-sr")) { label.appendChild(el("span", { "class": "dept-sr" }, ", has a problem")); }
        }
        return { control: c, tab: tab };
    }

    // ----------------------------------------------------------------- validation

    var validateTimer = null;

    function scheduleValidate() {
        updateDirty();
        window.clearTimeout(validateTimer);
        validateTimer = window.setTimeout(function () { validateNow(); }, 450);
    }

    /** Asks the server for every problem with the form as it is now; resolves with the issues, or null if it could not ask. */
    function validateNow() {
        var ticket = ++state.sequence;
        return post(API + ".validate.json", { payload: JSON.stringify(collect()) }).then(function (r) {
            if (ticket !== state.sequence) { return null; } // a newer check is under way
            if (r.status !== 200) {
                showIssues([{ field: "", message: r.body && r.body.error ? r.body.error : "The settings could not be checked." }], false);
                return null;
            }
            state.validated = true;
            showIssues(r.body.issues || [], true);
            return r.body.issues || [];
        }).catch(function () { return null; });
    }

    var FIELD_LABELS = { title: "Page title", description: "Short description", pageParentPath: "Folder for the page", pageName: "Page name in the address",
        projects: "Projects to show", hiddenComponents: "Also hide these components", hiddenSuperTypes: "Also hide components built on",
        excludedGroups: "Also hide these groups", detailSections: "Sections", pageCap: "Most pages to list per component",
        maxRunMinutes: "Stop a refresh after", "schedule.cron": "When to refresh" };

    function labelOf(fieldName) {
        var m = /^projects\[(\d+)\]\.(\w+)$/.exec(fieldName);
        if (m) { return "Project " + (Number(m[1]) + 1) + ({ name: "", contentRoots: ", pages folder", damRoots: ", assets folder", confRoots: ", templates folder" }[m[2]]); }
        return FIELD_LABELS[fieldName] || fieldName;
    }

    /** Marks every issue on its field and lists them at the top, each with a link to its tab and field. */
    function showIssues(issues, onFields) {
        clearMarks();
        issuesEl.textContent = "";
        if (!issues.length) {
            saveButton.disabled = !state.canWrite;
            if (/^Save is off/.test(statusEl.textContent)) { setStatus("", false); }
            updateSaveTip();
            return;
        }
        var list = el("ul", { "class": "dept-issues" });
        issues.forEach(function (i) {
            var li = el("li");
            var where = onFields ? mark(i) : null;
            if (where) {
                var link = el("a", { href: "#", "class": "dept-issue-link", title: "Go to this field" }, labelOf(i.field));
                link.addEventListener("click", function (e) {
                    e.preventDefault();
                    selectTab(where.tab);
                    window.setTimeout(function () {
                        var focusable = where.control.querySelector ? where.control.querySelector("input,textarea,button") : null;
                        (focusable || where.control).focus();
                        where.control.scrollIntoView({ block: "center" });
                    }, 50);
                });
                li.appendChild(link);
                li.appendChild(document.createTextNode(": " + i.message));
            } else {
                li.textContent = (i.field ? labelOf(i.field) + ": " : "") + i.message;
            }
            list.appendChild(li);
        });
        issuesEl.appendChild(el("div", { "class": "dept-issues-head", role: "alert" },
            issues.length + (issues.length === 1 ? " problem" : " problems") + " to fix before you can save"));
        issuesEl.appendChild(list);
        saveButton.disabled = true;
        setStatus("Save is off until the problems at the top are fixed.", true);
        updateSaveTip();
    }

    // ---------------------------------------------------------------------- feedback

    function updateSaveTip() {
        var text = !state.canWrite ? "You do not have permission to change these settings."
            : saveButton.disabled ? "Save is off because something needs fixing. The problems are listed at the top."
            : "Save these settings. They are checked first. Shortcut: Ctrl+S (Cmd+S on a Mac).";
        tipText(state.saveTip, state.saveWrap, text);
    }

    /** The form differs from what was loaded or last saved. */
    function isDirty() {
        return state.baseline !== null && JSON.stringify(collect()) !== state.baseline;
    }

    function takeBaseline() {
        state.baseline = JSON.stringify(collect());
        updateDirty();
    }

    function updateDirty() {
        if (dirtyEl) { dirtyEl.hidden = !isDirty(); }
        if (openEl) {
            var c = collect();
            openEl.href = c.pageParentPath + "/" + c.pageName + ".html?wcmmode=disabled";
            openEl.hidden = !(state.hasRun && state.version > 0);
        }
    }

    /** The Manual tab has nothing to save, so the bar is not shown there. */
    function syncBar() {
        var all = tabs();
        var onManual = all.length > 0 && all[all.length - 1].selected === true;
        if (actionBar) { actionBar.hidden = onManual; }
    }

    function setStatus(text, isError) {
        statusEl.textContent = text;
        statusEl.className = "dept-status" + (isError ? " dept-status--error" : "");
    }

    function save() {
        setStatus("Checking…", false);
        saveButton.disabled = false;
        validateNow().then(function (issues) {
            if (issues === null) { setStatus("Not saved. We could not check the settings. Please try again.", true); return; }
            if (issues.length) {
                setStatus("Not saved. Fix the " + issues.length + (issues.length === 1 ? " problem" : " problems") + " listed at the top.", true);
                var first = issuesEl.querySelector(".dept-issue-link");
                if (first) { first.click(); }
                return;
            }
            setStatus("Saving…", false);
            post(API + ".save.json", { payload: JSON.stringify(collect()) }).then(function (r) {
                var b = r.body;
                if (r.status === 200 && b.saved) {
                    var cronOn = collect().schedule.enabled;
                    var notes = ["Saved (version " + b.version + ")."];
                    notes.push(cronOn ? (b.scheduled ? "The automatic refresh is on." : "The schedule could not be set: " + (b.scheduleErrors || []).join("; ")) : "The automatic refresh is off.");
                    if (b.publishQueued) { notes.push("Publishing is being switched now."); }
                    var versionField = field("./version");
                    if (versionField) { versionField.value = b.version; }
                    state.version = b.version;
                    takeBaseline();
                    showIssues([], true);
                    setStatus(notes.join(" "), cronOn && !b.scheduled);
                    if (b.publishQueued) { trackNewRun(); } else { refreshStatus(); }
                } else if (r.status === 422) {
                    showIssues(b.issues || [], true);
                    setStatus("Not saved. Fix the problems listed at the top.", true);
                } else {
                    setStatus(b.error || "Not saved.", true);
                }
            }).catch(function () { setStatus("Not saved. We could not reach the server.", true); });
        });
    }

    // ------------------------------------------------------- project folders

    function tagListOf(item, fieldName) {
        return item.querySelector('coral-taglist[name$="./' + fieldName + '"]');
    }

    function tagValues(list) {
        return list && list.items ? list.items.getAll().map(function (t) { return t.value; }) : [];
    }

    function setTags(list, values) {
        if (!list || !list.items) { return; }
        state.filling++;
        try {
            list.items.clear();
            values.forEach(function (v) {
                var tag = new window.Coral.Tag();
                tag.value = v;
                tag.label.textContent = v;
                list.items.add(tag);
            });
        } finally {
            window.setTimeout(function () { state.filling--; }, 100); // the change events of the tags arrive after this call returns
        }
    }

    function addTag(list, value) {
        if (!list || tagValues(list).indexOf(value) >= 0) { return; }
        setTags(list, tagValues(list).concat([value]));
    }

    function projectName(item) {
        var select = item.querySelector('coral-select[name$="./name"]');
        return select ? select.value : "";
    }

    /** The status lines under a project: what exists, what does not, and look-alikes for what is missing. */
    function renderResolution(item, r) {
        var old = item.querySelector(".dept-resolve");
        if (old) { old.parentNode.removeChild(old); }
        var box = el("div", { "class": "dept-resolve" });
        var line = function (ok, text) {
            var row = el("div", { "class": "dept-resolve__row dept-resolve__row--" + (ok ? "ok" : "warn") });
            row.appendChild(el("span", { "class": "dept-resolve__mark", "aria-hidden": "true" }, ok ? "✓" : "!"));
            row.appendChild(el("span", {}, text));
            box.appendChild(row);
            return row;
        };
        if (!r.valid) {
            line(false, r.message);
        } else {
            var componentsOk = r.components.exists && r.components.hasComponents;
            line(componentsOk, componentsOk ? "Components are read from " + r.components.path : r.message);
            KINDS.forEach(function (k) {
                var f = r[k.key];
                if (f.exists) {
                    line(true, k.label + ": " + f.path);
                    return;
                }
                var row = line(false, k.label + ": " + f.path + " does not exist." + (f.candidates.length ? " Did you mean:" : " Choose a folder above."));
                f.candidates.forEach(function (c) {
                    var use = el("button", { type: "button", "class": "dept-resolve__use", title: "Use this folder" }, c);
                    use.addEventListener("click", function () {
                        addTag(tagListOf(item, k.field), c);
                        scheduleValidate();
                    });
                    row.appendChild(use);
                });
            });
        }
        var anchor = item.querySelector('coral-select[name$="./name"]');
        var wrap = anchor ? wrapperOf(anchor) : item;
        wrap.parentNode.insertBefore(box, wrap.nextSibling);
    }

    /**
     * Asks the server which folders belong to the project. With fill, the pickers are set to the conventional folders that exist
     * (unless the person already chose folders for this entry); without it only the status is shown.
     */
    function resolveProject(item, fill) {
        var name = projectName(item);
        if (!name) {
            var old = item.querySelector(".dept-resolve");
            if (old) { old.parentNode.removeChild(old); }
            return Promise.resolve();
        }
        return get(API + ".resolve.json?project=" + encodeURIComponent(name)).then(function (res) {
            if (projectName(item) !== name) { return; } // the person changed the project meanwhile
            var r = res.body;
            if (fill && r.valid) {
                KINDS.forEach(function (k) {
                    var list = tagListOf(item, k.field);
                    if (list && item.getAttribute("data-dept-edited") !== "true") {
                        setTags(list, r[k.key].exists ? [r[k.key].path] : []);
                    }
                });
            }
            renderResolution(item, r);
            scheduleValidate();
        });
    }

    function onProjectEvents() {
        form.addEventListener("change", function (e) {
            var t = e.target;
            if (!t || !t.closest || !t.matches) { return; }
            var item = t.closest("coral-multifield-item");
            var mf = projectsField();
            if (!item || !mf || !mf.contains(item)) { return; }
            if (t.matches('coral-select[name$="./name"]')) {
                item.removeAttribute("data-dept-edited");
                resolveProject(item, true);
            } else if (state.filling === 0 && t.matches('coral-taglist, foundation-autocomplete, [name$="Roots"]')) {
                item.setAttribute("data-dept-edited", "true");
                resolveProject(item, false);
            }
        }, true);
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
                    list.appendChild(el("li", { "class": "dept-help" }, "Next refreshes (server time zone " + b.zone + "):"));
                    b.next.forEach(function (n) {
                        list.appendChild(el("li", {}, n.local.replace("T", " ") + "  (your time: " + new Date(n.iso).toLocaleString() + ")"));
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
            head.appendChild(el("span", {}, " – " + new Date(r.startedAt).toLocaleString() + (r.trigger ? " (" + (r.trigger === "deferred" ? "waited for the window" : r.trigger) + (r.requestedBy ? ", " + r.requestedBy : "") + ")" : "")));
            li.appendChild(head);
            li.appendChild(el("div", { "class": "dept-help" }, r.message || ""));
            if (r.state === "SUCCEEDED") {
                li.appendChild(el("div", { "class": "dept-help" }, r.published ? "Publishing started" : "Not published"));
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

    // ------------------------------------------------------- the limit on Refresh now

    function fmtTime(iso) {
        return new Date(iso).toLocaleString([], { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" });
    }

    function fmtWait(ms) {
        var minutes = Math.max(1, Math.ceil(ms / 60000)), h = Math.floor(minutes / 60), m = minutes % 60;
        return h === 0 ? m + " min" : m === 0 ? h + " h" : h + " h " + m + " min";
    }

    function fmtInterval(min) {
        return min % 60 === 0 ? (min / 60) + (min === 60 ? " hour" : " hours") : min + (min === 1 ? " minute" : " minutes");
    }

    function isLocked() {
        return !!(state.manual && state.manual.limited && !state.manual.allowedNow && Date.now() < state.unlockAt);
    }

    /** Keeps what the server said and counts down from its own "retry after", so a clock that is off here does not matter. */
    function setManual(info) {
        state.manual = info || null;
        state.unlockAt = info && !info.allowedNow ? Date.now() + (info.retryAfterSeconds || 0) * 1000 : 0;
        renderManual();
    }

    function who(last) {
        if (last.trigger === "deferred") { return last.by ? "for " + last.by + ", as asked, when it was due" : "as asked, when it was due"; }
        return last.trigger === "schedule" ? "by the automatic refresh" : last.by ? "by " + last.by : "by hand";
    }

    function how(trigger) {
        return trigger === "schedule" ? "automatically" : trigger === "deferred" ? "as asked" : "by hand";
    }

    /** What happened to the last waiting refresh, for twelve hours; null when there is nothing to say. */
    function outcomeText(m) {
        var o = m && m.lastDeferred;
        if (!o || Date.now() - new Date(o.at).getTime() > 12 * 3600 * 1000) { return null; }
        if (o.kind === "ran") { return "The waiting refresh started at " + fmtTime(o.at) + "."; }
        if (o.kind === "skipped") { return "The waiting refresh was not needed: the library was refreshed " + how(o.refreshTrigger) + " at " + fmtTime(o.refreshAt) + ", after it was asked for, so it already has your changes."; }
        if (o.kind === "cancelled") { return "The waiting refresh was cancelled."; }
        if (o.kind === "failed") { return "The waiting refresh could not start" + (o.reason ? ": " + o.reason : "") + ". Press Refresh now when it is available."; }
        return null;
    }

    /** What a person needs before pressing the button: what the library already holds, and when new changes will appear. */
    function renderManual() {
        window.clearTimeout(lockTimer);
        if (!manualEl) { return; }
        manualEl.textContent = "";
        var m = state.manual;
        if (deferRow) { deferRow.hidden = true; }
        if (!m) { return; }
        var locked = isLocked();
        if (state.wasLocked && !locked && m.allowedNow) {
            state.openedAnnounce = true;
            runStatusEl.textContent = "Refresh now is available again.";
        }
        state.wasLocked = locked;
        if (runButton && !state.active && !state.awaiting) { runButton.disabled = locked || !state.canWrite; }
        var tipText1 = locked ? "Locked to protect the performance of this server. Available again at " + fmtTime(m.nextAllowedAt) + " (in " + fmtWait(state.unlockAt - Date.now()) + ")."
                : "Refresh the library now, using the settings you saved. Save first if you changed anything.";
        tipText(runTip, runWrap, tipText1);
        if (!m.limited) {
            manualEl.appendChild(el("p", { "class": "dept-help" }, "Refresh now is not limited on this server (this is for local development)."));
            return;
        }
        var waitingRefresh = m.deferred && m.deferred.pending ? m.deferred : null;
        var box = el("div", { "class": locked ? "dept-note dept-note--locked" : "dept-note" });
        if (locked) {
            box.appendChild(el("p", {}, m.lastRefresh
                ? "The library was refreshed recently, so it already has every change made up to " + fmtTime(m.lastRefresh.at) + " (" + who(m.lastRefresh) + ")."
                : "A refresh was started recently."));
            var left = state.unlockAt - Date.now();
            var again = "Refresh now is available again at " + fmtTime(m.nextAllowedAt) + " (in " + fmtWait(left) + ").";
            var auto = m.nextScheduledAt ? new Date(m.nextScheduledAt).getTime() : 0;
            var text;
            if (auto && auto < Date.now() + left) {
                text = "Changes you make now will appear in the next automatic refresh at " + fmtTime(m.nextScheduledAt) + " (in " + fmtWait(auto - Date.now()) + "). " + again;
            } else if (auto) {
                text = "Changes you make now will appear when Refresh now is available again at " + fmtTime(m.nextAllowedAt) + " (in " + fmtWait(left) + "), or in the automatic refresh at " + fmtTime(m.nextScheduledAt) + " if you do not use it.";
            } else {
                text = "Changes you make now will appear when Refresh now is available again at " + fmtTime(m.nextAllowedAt) + " (in " + fmtWait(left) + "). The automatic refresh is off, so nothing refreshes by itself before then.";
            }
            box.appendChild(el("p", {}, text));
            box.appendChild(el("p", { "class": "dept-help" }, "Refresh now can be used once every " + fmtInterval(m.minIntervalMinutes) + ", to protect the performance of this server. Times are in your time zone."));
            lockTimer = window.setTimeout(function () {
                // while a refresh is waiting, look at the server too: someone else may have cancelled it
                if (Date.now() >= state.unlockAt || waitingRefresh) { refreshStatus(); } else { renderManual(); }
            }, Math.min(30000, Math.max(1000, left)));
        } else {
            box.appendChild(el("p", {}, "Refresh now can be used once every " + fmtInterval(m.minIntervalMinutes) + ", to protect the performance of this server."));
            if (m.lastRefresh) {
                box.appendChild(el("p", { "class": "dept-help" }, "The library was last refreshed at " + fmtTime(m.lastRefresh.at) + " (" + who(m.lastRefresh) + ")."));
            }
            if (waitingRefresh) {
                // it is due: the server starts it within seconds
                lockTimer = window.setTimeout(refreshStatus, 4000);
            }
        }
        if (waitingRefresh) {
            var due = locked ? fmtTime(m.nextAllowedAt) + " (in " + fmtWait(state.unlockAt - Date.now()) + ")" : "now";
            var line = waitingRefresh.overdue
                ? "A refresh asked for by " + (waitingRefresh.by || "someone") + " was due at " + fmtTime(waitingRefresh.runAt) + " and has not started. Cancel it and ask again, or press Refresh now."
                : "A refresh asked for by " + (waitingRefresh.by || "someone") + " is waiting. It will start by itself at " + due + ", unless a refresh runs before then, and it will have every change made until it was asked for.";
            box.appendChild(el("p", {}, line));
        }
        var outcome = waitingRefresh ? null : outcomeText(m);
        if (outcome) { box.appendChild(el("p", { "class": "dept-help" }, outcome)); }
        manualEl.appendChild(box);
        // the buttons live outside the note, so they keep their listeners when the note is drawn again
        if (deferRow) {
            deferButton.hidden = !(locked && !waitingRefresh) || !state.canWrite;
            deferHelp.hidden = deferButton.hidden;
            cancelButton.hidden = !waitingRefresh || !state.canWrite;
            deferRow.hidden = deferButton.hidden && cancelButton.hidden;
        }
    }

    function deferRefresh() {
        deferButton.disabled = true;
        post(API + ".defer.json", {}).then(function (r) {
            deferButton.disabled = false;
            if (r.body && r.body.manualRefresh) { setManual(r.body.manualRefresh); }
            if (r.status === 200) { runStatusEl.textContent = "A refresh will start by itself when Refresh now opens."; }
            else { runStatusEl.textContent = (r.body && r.body.error) ? r.body.error.split(". ")[0] + "." : "The refresh was not queued."; }
        }).catch(function () { deferButton.disabled = false; runStatusEl.textContent = "The refresh was not queued. We could not reach the server."; });
    }

    function cancelDeferred() {
        cancelButton.disabled = true;
        post(API + ".defer-cancel.json", {}).then(function (r) {
            cancelButton.disabled = false;
            if (r.body && r.body.manualRefresh) { setManual(r.body.manualRefresh); }
            runStatusEl.textContent = r.status === 200 ? "The waiting refresh was cancelled." : ((r.body && r.body.error) || "It was not cancelled.");
        }).catch(function () { cancelButton.disabled = false; runStatusEl.textContent = "It was not cancelled. We could not reach the server."; });
    }

    function refreshStatus() {
        window.clearTimeout(statusTimer);
        get(API + ".status.json").then(function (r) {
            var b = r.body;
            var newest = b.runs && b.runs[0] ? b.runs[0].id : null;
            state.active = b.active || null;
            // A run that was just started is not in the status for about a second on some platforms (seen on AEM 6.5 LTS): the
            // status then shows nothing active and the previous run on top. Keep looking until the new run shows up.
            var waiting = state.awaiting;
            if (waiting && (state.active || newest !== waiting.after || Date.now() > waiting.until)) { state.awaiting = waiting = null; }
            state.lastRunId = newest;
            setManual(b.manualRefresh);
            state.hasRun = (b.runs || []).some(function (run) { return run.state === "SUCCEEDED" || run.state === "KEPT_PREVIOUS"; });
            updateDirty();
            stopButton.hidden = !state.active;
            runButton.disabled = !!state.active || !!waiting || !state.canWrite || isLocked();
            if (state.active || waiting) {
                runStatusEl.textContent = !state.active ? "Starting…" : state.active.state === "ACTIVE" ? "Refreshing…" : "Waiting for its turn…";
                statusTimer = window.setTimeout(refreshStatus, state.active ? 3000 : 1000);
            } else if (isLocked()) {
                runStatusEl.textContent = "Refresh now is locked for now.";
            } else {
                // the line that tells a person (and a screen reader) the button is open again stays until they press it
                runStatusEl.textContent = (state.openedAnnounce ? "Refresh now is available again. " : "") + (b.scheduled ? "The automatic refresh is on." : "");
            }
            renderRuns(b.runs);
        }).catch(function () { runStatusEl.textContent = "We could not load the status."; });
    }

    /** After a run was queued: look at the status until that run appears (for up to 30 seconds), then until it ends. */
    function trackNewRun() {
        state.awaiting = { after: state.lastRunId || null, until: Date.now() + 30000 };
        refreshStatus();
    }

    function runNow() {
        state.openedAnnounce = false;
        runStatusEl.textContent = "Starting…";
        post(API + ".run.json", {}).then(function (r) {
            if (r.status === 200) { trackNewRun(); }
            else if (r.status === 429 && r.body && r.body.manualRefresh) {
                // another person, or another tab, used it first: show what the library holds and when new changes appear
                setManual(r.body.manualRefresh);
                runButton.disabled = true;
                runStatusEl.textContent = "Refresh now is locked for now.";
            } else { runStatusEl.textContent = (r.body && r.body.error) || "Not started."; }
        }).catch(function () { runStatusEl.textContent = "Not started. We could not reach the server."; });
    }

    function stopRun() {
        if (state.active) { post(API + ".stop.json", { jobId: state.active.jobId }).then(refreshStatus); }
    }

    function buildRefreshSection() {
        runButton = button("dept-run", "Refresh now", "primary");
        stopButton = button("dept-stop", "Stop", "secondary");
        stopButton.hidden = true;
        runStatusEl = el("span", { id: "dept-run-status", role: "status", "class": "dept-status" });
        runsEl = el("div", { id: "dept-runs" });
        refreshEl.appendChild(el("h2", {}, "Refresh now"));
        refreshEl.appendChild(el("p", { "class": "dept-help" }, "A refresh reads your projects and rebuilds the library with the settings you saved, so press Save first. When publishing is on, the result is also sent to the Publish servers. Only one refresh runs at a time."));
        var actions = el("div", { "class": "dept-actions" });
        actions.appendChild(runButton);
        actions.appendChild(stopButton);
        actions.appendChild(runStatusEl);
        runWrap = wrapForTip(runButton);
        runTip = tip(runWrap, "Refresh the library now, using the settings you saved. Save first if you changed anything.", "bottom");
        manualEl = el("div", { id: "dept-manual-info", "class": "dept-manual-info" });
        tip(stopButton, "Stop the refresh that is running. The old library stays.", "bottom");
        refreshEl.appendChild(actions);
        refreshEl.appendChild(manualEl);
        deferRow = el("div", { "class": "dept-actions dept-actions--defer", hidden: "" });
        deferButton = button("dept-defer", "Refresh when available", "secondary");
        cancelButton = button("dept-defer-cancel", "Cancel the waiting refresh", "secondary");
        deferHelp = el("span", { "class": "dept-help" }, "Starts one refresh by itself when Refresh now opens. You do not have to come back.");
        deferButton.hidden = true;
        cancelButton.hidden = true;
        deferHelp.hidden = true;
        deferRow.appendChild(deferButton);
        deferRow.appendChild(cancelButton);
        deferRow.appendChild(deferHelp);
        tip(deferButton, "Start one refresh by itself when Refresh now opens. It is dropped if a refresh runs before then, and it uses the one refresh the limit allows.", "bottom");
        tip(cancelButton, "Withdraw the waiting refresh. Nothing starts by itself.", "bottom");
        deferButton.addEventListener("click", deferRefresh);
        cancelButton.addEventListener("click", cancelDeferred);
        refreshEl.appendChild(deferRow);
        refreshEl.appendChild(runsEl);
        runButton.addEventListener("click", runNow);
        stopButton.addEventListener("click", stopRun);
    }

    // --------------------------------------------------------------------- page template

    var templateEl, templateButton, templateMsg, templateNote, templateResult;

    var TEMPLATE_WARNING = [
        "This replaces the structure of the library page (the top, the library and the footer) and the settings of the top and the footer with the latest version.",
        "We keep: the page policy (your own client libraries), whether the template is switched on, and any policies you added yourself.",
        "A copy of the current template is saved first.",
        "If publishing is on, the template and the library page are also sent to the Publish servers, together with any change on the page that is not published yet."
    ];

    function templateText(b) {
        if (!b.exists) { return "The page template is not on this server yet. Update it to install it."; }
        if (b.upToDate) { return "Your page template is up to date."; }
        return "A newer page template is available. Update it so the library page gets the latest top and footer areas.";
    }

    function loadTemplate() {
        if (!templateEl) { return; }
        get(API + ".template.json").then(function (r) {
            var b = r.body || {};
            templateMsg.textContent = templateText(b);
            templateButton.hidden = !!b.upToDate;
            templateButton.disabled = !b.canUpdate;
            templateNote.textContent = b.canUpdate || b.upToDate ? "" : "You do not have permission to change the page template.";
        }).catch(function () { templateMsg.textContent = "We could not check the page template."; });
    }

    /** Asks first: a Coral dialog (focus is trapped and Escape closes it), or the browser's own question without Coral. */
    function confirmTemplate(onYes) {
        if (!(window.Coral && window.Coral.Dialog && window.Coral.Button)) {
            if (window.confirm("Update the page template?\n\n" + TEMPLATE_WARNING.join("\n\n"))) { onYes(); }
            return;
        }
        var dlg = new window.Coral.Dialog();
        dlg.id = "dept-template-dialog";
        dlg.header.textContent = "Update the page template?";
        TEMPLATE_WARNING.forEach(function (line) { dlg.content.appendChild(el("p", {}, line)); });
        var cancel = new window.Coral.Button();
        cancel.label.textContent = "Cancel";
        cancel.setAttribute("coral-close", "");
        var ok = new window.Coral.Button();
        ok.variant = "primary";
        ok.label.textContent = "Update template";
        ok.addEventListener("click", function () { dlg.hide(); onYes(); });
        dlg.footer.appendChild(cancel);
        dlg.footer.appendChild(ok);
        dlg.addEventListener("coral-overlay:close", function () { window.setTimeout(function () { if (dlg.parentNode) { dlg.parentNode.removeChild(dlg); } }, 300); });
        document.body.appendChild(dlg);
        dlg.show();
    }

    function listOf(title, items, cls) {
        if (!items || !items.length) { return null; }
        var box = el("div", { "class": cls || "dept-help" });
        box.appendChild(el("strong", {}, title));
        var ul = el("ul");
        items.forEach(function (t) { ul.appendChild(el("li", {}, t)); });
        box.appendChild(ul);
        return box;
    }

    function updateTemplate() {
        templateButton.disabled = true;
        templateResult.textContent = "";
        templateMsg.textContent = "Updating…";
        post(API + ".update-template.json", {}).then(function (r) {
            var b = r.body || {};
            if (r.status !== 200) {
                // shown in the result area, which loadTemplate does not rewrite
                templateResult.appendChild(el("p", { "class": "dept-status dept-status--error" }, b.error || "The template was not updated."));
                loadTemplate();
                return;
            }
            templateResult.appendChild(el("p", {}, "Done. The page template is now version " + b.to + "." + (b.backup ? " A copy of the old one is saved in " + b.backup + "." : "")));
            var replaced = listOf("Updated", b.replaced), kept = listOf("Kept as it was", b.kept);
            if (replaced) { templateResult.appendChild(replaced); }
            if (kept) { templateResult.appendChild(kept); }
            templateResult.appendChild(el("p", { "class": "dept-help" }, b.followUp
                ? "The library page is getting its new areas now, and is sent to Publish if publishing is on. The Refresh & publish tab shows when it is done."
                : "Save your settings and press Refresh now on the Refresh & publish tab to give the library page its new areas."));
            if (b.followUp) { trackNewRun(); }
            loadTemplate();
        }).catch(function () {
            templateResult.appendChild(el("p", { "class": "dept-status dept-status--error" }, "The template was not updated. We could not reach the server."));
            loadTemplate();
        });
    }

    function buildTemplateSection() {
        templateEl = document.getElementById("dept-template");
        if (!templateEl) { return; }
        templateEl.appendChild(el("h2", {}, "Page template"));
        templateEl.appendChild(el("p", { "class": "dept-help" }, "The template gives the library page its structure: the top, the library and the footer. A new version of the add-on can change it, but installing a new version never changes a template that already exists. When a newer one is available, update it here."));
        templateMsg = el("p", { id: "dept-template-msg", role: "status", "class": "dept-status" }, "Checking the page template…");
        templateNote = el("p", { "class": "dept-help" });
        templateButton = button("dept-template-update", "Update template", "secondary");
        templateButton.hidden = true;
        templateResult = el("div", { id: "dept-template-result", role: "status", "aria-live": "polite" });
        templateEl.appendChild(templateMsg);
        var actions = el("div", { "class": "dept-actions" });
        actions.appendChild(templateButton);
        templateEl.appendChild(actions);
        templateEl.appendChild(templateNote);
        templateEl.appendChild(templateResult);
        tip(wrapForTip(templateButton), "Bring the page template up to the latest version. You are asked to confirm first, and a copy of the old one is saved.", "bottom");
        templateButton.addEventListener("click", function () { confirmTemplate(updateTemplate); });
    }

    // ---------------------------------------------------------------------- manual

    function loadManual() {
        var box = document.getElementById("dept-manual");
        if (!box) { return; }
        get(API + ".manual.json").then(function (r) {
            var html = r.body && r.body.html;
            if (html) { box.innerHTML = html; } else { box.textContent = "The manual could not be loaded."; }
        }).catch(function () { box.textContent = "The manual could not be loaded."; });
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
        tabview = document.getElementById("dept-tabs");
        actionBar = saveButton.closest(".dept-actionbar");
        if (actionBar) {
            actionBar.setAttribute("role", "region");
            actionBar.setAttribute("aria-label", "Save settings");
            dirtyEl = el("span", { id: "dept-dirty", "class": "dept-dirty", hidden: "" }, "Unsaved changes");
            statusEl.parentNode.insertBefore(dirtyEl, statusEl);
            openEl = el("a", { id: "dept-open", "class": "dept-open", target: "_blank", rel: "noopener", hidden: "" }, "Open the library");
            openEl.appendChild(el("span", { "class": "dept-sr" }, " (opens in a new tab)"));
            actionBar.appendChild(openEl);
        }
        statusEl.setAttribute("role", "status");
        statusEl.setAttribute("aria-live", "polite");
        buildRefreshSection();
        buildTemplateSection();
        loadTemplate();
        loadManual();
        form.addEventListener("submit", function (e) { e.preventDefault(); e.stopPropagation(); }, true);
        saveButton.addEventListener("click", save);
        state.saveWrap = wrapForTip(saveButton);
        state.saveTip = tip(state.saveWrap, "Save these settings. They are checked first. Shortcut: Ctrl+S (Cmd+S on a Mac).", "top");
        var tabTips = function () { tabs().forEach(function (t, i) { if (TAB_TIPS[i]) { tip(t, TAB_TIPS[i], "bottom"); } }); };
        if (window.Coral && window.Coral.commons && tabview) { window.Coral.commons.ready(tabview, tabTips); } else { tabTips(); }
        var cron = field("./scheduleCron");
        if (cron) { cron.addEventListener("input", previewSchedule); }
        // Validate as the form is edited. Granite and Coral fire these when a value, a tag or a multifield item changes.
        ["input", "change", "coral-collection:add", "coral-collection:remove"].forEach(function (name) {
            form.addEventListener(name, function () { state.touched = true; scheduleValidate(); }, true);
        });
        onProjectEvents();
        if (tabview) {
            tabview.addEventListener("coral-tablist:change", syncBar);
            tabview.addEventListener("click", function () { window.setTimeout(syncBar, 0); });
        }
        syncBar();
        document.addEventListener("keydown", function (e) {
            if ((e.ctrlKey || e.metaKey) && !e.shiftKey && !e.altKey && String(e.key).toLowerCase() === "s" && actionBar && !actionBar.hidden) {
                e.preventDefault();
                if (!saveButton.disabled) { save(); }
            }
        });
        window.addEventListener("beforeunload", function (e) {
            if (isDirty()) { e.preventDefault(); e.returnValue = ""; }
        });
        get(API + ".settings.json").then(function (r) {
            var b = r.body;
            state.canWrite = !!b.canWrite;
            state.version = b.settings ? b.settings.version : 0;
            showSavedChoices(b.settings);
            if (!state.canWrite) {
                document.getElementById("dept-readonly").hidden = false;
                saveButton.disabled = true;
                updateSaveTip();
            }
            if (state.version === 0) {
                setStatus("Nothing is saved yet. Add a project, then press Save.", false);
            } else {
                // show the state of what is saved, and the resolution of each project, without changing any value
                var mf = projectsField();
                if (mf && mf.items) {
                    mf.items.getAll().forEach(function (item) { item.setAttribute("data-dept-edited", "true"); resolveProject(item, false); });
                }
                validateNow();
            }
            previewSchedule();
            refreshStatus();
            window.setTimeout(takeBaseline, 800); // after Granite and the folder checks have filled the form
        }).catch(function () { setStatus("This page could not load. Reload it and try again.", true); });
    }

    if (document.readyState === "loading") { document.addEventListener("DOMContentLoaded", start); } else { start(); }
})(window, document);
