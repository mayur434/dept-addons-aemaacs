/*
 * One list of folders of a new run (site folders, or Experience Fragment folders): AEM's own path field with its picker for
 * each folder, what the server says about it right under it, the closest existing folders to use instead (one click), and
 * where a chosen project without a folder of its own name may live.
 */
(function (window, document) {
    "use strict";

    var audit = window.DeptAudit;
    var el = audit.el, clear = audit.clear, show = audit.show;
    var ICONS = { ok: "checkCircle", warning: "alert", error: "alert", pending: "clock", hint: "infoCircle" };

    /** AEM's path field, made like the one the page renders (hidden) so that its picker and suggestions come from AEM. */
    function pathField(blueprintId, name) {
        var blueprint = audit.byId(blueprintId);
        if (blueprint && !blueprint.matches("foundation-autocomplete")) { blueprint = blueprint.querySelector("foundation-autocomplete"); }
        if (!blueprint) { return null; }
        var field = el("foundation-autocomplete", { name: name, pickersrc: blueprint.getAttribute("pickersrc"), placeholder: blueprint.getAttribute("placeholder") });
        var suggestions = blueprint.querySelector("[foundation-autocomplete-suggestion]");
        if (suggestions) {
            field.appendChild(el("coral-overlay", { "foundation-autocomplete-suggestion": "", "class": "foundation-picker-buttonlist",
                "data-foundation-picker-buttonlist-src": suggestions.getAttribute("data-foundation-picker-buttonlist-src") }));
        }
        field.appendChild(el("coral-taglist", { "foundation-autocomplete-value": "", name: name }));
        return field;
    }

    /**
     * @param o {field (the server's name), blueprint, title, one (what a row is called), tip, placeholder, onChange, onMove}
     */
    audit.folderList = function (o) {
        var rows = [], missingShown = [];
        var headingId = audit.id("folders");
        var list = el("ul", { "class": "dept-audit-folders", "aria-labelledby": headingId });
        var missing = el("div", { "class": "dept-audit-missing" });
        var listError = el("p", { "class": "dept-audit-message dept-audit-message--error", role: "alert", hidden: "hidden" });
        var addButton = audit.button({ label: "Add folder", variant: "quiet", icon: "add", name: "Add a folder to " + o.title.toLowerCase(),
            onClick: function () {
                var row = add("", null);
                o.onChange(true);
                window.setTimeout(function () { if (row.input()) { row.input().focus(); } }, 60);
            } });
        var root = el("div", { "class": "dept-audit-folderblock" }, [
            el("div", { "class": "dept-audit-subhead" }, [el("h3", { id: headingId }, o.title), audit.help(o.tip)]),
            list, listError, missing, addButton]);

        function status(row, state, message) {
            clear(row.status);
            row.status.className = "dept-audit-message dept-audit-message--" + state;
            if (message) { audit.add(row.status, [audit.icon(ICONS[state], "XS"), el("span", {}, message)]); }
            row.node.classList.toggle("is-invalid", state === "error");
            var input = row.input();
            if (input) { input.setAttribute("aria-invalid", String(state === "error")); }
        }

        function suggest(row, suggestions) {
            clear(row.suggestions);
            show(row.suggestions, suggestions.length > 0);
            if (!suggestions.length) { return; }
            row.suggestions.appendChild(el("span", { "class": "dept-audit-suggest-label" }, "Did you mean"));
            suggestions.forEach(function (s) { row.suggestions.appendChild(chip(s, function () { take(row, s); })); });
        }

        /** One suggested folder; one click applies it. */
        function chip(suggestion, apply) {
            var move = suggestion.field === "experienceFragmentRoots";
            var button = el("button", { type: "button", "class": "dept-audit-chip", "data-path": suggestion.path,
                "aria-label": (move ? "Add as Experience Fragment folder: " : "Use folder ") + suggestion.path + ". " + suggestion.reason },
                [el("span", { "class": "dept-audit-chip-path" }, suggestion.path), el("span", { "class": "dept-audit-chip-why" }, suggestion.reason)]);
            button.addEventListener("click", function (e) { e.preventDefault(); apply(); });
            return button;
        }

        function take(row, suggestion) {
            if (suggestion.field && suggestion.field !== o.field) {
                remove(row);
                o.onMove(suggestion.path);
                return;
            }
            row.set(suggestion.path);
            row.auto = null;
            o.onChange(true);
            if (row.input()) { row.input().focus(); }
        }

        function remove(row) {
            var at = rows.indexOf(row);
            if (at < 0) { return; }
            rows.splice(at, 1);
            row.node.remove();
        }

        function add(path, project) {
            var field = pathField(o.blueprint, o.field);
            var row = { auto: project, project: project, last: path, pending: path };
            row.status = el("p", { "class": "dept-audit-message", id: audit.id("folder-status"), role: "status" });
            row.suggestions = el("div", { "class": "dept-audit-suggest", hidden: "hidden" });
            row.input = function () { return field ? field.querySelector("input:not([type=hidden])") : null; };
            row.value = function () {
                var input = row.input();
                return String(row.pending !== null ? row.pending : input ? input.value : "").trim();
            };
            row.set = function (value) {
                row.pending = value;
                row.last = value;
                window.Coral.commons.ready(field, function () {
                    field.value = value;
                    var input = row.input();
                    if (input) { input.value = value; }
                    row.pending = null;
                    label();
                });
            };
            function label() {
                var input = row.input();
                if (!input) { return; }
                input.setAttribute("aria-label", o.one + " " + (rows.indexOf(row) + 1));
                input.setAttribute("aria-describedby", row.status.id);
                input.setAttribute("spellcheck", "false");
                input.setAttribute("placeholder", o.placeholder);
            }
            var removeButton = audit.button({ label: "Remove folder", hideLabel: true, variant: "quiet", icon: "close",
                name: "Remove this folder", onClick: function () {
                    remove(row);
                    o.onChange(true);
                    addButton.focus();
                } });
            row.node = el("li", { "class": "dept-audit-folder" }, [
                el("div", { "class": "dept-audit-folder-line" }, [field, audit.tipped(removeButton, "Remove this folder", "left")]),
                row.status, row.suggestions]);
            var changed = function () {
                if (row.pending !== null) { return; }
                var value = row.value();
                if (value === row.last) { return; }
                row.last = value;
                row.auto = null;
                status(row, "pending", value ? "Checking…" : "");
                suggest(row, []);
                o.onChange(true);
            };
            // typing, leaving the field, and a choice made in AEM's suggestions or picker
            row.node.addEventListener("input", function (e) { e.stopPropagation(); changed(); });
            row.node.addEventListener("change", function (e) { e.stopPropagation(); window.setTimeout(changed, 0); });
            row.node.addEventListener("focusout", function () { window.setTimeout(changed, 150); });
            if (window.jQuery) { window.jQuery(row.node).on("foundation-field-change", function () { window.setTimeout(changed, 0); }); }
            rows.push(row);
            list.appendChild(row.node);
            row.set(path);
            return row;
        }

        return {
            node: root,
            field: o.field,
            rows: function () { return rows; },
            values: function () { return rows.map(function (r) { return r.value(); }).filter(Boolean); },
            add: add,
            /** Adds the folder unless it is there already. */
            include: function (path, project) {
                if (rows.some(function (r) { return r.value() === path; })) { return; }
                // an empty row is filled instead of left behind
                var empty = rows.filter(function (r) { return !r.value(); })[0];
                if (empty) { empty.set(path); empty.auto = project; empty.project = project; return; }
                add(path, project);
            },
            /** Takes away what was filled in for a project that is no longer chosen and was not changed since. */
            drop: function (project) {
                rows.filter(function (r) { return r.auto === project; }).forEach(remove);
            },
            reset: function (paths) {
                rows.slice().forEach(remove);
                (paths || []).forEach(function (p) { add(p, null); });
            },
            canAdd: function (yes) { addButton.disabled = !yes; },
            /** Shows what the server said: one answer for each filled row, in order. */
            show: function (checks, hints, showEmpty) {
                var mine = checks.filter(function (c) { return c.field === o.field; });
                var next = 0;
                rows.forEach(function (row) {
                    var value = row.value();
                    if (!value) {
                        status(row, showEmpty ? "error" : "hint", showEmpty ? "Choose a folder, or remove this row." : "Type a path, or open the picker.");
                        suggest(row, []);
                        return;
                    }
                    var check = mine[next++];
                    if (!check || check.path !== value) { return; }
                    status(row, check.state, check.message);
                    suggest(row, check.suggestions || []);
                });
                var values = rows.map(function (r) { return r.value(); });
                missingShown = hints.filter(function (m) {
                    return m.field === o.field && !(m.suggestions || []).some(function (s) { return values.indexOf(s.path) >= 0; });
                });
                audit.redraw(missing, JSON.stringify(missingShown), function (box) {
                    var nowhere = [];
                    missingShown.forEach(function (m) {
                        var chips = (m.suggestions || []).map(function (s) {
                            return chip(s, function () {
                                rows.filter(function (r) { return !r.value(); }).forEach(remove);
                                add(s.path, m.project);
                                o.onChange(true);
                            });
                        });
                        if (!chips.length) { nowhere.push(m.project); return; }
                        box.appendChild(audit.notice("info", m.message, el("div", { "class": "dept-audit-suggest" },
                            [el("span", { "class": "dept-audit-suggest-label" }, m.project + " may live in"), chips])));
                    });
                    if (nowhere.length) {
                        box.appendChild(el("p", { "class": "dept-audit-message", role: "status" }, [audit.icon("infoCircle", "XS"),
                            el("span", {}, "No " + (o.field === "contentRoots" ? "site folder" : "fragment folder") + " was found for "
                                + nowhere.join(", ") + ". Add one if it lives elsewhere.")]));
                    }
                });
            },
            /** A problem of the list as a whole, such as no folder at all. */
            error: function (message) {
                audit.redraw(listError, message, function () {
                    if (message) { audit.add(listError, [audit.icon("alert", "XS"), el("span", {}, message)]); }
                });
                show(listError, Boolean(message));
            },
            /** The field to go to for a problem with this folder, or with the list. */
            target: function (path) {
                var row = rows.filter(function (r) { return r.value() === (path || ""); })[0];
                return row ? row.node : addButton;
            }
        };
    };
}(window, document));
