/*
 * The "Settings" tab: how long reports are kept and who is emailed a summary, with a few facts of this environment. The
 * server checks every change and says what is wrong under the field, and under each address. Nothing is saved until Save,
 * and a save never silently replaces what someone else saved meanwhile.
 */
(function (window, document) {
    "use strict";

    var audit = window.DeptAudit;
    var el = audit.el, clear = audit.clear, show = audit.show;

    var root, ui = {}, saved = null, form = null, checked = null, sequence = 0, timer = null, saving = false;

    function copy(settings) {
        return { keepRuns: String(settings.keepRuns), keepDays: String(settings.keepDays), emailEnabled: settings.emailEnabled === true,
            emailRecipients: (settings.emailRecipients || []).slice() };
    }

    function dirty() { return Boolean(form) && JSON.stringify(form) !== JSON.stringify(copy(saved.settings)); }

    function parameters() {
        return audit.params({ version: saved.version, keepRuns: form.keepRuns, keepDays: form.keepDays, emailEnabled: form.emailEnabled,
            emailRecipients: form.emailRecipients.join("\n") });
    }

    function message(node, text, tone) {
        clear(node);
        if (text) { audit.add(node, [audit.icon("alert", "XS"), el("span", {}, text)]); }
        node.className = "dept-audit-message dept-audit-message--" + (tone || "error");
        show(node, Boolean(text));
    }

    function panel(title, content) {
        var id = audit.id("settings");
        return el("section", { "class": "dept-audit-panel", "aria-labelledby": id }, [el("div", { "class": "dept-audit-panel-head" },
            el("h2", { id: id }, title)), content]);
    }

    // ------------------------------------------------------------- retention

    function number(key, label, tip, unit, min, max) {
        var labelId = audit.id(key);
        var errorId = labelId + "-error";
        // no min and max on the control: AEM would add its own message over the one the server gives under the field
        var control = new window.Coral.NumberInput();
        control.step = 1;
        control.setAttribute("labelledby", labelId);
        control.value = form[key];
        var error = el("p", { id: errorId, role: "alert", hidden: "hidden" });
        function input() { return control.querySelector("input"); }
        function read() {
            var raw = input() ? input().value.trim() : String(control.value);
            if (raw === form[key]) { return; }
            form[key] = raw;
            changed();
        }
        control.addEventListener("input", read);
        control.addEventListener("change", function () {
            var raw = String(control.value);
            if (raw !== form[key]) { form[key] = raw; changed(); }
        });
        window.Coral.commons.ready(control, function () {
            if (input()) {
                input().setAttribute("aria-label", label);
                input().setAttribute("aria-describedby", errorId + " " + labelId + "-unit");
            }
        });
        ui[key] = { control: control, error: function (text) { message(error, text); control.invalid = Boolean(text); }, input: input };
        return el("div", { "class": "dept-audit-number" }, [
            el("div", { "class": "dept-audit-subhead" }, [el("span", { id: labelId, "class": "dept-audit-label" }, label), audit.help(tip)]),
            el("div", { "class": "dept-audit-number-line" }, [control, el("span", { id: labelId + "-unit", "class": "dept-audit-sub" }, unit + " · " + min + " to " + max)]),
            error]);
    }

    // ------------------------------------------------------------- recipients

    function states() {
        var map = {};
        (checked && checked.recipients || []).forEach(function (r) {
            // the same address twice: the problem wins
            if (!map[r.address] || r.state !== "ok") { map[r.address] = r; }
        });
        return map;
    }

    /** Takes one address or a pasted list; of "Name <address>" only the address is kept. */
    function addAddresses(text) {
        var named = text.indexOf("<") >= 0;
        var found = String(text).split(/[\s,;<>]+/).filter(function (a) { return a && (!named || a.indexOf("@") >= 0); });
        if (!found.length) { return false; }
        found.forEach(function (a) { form.emailRecipients.push(a); });
        changed();
        return true;
    }

    function commitTyped() {
        var text = ui.address.value.trim();
        if (text && addAddresses(text)) { ui.address.value = ""; suggestDomains(); }
    }

    function suggestDomains() {
        var domains = saved.email.allowedDomains || [];
        var typed = ui.address.value.trim();
        var at = typed.indexOf("@");
        var local = at >= 0 ? typed.slice(0, at) : typed;
        var part = at >= 0 ? typed.slice(at + 1).toLowerCase() : "";
        var matching = domains.filter(function (d) { return d.indexOf(part) === 0 && d !== part; });
        audit.redraw(ui.domains, JSON.stringify([domains, local, matching]), function (box) {
            if (!domains.length) { return; }
            var offered = (local ? matching : domains).slice(0, 6);
            if (!offered.length) { return; }
            box.appendChild(el("span", { "class": "dept-audit-suggest-label" }, local ? "Complete with" : "Allowed domains"));
            offered.forEach(function (domain) {
                var text = local ? local + "@" + domain : "@" + domain;
                var button = el("button", { type: "button", "class": "dept-audit-chip dept-audit-chip--domain",
                    "aria-label": local ? "Add " + text : "Allowed domain " + domain + ". Type a name, then choose it to complete the address." },
                    el("span", { "class": "dept-audit-chip-path" }, text));
                // before the field loses the focus, which would add what is half typed
                button.addEventListener("mousedown", function (e) { e.preventDefault(); });
                button.addEventListener("click", function () {
                    if (local) {
                        ui.address.value = "";
                        addAddresses(text);
                    } else {
                        ui.address.value = text;
                        ui.address.setSelectionRange(0, 0);
                    }
                    ui.address.focus();
                    suggestDomains();
                });
                box.appendChild(button);
            });
        });
    }

    function drawRecipients() {
        var known = states();
        audit.redraw(ui.chips, JSON.stringify([form.emailRecipients, form.emailRecipients.map(function (a) { return known[a] && known[a].state; })]), function (box) {
            form.emailRecipients.forEach(function (address, i) {
                var state = known[address] ? known[address].state : "ok";
                var remove = el("button", { type: "button", "class": "dept-audit-address-remove", "aria-label": "Remove " + address }, audit.icon("close", "XS"));
                remove.addEventListener("click", function () {
                    form.emailRecipients.splice(i, 1);
                    changed();
                    ui.address.focus();
                });
                box.appendChild(el("li", { "class": "dept-audit-address is-" + state, title: known[address] ? known[address].message : null }, [
                    state === "ok" ? null : audit.icon("alert", "XS"), el("span", {}, address),
                    state === "ok" ? null : el("span", { "class": "dept-audit-sr" }, state === "error" ? " (has an error)" : " (has a warning)"), remove]));
            });
        });
        var problems = [];
        var seen = {};
        (checked && checked.recipients || []).forEach(function (r) {
            if (r.state !== "ok" && !seen[r.message]) { seen[r.message] = true; problems.push(r); }
        });
        audit.redraw(ui.addressProblems, JSON.stringify(problems), function (box) {
            problems.forEach(function (p) {
                box.appendChild(el("li", { "class": "dept-audit-message dept-audit-message--" + p.state }, [audit.icon("alert", "XS"), el("span", {}, p.message)]));
            });
        });
    }

    function emailPanel() {
        var email = saved.email;
        var enabled = new window.Coral.Switch();
        enabled.checked = form.emailEnabled;
        var words = "Email a summary when a run finishes";
        // the switch of AEM 6.5 has no place for a label of its own: the words then stand beside it
        var beside = null;
        if (enabled.label) {
            enabled.label.textContent = words;
        } else {
            enabled.setAttribute("aria-label", words);
            var input = enabled.querySelector("input");
            if (input) { input.setAttribute("aria-label", words); }
            beside = el("span", { "class": "dept-audit-switch-label", "aria-hidden": "true" }, words);
        }
        enabled.addEventListener("change", function () {
            form.emailEnabled = enabled.checked;
            changed();
        });
        ui.enabled = enabled;
        ui.enabledError = el("p", { role: "alert", hidden: "hidden" });
        var setup = email.ready ? null : audit.notice("warning", "Email is not set up on this environment",
            [el("ul", {}, (email.problems || []).map(function (p) { return el("li", {}, p); })),
                el("span", {}, "An AEM administrator can set this up. You can keep addresses here for later.")]);
        var labelId = audit.id("recipients");
        ui.chips = el("ul", { "class": "dept-audit-addresses", "aria-labelledby": labelId });
        ui.address = new window.Coral.Textfield();
        ui.address.setAttribute("type", "text");
        ui.address.setAttribute("inputmode", "email");
        ui.address.setAttribute("autocomplete", "off");
        ui.address.setAttribute("aria-label", "Add recipient email address");
        ui.address.setAttribute("placeholder", email.allowedDomains && email.allowedDomains.length ? "name@" + email.allowedDomains[0] : "name@example.com");
        ui.address.classList.add("dept-audit-address-input");
        ui.address.addEventListener("keydown", function (e) {
            if (e.key === "Enter" || e.key === "," || e.key === ";") {
                e.preventDefault();
                commitTyped();
            }
        });
        ui.address.addEventListener("paste", function (e) {
            var text = (e.clipboardData || window.clipboardData).getData("text");
            if (/[\s,;]/.test(text.trim())) {
                e.preventDefault();
                addAddresses(text);
            }
        });
        ui.address.addEventListener("input", suggestDomains);
        ui.address.addEventListener("blur", commitTyped);
        var add = audit.button({ label: "Add", variant: "secondary", name: "Add this address", onClick: function () { commitTyped(); ui.address.focus(); } });
        ui.addressProblems = el("ul", { "class": "dept-audit-address-problems", role: "alert" });
        ui.recipientError = el("p", { role: "alert", hidden: "hidden" });
        ui.domains = el("div", { "class": "dept-audit-suggest" });
        return panel("Email summary", [
            setup,
            el("div", { "class": "dept-audit-switch" }, [enabled, beside, audit.help(audit.TIPS.emailEnabled)].filter(Boolean)),
            ui.enabledError,
            el("div", { "class": "dept-audit-subhead" }, [el("span", { id: labelId, "class": "dept-audit-label" }, "Recipients"),
                audit.help("Up to " + saved.limits.maxRecipients + " addresses. " + audit.TIPS.recipients)]),
            ui.chips, el("div", { "class": "dept-audit-address-line" }, [ui.address, add]), ui.domains, ui.addressProblems, ui.recipientError]);
    }

    function environment(e) {
        var storage = e.storage;
        var size = function (bytes) {
            return bytes < 1048576 ? audit.number(Math.ceil(bytes / 1024)) + " KB" : audit.number(bytes / 1048576) + " MB";
        };
        var facts = [
            /* an Author without run mode prod gets the limit and the hours of a non-production environment */
            ["Run mode prod", e.production ? "Yes: this is a production Author" : "No: the limits of a non-production Author apply"],
            ["Run limit", e.limit],
            ["Runs left now", e.runsLeft + (e.runsLeft === 0 && e.nextAllowedAt ? " (next from " + audit.when(e.nextAllowedAt) + ")" : "")],
            ["Scheduled runs start", e.scheduleHours],
            ["Storage used", storage ? size(storage.bytes) + " of " + size(storage.limitBytes) + (storage.overLimit ? " (over the limit)" : "") : "Not measured yet"]];
        var repeating = e.repeating || [];
        if (!repeating.length) {
            facts.push(["Repeating audits", e.repeatingAllowed ? "None set up" : "Not on production"]);
        }
        return panel("This environment", [el("dl", { "class": "dept-audit-tiles dept-audit-tiles--facts" }, facts.map(function (f) {
            return el("div", { "class": "dept-audit-tile" }, [el("dt", {}, f[0]), el("dd", {}, f[1])]);
        })), repeating.length ? repeats(repeating) : null]);
    }

    /** The audits the configuration starts by itself: set by a developer, so only shown here. */
    function repeats(list) {
        return el("div", { "class": "dept-audit-repeating" }, [
            el("div", { "class": "dept-audit-subhead" }, [el("span", { "class": "dept-audit-label" }, "Repeating audits"),
                audit.help("Set up in the OSGi configuration of this environment. They count towards the run limit.")]),
            audit.table("Repeating audits", ["Name", "Projects", "Next start"], list.map(function (r) {
                return [r.name, (r.projects || []).join(", "), r.problem
                    ? el("span", { "class": "dept-audit-sub dept-audit-sub--error" }, "Will not start: " + r.problem)
                    : r.nextStart ? audit.when(r.nextStart) : "Not scheduled"];
            }))]);
    }

    // ------------------------------------------------------------- the form, checking and saving

    function issue(field) {
        var found = (checked && checked.issues || []).filter(function (i) { return i.field === field; });
        return found.length ? found[0] : null;
    }

    function markTab(unsaved) {
        var tab = audit.tabOf("dept-audit-tab-settings");
        var label = tab && tab.querySelector("coral-tab-label");
        if (!label) { return; }
        tab.classList.toggle("dept-audit-tab--unsaved", unsaved);
        audit.all(label, ".dept-audit-sr").forEach(function (n) { n.remove(); });
        if (unsaved) { label.appendChild(el("span", { "class": "dept-audit-sr" }, ", unsaved changes")); }
    }

    function render() {
        var changedNow = dirty();
        var current = checked && checked.sent === parameters().toString();
        ["keepRuns", "keepDays"].forEach(function (key) {
            var found = issue(key);
            ui[key].error(found ? found.message : "");
        });
        message(ui.enabledError, issue("emailEnabled") ? issue("emailEnabled").message : "");
        drawRecipients();
        // problems of the list as a whole; those of one address are listed above
        var list = (checked && checked.issues || []).filter(function (i) {
            return i.field === "emailRecipients" && (i.code === "required" || i.code === "too-many" || (i.code === "not-allowed" && !(saved.email.allowedDomains || []).length));
        })[0];
        message(ui.recipientError, list ? list.message : "");
        ui.enabled.disabled = !saved.email.ready && !form.emailEnabled;
        var wrong = checked ? checked.issues.length : 0;
        var typed = saved.lastModifiedBy ? "Last saved by " + saved.lastModifiedBy + (saved.lastModified ? " on " + audit.when(saved.lastModified) : "")
            : "These are the defaults.";
        var tone = "", icon = null, text = typed;
        if (saving) {
            text = "Saving…";
        } else if (changedNow && current && wrong) {
            tone = "is-error";
            icon = "alert";
            text = audit.count(wrong, "thing to fix", "things to fix") + " before saving";
        } else if (changedNow) {
            icon = "infoCircle";
            text = "Unsaved changes";
        } else if (ui.justSaved) {
            tone = "is-success";
            icon = "checkCircle";
            text = ui.justSaved;
        }
        audit.redraw(ui.status, tone + text, function (box) {
            box.className = "dept-audit-foot-title " + tone;
            audit.add(box, [icon ? audit.icon(icon, "S") : null, el("span", {}, text)]);
        });
        ui.save.disabled = saving || !changedNow || !current || wrong > 0;
        ui.discard.disabled = saving || !changedNow;
        markTab(changedNow);
    }

    function check() {
        var mine = ++sequence;
        var data = parameters();
        var sent = data.toString();
        audit.post("check", data).then(function (result) {
            if (mine !== sequence || audit.refused(result)) { return; }
            if (result.status !== 200) { alert_("error", "The settings could not be checked", audit.problem(result), retry()); return; }
            checked = result.body;
            checked.sent = sent;
            render();
        }).catch(function () { if (mine === sequence) { alert_("error", "The settings could not be checked", audit.UNREACHABLE, retry()); } });
    }

    function retry() { return audit.button({ label: "Try again", onClick: function () { clear(ui.alert); check(); } }); }

    function changed() {
        ui.justSaved = "";
        clear(ui.alert);
        render();
        window.clearTimeout(timer);
        sequence += 1;
        timer = window.setTimeout(check, 300);
    }

    function alert_(tone, title, text, actions) {
        clear(ui.alert);
        ui.alert.appendChild(audit.notice(tone, title, text, actions));
        ui.alert.scrollIntoView({ block: "nearest" });
    }

    function conflict(words) {
        var latest = audit.button({ label: "Load latest", onClick: function () { load(); } });
        var mine = audit.button({ label: "Save mine over them", variant: "warning", onClick: function () {
            audit.get("settings").then(function (result) {
                if (audit.refused(result) || result.status !== 200) { return; }
                saved = result.body;
                clear(ui.alert);
                save();
            }).catch(function () { alert_("error", "Not saved", audit.UNREACHABLE); });
        } });
        alert_("warning", "Changed by someone else", words, [latest, mine]);
    }

    function save() {
        saving = true;
        render();
        audit.post("save", parameters()).then(function (result) {
            if (audit.refused(result)) { return; }
            saving = false;
            if (result.status === 200) {
                saved.version = result.body.version;
                saved.lastModifiedBy = result.body.lastModifiedBy;
                saved.lastModified = result.body.lastModified;
                saved.settings = { keepRuns: Number(form.keepRuns), keepDays: Number(form.keepDays), emailEnabled: form.emailEnabled,
                    emailRecipients: form.emailRecipients.slice() };
                form = copy(saved.settings);
                ui.justSaved = result.body.message;
                clear(ui.alert);
                render();
            } else if (result.status === 409) {
                render();
                conflict(audit.problem(result));
            } else {
                if (result.body && result.body.issues) {
                    checked = { issues: result.body.issues, recipients: checked ? checked.recipients : [], sent: parameters().toString() };
                }
                render();
                alert_("error", "Not saved", audit.problem(result));
            }
        }).catch(function () {
            saving = false;
            render();
            alert_("error", "Not saved", audit.UNREACHABLE);
        });
    }

    function draw() {
        form = copy(saved.settings);
        checked = null;
        clear(root);
        ui = {};
        ui.alert = el("div", { "class": "dept-audit-note", "aria-live": "polite" });
        ui.status = el("p", { role: "status" });
        ui.discard = audit.button({ label: "Discard", variant: "quiet", name: "Discard unsaved changes", onClick: function () { draw(); check(); } });
        ui.save = audit.button({ label: "Save settings", variant: "cta", onClick: save });
        ui.save.id = "dept-audit-save";
        var limits = saved.limits;
        audit.add(root, [ui.alert,
            panel("Keeping reports", [el("div", { "class": "dept-audit-numbers" }, [
                number("keepRuns", "Reports kept", audit.TIPS.keepRuns, "reports", limits.keepRunsMin, limits.keepRunsMax),
                number("keepDays", "Kept for at most", audit.TIPS.keepDays, "days", limits.keepDaysMin, limits.keepDaysMax)])]),
            emailPanel(),
            environment(saved.environment),
            el("div", { "class": "dept-audit-footer" }, el("div", { "class": "dept-audit-footer-inner" }, [
                el("div", { "class": "dept-audit-foot-body" }, ui.status), ui.discard, ui.save]))]);
        suggestDomains();
        render();
    }

    function load() {
        audit.get("settings").then(function (result) {
            if (audit.refused(result)) { return; }
            if (result.status !== 200) { failed(audit.problem(result)); return; }
            saved = result.body;
            draw();
            check();
        }).catch(function () { failed(audit.UNREACHABLE); });
    }

    function failed(words) {
        clear(root);
        root.appendChild(audit.empty("alert", "The settings could not be read", words, audit.button({ label: "Try again", onClick: load })));
    }

    audit.settings = {
        init: function () {
            root = audit.byId("dept-audit-settings");
            clear(root);
            root.appendChild(audit.loading("Reading the settings…"));
            window.addEventListener("beforeunload", function (e) {
                if (saved && form && dirty()) { e.preventDefault(); e.returnValue = ""; }
            });
            load();
        },
        /** Facts such as the runs left change with every run: read them again unless the person is editing. */
        refresh: function () { if (saved && !dirty() && !saving) { load(); } },
        isDirty: function () { return Boolean(saved && form && dirty()); }
    };
}(window, document));
