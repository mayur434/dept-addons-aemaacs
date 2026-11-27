/* ============================================================
   DEPT Addons - Component Library page script.
   The server embeds the whole snapshot as JSON in <script id="dept-lib-data">;
   this script renders the listing or the detail view from it (no requests).
   Detail address: <page>.html/<project>/<component>.
   ============================================================ */
(function () {
    "use strict";

    /* Full catalog dataset, shared between listing, facets, and detail relationships. */
    var catalogData = null;
    /* leaf component name -> count of distinct categories (sites) instantiating it. */
    var reuseCounts = {};

    /* ------ helpers ------ */
    /* Escapes quotes as well as <, > and &: values (titles, owners, DAM file names) are written inside
       quoted HTML attributes, where an unescaped " lets authored content break out and add handlers. */
    function esc(s) {
        return String(s == null ? "" : s)
            .replace(/&/g, "&amp;")
            .replace(/</g, "&lt;")
            .replace(/>/g, "&gt;")
            .replace(/"/g, "&quot;")
            .replace(/'/g, "&#39;");
    }

    /* Detail URL for a component. The name is a relative path (brand/content/hero): keep its slashes so
       the link survives dispatchers and Jetty, which reject or 404 an encoded %2F in a path. */
    function detailHref(pagePath, name) {
        return pagePath + ".html/" + String(name).split("/").map(encodeURIComponent).join("/") + sectionsQuery();
    }

    /* ------ detail sections: Business, Authors, Tech ------ */
    var ALL_SECTIONS = ["business", "authors", "tech"];

    /* The sections the visitor asked for in the address (?sections=business,tech), only known names, in the fixed order. */
    function requestedSections() {
        var raw = "";
        try { raw = new URLSearchParams(window.location.search).get("sections") || ""; } catch (e) { raw = ""; }
        var asked = raw.toLowerCase().split(",").map(function (v) { return v.trim(); });
        return ALL_SECTIONS.filter(function (name) { return asked.indexOf(name) >= 0; });
    }

    /* The sections the library carries: what the console switched on. The data names them; older data names none, so all three. */
    function carriedSections() {
        var list = catalogData && catalogData.sections;
        if (!list || !list.length) return ALL_SECTIONS.slice();
        return ALL_SECTIONS.filter(function (name) { return list.indexOf(name) >= 0; });
    }

    /* What is shown: the requested sections that the library carries; with no usable request, everything it carries.
       The request only narrows the view. It cannot show a section the console switched off, whose data is not in the page. */
    function shownSections() {
        var carried = carriedSections();
        var shown = requestedSections().filter(function (name) { return carried.indexOf(name) >= 0; });
        return shown.length ? shown : carried;
    }

    /* Appended to detail links, so a link like ?sections=business stays business-only as the visitor moves between components. */
    function sectionsQuery() {
        var asked = requestedSections();
        return asked.length ? "?sections=" + asked.join(",") : "";
    }

    function formatDate(epoch) {
        var value = Number(epoch);
        if (!value) return "";
        try { return new Date(value).toLocaleDateString(undefined, { year: "numeric", month: "short", day: "numeric" }); }
        catch (e) { return new Date(value).toISOString().slice(0, 10); }
    }

    /* ------ fuzzy search — Levenshtein distance + scoring ------ */
    function levenshtein(a, b) {
        if (a.length === 0) return b.length;
        if (b.length === 0) return a.length;
        var matrix = [];
        for (var i = 0; i <= b.length; i++) matrix[i] = [i];
        for (var j = 0; j <= a.length; j++) matrix[0][j] = j;
        for (i = 1; i <= b.length; i++) {
            for (j = 1; j <= a.length; j++) {
                var cost = b.charAt(i - 1) === a.charAt(j - 1) ? 0 : 1;
                matrix[i][j] = Math.min(matrix[i - 1][j] + 1, matrix[i][j - 1] + 1, matrix[i - 1][j - 1] + cost);
            }
        }
        return matrix[b.length][a.length];
    }

    /* Score of one search word against a lowercased haystack and its words. 0 means no match. */
    function tokenScore(n, h, words) {
        if (h === n) return 100;
        var at = h.indexOf(n);
        if (at === 0) return 90;
        if (at >= 0) return 80;
        for (var i = 0; i < words.length; i++) { if (words[i].indexOf(n) === 0) return 75; }
        // Typo tolerance only for words of 3+ characters, otherwise short words match nearly everything.
        if (n.length < 3) return 0;
        var threshold = Math.floor(n.length * 0.4);
        for (i = 0; i < words.length; i++) {
            var w = words[i];
            if (!w) continue;
            if (levenshtein(n, w) <= threshold) return 60;
            if (w.length > n.length && levenshtein(n, w.substring(0, n.length)) <= threshold) return 55;
        }
        return 0;
    }

    /* Every word typed must match somewhere ("hero banner" finds "Banner for the hero area"); the score is the
       average of the words' scores. */
    function fuzzyScore(needle, haystack) {
        var tokens = String(needle || "").toLowerCase().split(/\s+/).filter(Boolean);
        if (tokens.length === 0) return 100;
        var h = String(haystack || "").toLowerCase();
        var words = h.split(/\s+/);
        var total = 0;
        for (var i = 0; i < tokens.length; i++) {
            var score = tokenScore(tokens[i], h, words);
            if (score === 0) return 0;
            total += score;
        }
        return Math.round(total / tokens.length);
    }

    function highlightText(text, needle) {
        if (!needle || needle.length < 2) return esc(text);
        var idx = text.toLowerCase().indexOf(needle.toLowerCase());
        if (idx < 0) return esc(text);
        return esc(text.substring(0, idx)) + '<mark class="dept-lib-highlight">' + esc(text.substring(idx, idx + needle.length)) + '</mark>' + esc(text.substring(idx + needle.length));
    }

    /* ------ toast — brief notifications ------ */
    function showToast(msg) {
        var el = document.getElementById("dept-lib-toast");
        if (!el) return;
        el.textContent = msg;
        el.classList.add("dept-lib-toast--visible");
        clearTimeout(el._timer);
        el._timer = setTimeout(function () { el.classList.remove("dept-lib-toast--visible"); }, 2000);
    }

    /* ------ URL state — deep-linkable filters ------ */
    function readUrlState() {
        var params = new URLSearchParams(window.location.search);
        return { search: params.get("search") || "", category: params.get("category") || "", sort: params.get("sort") || "", favorites: params.get("favorites") === "1", searchScope: params.get("scope") || "all" };
    }

    function writeUrlState(updates) {
        var url = new URL(window.location.href);
        Object.keys(updates).forEach(function (key) {
            var val = updates[key];
            if (!val || val === "all" || val === false) { url.searchParams.delete(key); }
            else if (val === true) { url.searchParams.set(key, "1"); }
            else { url.searchParams.set(key, val); }
        });
        history.replaceState(null, "", url.toString());
    }

    /* ------ favorites — localStorage bookmarks ------ */
    /* Keyed per catalog: several libraries on one origin must not share each other's bookmarks. */
    var FAVORITES_KEY = "dept-lib-favorites:" + "dept-addons";
    function getFavorites() { try { return JSON.parse(localStorage.getItem(FAVORITES_KEY)) || []; } catch (e) { return []; } }
    function toggleFavorite(name) {
        var favs = getFavorites();
        var idx = favs.indexOf(name);
        if (idx >= 0) { favs.splice(idx, 1); } else { favs.push(name); }
        try { localStorage.setItem(FAVORITES_KEY, JSON.stringify(favs)); } catch (e) { /* private mode / quota */ }
        return idx < 0;
    }
    function isFavorite(name) { return getFavorites().indexOf(name) >= 0; }

    function bindFavorites() {
        var cards = document.querySelectorAll(".dept-lib-card");
        cards.forEach(function (card) {
            var star = card.querySelector(".dept-lib-card__fav");
            if (!star) return;
            var name = card.getAttribute("data-name") || "";
            star.setAttribute("aria-pressed", isFavorite(name) ? "true" : "false");
            if (isFavorite(name)) {
                star.classList.add("dept-lib-card__fav--active");
                star.setAttribute("aria-label", "Remove from favorites");
            }
            star.addEventListener("click", function (e) {
                e.preventDefault(); e.stopPropagation();
                var isNowFav = toggleFavorite(name);
                star.classList.toggle("dept-lib-card__fav--active", isNowFav);
                star.setAttribute("aria-pressed", isNowFav ? "true" : "false");
                star.setAttribute("aria-label", isNowFav ? "Remove from favorites" : "Add to favorites");
                showToast(isNowFav ? "Added to favorites" : "Removed from favorites");
            });
        });
    }

    function groupLabel(g) {
        var s = String(g == null ? "" : g);
        return s.trim();
    }

    function groupSlug(g) {
        return groupLabel(g).toLowerCase().replace(/[^a-z0-9_-]+/g, "-");
    }

    var KNOWN_BADGES = { content: 1, common: 1, commerce: 1, form: 1, structure: 1 };
    function badgeClass(g) {
        var slug = groupSlug(g);
        return KNOWN_BADGES[slug] ? "dept-lib-card__badge--" + slug : "dept-lib-card__badge--custom";
    }

    /* Every group chip takes its colours from the brand tokens (--dept-lib-badge-*), so a brand stays consistent. */
    function badgeStyle() { return ""; }

    function getSuffix() {
        var path = window.location.pathname;
        var idx = path.indexOf(".html/");
        if (idx === -1) return null;
        var suffix = path.substring(idx + 6);
        if (!suffix) return null;
        try { return decodeURIComponent(suffix); } catch (e) { return suffix; }
    }

    function getPagePath() {
        var lib = document.querySelector(".dept-lib-library[data-page-path]");
        return lib ? lib.getAttribute("data-page-path") : "";
    }

    /* Copy with a fallback for pages served over plain HTTP (author on localhost/IP), where navigator.clipboard is absent. */
    function copyText(text) {
        function fallback() {
            return new Promise(function (resolve, reject) {
                var area = document.createElement("textarea");
                area.value = text;
                area.setAttribute("readonly", "");
                area.style.cssText = "position:fixed;top:0;left:0;opacity:0";
                document.body.appendChild(area);
                area.select();
                var ok = false;
                try { ok = document.execCommand("copy"); } catch (e) { ok = false; }
                document.body.removeChild(area);
                if (ok) resolve(); else reject(new Error("copy failed"));
            });
        }
        if (navigator.clipboard && navigator.clipboard.writeText) {
            return navigator.clipboard.writeText(text).catch(fallback);
        }
        return fallback();
    }

    /* Modal focus: remember where the user was, keep Tab inside the open dialog, and put focus back on close. */
    var focusReturn = null;
    function rememberFocus() { focusReturn = document.activeElement; }
    function restoreFocus() {
        var el = focusReturn;
        focusReturn = null;
        if (el && typeof el.focus === "function") { try { el.focus(); } catch (e) { /* element is gone */ } }
    }
    function trapFocus(container, e) {
        if (e.key !== "Tab") return;
        var nodes = container.querySelectorAll('a[href],button:not([disabled]),input:not([disabled]),select,textarea,[tabindex]:not([tabindex="-1"])');
        // offsetParent is null for position:fixed elements as well as hidden ones, so test visibility directly.
        var focusable = Array.prototype.filter.call(nodes, function (n) {
            if (n.hasAttribute("hidden") || n.closest("[hidden]")) return false;
            var style = window.getComputedStyle(n);
            return style.display !== "none" && style.visibility !== "hidden";
        });
        if (focusable.length === 0) return;
        var first = focusable[0], last = focusable[focusable.length - 1];
        if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); }
        else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
    }

    /* ------ Markdown to HTML ------
       A small renderer for component READMEs. Everything is HTML-escaped before any markup is added, code is lifted
       out first so nothing inside it is reinterpreted, and link targets are limited to http(s), mailto and relative. */
    function mdInline(text) {
        var spans = [];
        var h = esc(text).replace(/`([^`]+)`/g, function (_, code) {
            spans.push("<code>" + code + "</code>");
            return "\u0001" + (spans.length - 1) + "\u0001";
        });
        h = h.replace(/\[([^\]]+)\]\(([^)\s]+)\)/g, function (_, label, url) {
            if (!/^(https?:\/\/|mailto:|\/|#|\.{1,2}\/)/i.test(url)) return label;
            var external = /^https?:/i.test(url);
            return '<a href="' + url + '"' + (external ? ' target="_blank" rel="noopener noreferrer"' : "") + ">" + label + "</a>";
        });
        h = h.replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>");
        h = h.replace(/(^|[^*\w])\*([^*\s][^*]*)\*/g, "$1<em>$2</em>");
        h = h.replace(/(^|[^\w])_([^_\s][^_]*)_(?!\w)/g, "$1<em>$2</em>");
        return h.replace(/\u0001(\d+)\u0001/g, function (_, i) { return spans[Number(i)]; });
    }

    function mdListItem(line) {
        var m = /^(\s*)([-*+]|\d+[.)])\s+(.*)$/.exec(line);
        return m ? { indent: m[1].replace(/\t/g, "    ").length, ordered: /\d/.test(m[2]), text: m[3] } : null;
    }

    /* Renders consecutive list lines, nesting by indentation. Returns the HTML and the index of the next line. */
    function mdList(lines, start) {
        var out = "", stack = [], i = start;
        while (i < lines.length) {
            var item = mdListItem(lines[i]);
            if (!item) break;
            while (stack.length && item.indent < stack[stack.length - 1].indent) {
                out += "</li></" + stack.pop().tag + ">";
            }
            var top = stack.length ? stack[stack.length - 1] : null;
            if (!top || item.indent > top.indent) {
                var tag = item.ordered ? "ol" : "ul";
                out += "<" + tag + "><li>" + mdInline(item.text);
                stack.push({ indent: item.indent, tag: tag });
            } else {
                out += "</li><li>" + mdInline(item.text);
            }
            i++;
        }
        while (stack.length) out += "</li></" + stack.pop().tag + ">";
        return { html: out, next: i };
    }

    function mdTableCells(line) {
        return line.trim().replace(/^\|/, "").replace(/\|$/, "").split("|").map(function (c) { return c.trim(); });
    }

    function md2html(md) {
        var src = String(md == null ? "" : md).replace(/\r\n?/g, "\n");
        var blocks = [];
        src = src.replace(/```([\w-]*)\n([\s\S]*?)```/g, function (_, lang, code) {
            blocks.push("<pre><code" + (lang ? ' class="language-' + esc(lang) + '"' : "") + ">" + esc(code.replace(/\n$/, "")) + "</code></pre>");
            return "\u0002" + (blocks.length - 1) + "\u0002";
        });
        var lines = src.split("\n"), out = [], i = 0;
        while (i < lines.length) {
            var line = lines[i];
            var trimmed = line.trim();
            if (trimmed === "") { i++; continue; }
            var fence = /^\u0002(\d+)\u0002$/.exec(trimmed);
            if (fence) { out.push(blocks[Number(fence[1])]); i++; continue; }
            var heading = /^(#{1,6})\s+(.*?)\s*#*$/.exec(trimmed);
            if (heading) { out.push("<h" + heading[1].length + ">" + mdInline(heading[2]) + "</h" + heading[1].length + ">"); i++; continue; }
            if (/^(-{3,}|\*{3,}|_{3,})$/.test(trimmed)) { out.push("<hr/>"); i++; continue; }
            if (/^>/.test(trimmed)) {
                var quote = [];
                while (i < lines.length && /^\s*>/.test(lines[i])) { quote.push(lines[i].replace(/^\s*>\s?/, "")); i++; }
                out.push("<blockquote>" + md2html(quote.join("\n")) + "</blockquote>");
                continue;
            }
            if (mdListItem(line)) {
                var list = mdList(lines, i);
                out.push(list.html);
                i = list.next;
                continue;
            }
            if (/^\|.*\|$/.test(trimmed) && i + 1 < lines.length && /^\|?[\s:|-]+\|[\s:|-]*$/.test(lines[i + 1].trim())) {
                var head = mdTableCells(trimmed);
                var rows = [];
                i += 2;
                while (i < lines.length && /^\|.*\|$/.test(lines[i].trim())) { rows.push(mdTableCells(lines[i])); i++; }
                /* The wrapper scrolls sideways on a narrow screen instead of stretching the whole page; it is focusable so a
                   keyboard user can scroll it. */
                out.push('<div class="dept-lib-readme__table' + (head.length > 3 ? " dept-lib-readme__table--wide" : "") + '" role="region" tabindex="0" aria-label="Table (scrolls sideways)">' +
                    "<table><thead><tr>" + head.map(function (c) { return "<th>" + mdInline(c) + "</th>"; }).join("") + "</tr></thead><tbody>" +
                    rows.map(function (r) { return "<tr>" + r.map(function (c) { return "<td>" + mdInline(c) + "</td>"; }).join("") + "</tr>"; }).join("") + "</tbody></table></div>");
                continue;
            }
            var para = [];
            while (i < lines.length && lines[i].trim() !== "" && !/^(#{1,6}\s|>|\u0002\d+\u0002$)/.test(lines[i].trim()) && !mdListItem(lines[i])) { para.push(lines[i].trim()); i++; }
            if (para.length === 0) { para.push(trimmed); i++; }
            out.push("<p>" + mdInline(para.join(" ")) + "</p>");
        }
        return out.join("\n");
    }

    /* ====================================================
       LISTING VIEW
       ==================================================== */
    function subLabel(sub) {
        // Curated sub-categories are already friendly; group values get the appId prefix stripped.
        return groupLabel(String(sub == null ? "" : sub));
    }

    /* How many distinct categories define a component with the same leaf name (an indicator of overlap, not of usage). Recomputed whenever the
       full dataset is (re)rendered; cheap for catalog-sized component counts. */
    function computeReuseCounts(components) {
        var byLeaf = {};
        for (var i = 0; i < components.length; i++) {
            var c = components[i];
            var leaf = String(c.name || "").split("/").pop();
            if (!byLeaf[leaf]) byLeaf[leaf] = {};
            byLeaf[leaf][c.category || ""] = true;
        }
        var counts = {};
        for (var leaf2 in byLeaf) {
            if (byLeaf.hasOwnProperty(leaf2)) counts[leaf2] = Object.keys(byLeaf[leaf2]).length;
        }
        return counts;
    }

    /* "customProductTeaser" / "custom-product-teaser" / "custom_product_teaser" -> "Custom Product Teaser". */
    function humanizeSegment(seg) {
        var spaced = String(seg || "")
            .replace(/[_-]+/g, " ")
            .replace(/([a-z0-9])([A-Z])/g, "$1 $2")
            .replace(/\s+/g, " ")
            .trim();
        return spaced.replace(/\S+/g, function (w) { return w.charAt(0).toUpperCase() + w.slice(1).toLowerCase(); });
    }

    /* Most components ship without an authored jcr:description; a single repeated boilerplate
       sentence on most cards reads as broken UI. Derive a real, per-component sentence instead:
       the folder grouping when there is one, otherwise the type + site. */
    function fallbackDescription(comp, category, sub) {
        var segments = String(comp.name || "").split("/");
        var middle = segments.slice(1, -1).map(humanizeSegment).filter(Boolean);
        if (middle.length > 0) {
            return "Part of the " + middle.join(" › ") + " component set in " + category + ".";
        }
        return "A " + groupLabel(sub || comp.group || "Content") + " component for " + category + ".";
    }

    function renderCard(comp, pagePath, category, sub) {
        var href = detailHref(pagePath, comp.name);
        var hasThumbnail = !!comp.thumbnailPath;
        var uc = comp.usageCount || 0;
        var fieldNames = (comp.dialogFields || []).map(function (f) { return (f.label || "") + " " + String(f.name || "").replace(/^\.\//, ""); }).join(", ");
        var tagsList = (comp.tags || []).join(", ");
        var html = '<div class="dept-lib-card' + (uc === 0 ? ' dept-lib-card--unused' : '') + '" data-title="' + esc(comp.title) + '" data-desc="' + esc(comp.description) + '" data-group="' + esc(comp.group) + '" data-category="' + esc(category) + '" data-subcategory="' + esc(sub) + '" data-owner="' + esc(comp.owner) + '" data-status="' + esc(comp.status) + '" data-name="' + esc(comp.name) + '" data-usage="' + uc + '" data-fields="' + esc(fieldNames) + '" data-tags="' + esc(tagsList) + '">';
        html += '<button type="button" class="dept-lib-card__fav" aria-label="Add to favorites"><svg aria-hidden="true" focusable="false" viewBox="0 0 24 24" fill="currentColor" stroke="currentColor" stroke-width="1.5"><polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2"/></svg></button>';
        html += '<a class="dept-lib-card__link" href="' + esc(href) + '">';
        html += '<div class="dept-lib-card__arrow"><svg aria-hidden="true" focusable="false" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="9 18 15 12 9 6"/></svg></div>';
        if (hasThumbnail) {
            html += '<div class="dept-lib-card__preview dept-lib-card__preview--has-thumb"><img class="dept-lib-card__thumb" src="' + esc(comp.thumbnailPath) + '" alt="' + esc(comp.title) + '" width="400" height="225" loading="lazy"/></div>';
        } else {
            html += '<div class="dept-lib-card__preview"><div class="dept-lib-card__preview-pattern"></div><div class="dept-lib-card__preview-icon"><svg aria-hidden="true" focusable="false" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" width="32" height="32"><rect x="3" y="3" width="7" height="7"/><rect x="14" y="3" width="7" height="7"/><rect x="14" y="14" width="7" height="7"/><rect x="3" y="14" width="7" height="7"/></svg></div></div>';
        }
        html += '<div class="dept-lib-card__body">';
        html += '<div class="dept-lib-card__header"><h3 class="dept-lib-card__title">' + esc(comp.title) + '</h3><span class="dept-lib-card__badge ' + badgeClass(comp.group) + '"' + badgeStyle(comp.group) + '>' + esc(subLabel(sub)) + "</span></div>";
        html += '<p class="dept-lib-card__desc">' + esc(comp.description || fallbackDescription(comp, category, sub)) + "</p>";
        html += '<div class="dept-lib-card__meta">';
        html += '<span class="dept-lib-card__meta-item"><svg aria-hidden="true" focusable="false" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="3" width="18" height="18" rx="2"/><path d="M3 9h18"/></svg>' + esc(category) + " \u203a " + esc(subLabel(sub)) + "</span>";
        var uc = comp.usageCount || 0;
        html += '<span class="dept-lib-card__meta-item dept-lib-usage' + (uc > 0 ? "" : " dept-lib-usage--none") + '"><svg aria-hidden="true" focusable="false" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/></svg>' + (uc > 0 ? (uc + (uc === 1 ? " page" : " pages")) : "Unused") + "</span>";
        var reuse = reuseCounts[String(comp.name || "").split("/").pop()] || 1;
        if (reuse > 1) {
            html += '<span class="dept-lib-card__meta-item dept-lib-reuse"><svg aria-hidden="true" focusable="false" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polygon points="12 2 2 7 12 12 22 7 12 2"/><polyline points="2 17 12 22 22 17"/><polyline points="2 12 12 17 22 12"/></svg>Also in ' + reuse + ' categories</span>';
        }
        if (comp.layoutCount > 0) {
            html += '<span class="dept-lib-card__meta-item"><svg aria-hidden="true" focusable="false" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="8.5" cy="8.5" r="1.5"/><polyline points="21 15 16 10 5 21"/></svg>' + comp.layoutCount + ' example' + (comp.layoutCount > 1 ? 's' : '') + '</span>';
        }
        html += "</div></div></a></div>";
        return html;
    }

    function renderListing(data) {
        reuseCounts = computeReuseCounts(data.components || []);
        var pagePath = getPagePath();
        var main = document.getElementById("dept-lib-main");
        var toolbar = document.getElementById("dept-lib-toolbar");
        var pillsContainer = document.getElementById("dept-lib-filter-pills");
        var categories = data.categories || {};

        var totalEl = document.getElementById("dept-lib-total-count");
        var catEl = document.getElementById("dept-lib-category-count");
        if (totalEl) totalEl.textContent = data.total;
        if (catEl) catEl.textContent = Object.keys(categories).length;
        var refreshedEl = document.getElementById("dept-lib-refreshed");
        if (refreshedEl) {
            var when = Number(data.generatedAt) || 0;
            refreshedEl.textContent = when ? new Date(when).toLocaleDateString(undefined, { day: "numeric", month: "short", year: "numeric" }) : "\u2014";
        }
        document.body.classList.remove("dept-lib-is-detail");

        toolbar.style.display = "";
        var totalEl2 = document.getElementById("dept-lib-results-total");
        if (totalEl2) totalEl2.textContent = data.total;

        var urlState = readUrlState();
        var activeCategory = urlState.category || "";
        // A category in the URL that no longer exists would leave every pill unselected while filtering nothing.
        if (activeCategory && !Object.prototype.hasOwnProperty.call(categories, activeCategory)) {
            activeCategory = "";
            urlState.category = "";
            writeUrlState({ category: "" });
        }
        var sortSelect = document.getElementById("dept-lib-sort");
        if (urlState.sort && sortSelect) {
            for (var oi = 0; oi < sortSelect.options.length; oi++) {
                if (sortSelect.options[oi].value === urlState.sort) { sortSelect.value = urlState.sort; break; }
            }
        }
        var pillsHtml = '<button class="dept-lib-pill' + (!activeCategory ? ' dept-lib-pill--active' : '') + '" data-filter="" aria-pressed="' + (!activeCategory) + '">All <span class="dept-lib-pill__count">' + data.total + "</span></button>";
        pillsHtml += '<button class="dept-lib-pill dept-lib-pill--fav' + (urlState.favorites ? ' dept-lib-pill--active' : '') + '" data-filter="__favorites__" aria-pressed="' + !!urlState.favorites + '">★ Favorites</button>';
        var catNames = Object.keys(categories).sort();
        // Taxonomies with dozens of groups would bury the toolbar, so only the biggest few get a pill and the
        // rest live in a searchable "More" menu. The active category is always reachable from the strip.
        var overflow = [];
        var visibleNames = catNames;
        if (catNames.length > MAX_PILLS) {
            var byCount = catNames.slice().sort(function (a, b) { return (categories[b] - categories[a]) || (a < b ? -1 : 1); });
            var shown = byCount.slice(0, MAX_PILLS - 2);
            visibleNames = catNames.filter(function (n) { return shown.indexOf(n) !== -1; });
            overflow = catNames.filter(function (n) { return shown.indexOf(n) === -1; });
        }
        for (var ci = 0; ci < visibleNames.length; ci++) {
            var cn = visibleNames[ci];
            pillsHtml += '<button class="dept-lib-pill' + (activeCategory === cn ? ' dept-lib-pill--active' : '') + '" data-filter="' + esc(cn) + '" aria-pressed="' + (activeCategory === cn) + '">' +
                esc(cn) + ' <span class="dept-lib-pill__count">' + categories[cn] + "</span></button>";
        }
        if (overflow.length) {
            var moreActive = overflow.indexOf(activeCategory) !== -1;
            pillsHtml += '<button class="dept-lib-pill dept-lib-pill--more' + (moreActive ? ' dept-lib-pill--active' : '') + '" type="button" aria-haspopup="true" aria-expanded="false" data-filter="' + (moreActive ? esc(activeCategory) : "") + '" data-more-label="' + overflow.length + ' more">' +
                (moreActive ? esc(activeCategory) : overflow.length + " more") + ' <span aria-hidden="true">▾</span></button>';
        }
        pillsContainer.innerHTML = pillsHtml;
        buildMoreMenu(pillsContainer, overflow, categories);

                renderFacets(data.components);

        renderSections(data, getSortMode());

        var searchInput = document.querySelector(".dept-lib-search__input");
        var scopeSelect = document.getElementById("dept-lib-search-scope");
        if (urlState.search && searchInput) {
            searchInput.value = urlState.search;
            _searchState.needle = urlState.search;
        }
        if (urlState.searchScope && scopeSelect) {
            scopeSelect.value = urlState.searchScope;
            _searchState.scope = urlState.searchScope;
        }
        if (urlState.favorites) _searchState.showFavOnly = true;

        if (searchInput) {
            var searchTimer = null;
            searchInput.addEventListener("input", function () {
                var input = this;
                clearTimeout(searchTimer);
                // Fuzzy matching runs against every card, so wait for a pause in typing.
                searchTimer = setTimeout(function () {
                    _searchState.needle = input.value.trim();
                    writeUrlState({ search: _searchState.needle });
                    applyFilters(input.value, getActiveFilter(), getFacetState());
                }, 120);
            });
        }
        if (scopeSelect) {
            scopeSelect.addEventListener("change", function () {
                _searchState.scope = this.value;
                writeUrlState({ scope: _searchState.scope });
                applyFilters(searchInput ? searchInput.value : "", getActiveFilter(), getFacetState());
            });
        }
        bindPills(searchInput);
        bindFacets(searchInput);
        bindSort(searchInput, data);
        bindFavorites();

        var hasActiveFilter = urlState.search || (urlState.searchScope && urlState.searchScope !== "all") || urlState.favorites || activeCategory;
        if (hasActiveFilter) applyFilters(searchInput ? searchInput.value : "", getActiveFilter(), getFacetState());
    }

    /* ------ sorting (default: usage high -> low) ------ */
    function usageOf(c) { return c.usageCount || 0; }
    function getSortMode() { var el = document.getElementById("dept-lib-sort"); return el ? el.value : "usage"; }
    function cardCompare(mode) {
        return function (a, b) {
            if (mode === "updated") {
                var ta = Number(a.updatedAt) || 0;
                var tb = Number(b.updatedAt) || 0;
                if (ta !== tb) return tb - ta;
            }
            if (mode === "usage") { var d = usageOf(b) - usageOf(a); if (d) return d; }
            return String(a.title || "").localeCompare(String(b.title || ""));
        };
    }
    function sumUsage(list) { var s = 0; for (var i = 0; i < list.length; i++) s += usageOf(list[i]); return s; }

    /* The static catalog snapshot is regenerated on a schedule; flag it when the schedule has evidently stopped. */
    function staleNotice(data) {
        var generated = Number(data && data.generatedAt) || 0;
        if (!generated) return "";
        var days = Math.floor((Date.now() - generated) / 86400000);
        if (days < 7) return "";
        return '<div class="dept-lib-stale" role="status">Component definitions in this catalog were last generated ' + days +
            ' days ago. Newly deployed components may be missing until the next run.</div>';
    }

    function renderSections(data, mode) {
        var pagePath = getPagePath();
        var main = document.getElementById("dept-lib-main");
        var byCategory = {};
        var components = data.components;
        for (var i = 0; i < components.length; i++) {
            var c = components[i];
            var cat = c.category || "General";
            var sub = c.subCategory || c.group || "Other";
            if (!byCategory[cat]) byCategory[cat] = {};
            if (!byCategory[cat][sub]) byCategory[cat][sub] = [];
            byCategory[cat][sub].push(c);
        }
        var cats = Object.keys(byCategory);
        var catUsage = {};
        for (var a = 0; a < cats.length; a++) {
            var acc = 0, subsA = byCategory[cats[a]];
            for (var kk in subsA) { if (subsA.hasOwnProperty(kk)) acc += sumUsage(subsA[kk]); }
            catUsage[cats[a]] = acc;
        }
        if (mode === "usage") {
            cats.sort(function (x, y) { var d = catUsage[y] - catUsage[x]; return d || x.localeCompare(y); });
        } else { cats.sort(); }

        var html = staleNotice(data);
        for (var ck = 0; ck < cats.length; ck++) {
            var category = cats[ck];
            var subs = byCategory[category];
            var subNames = orderSubs(subs, mode);
            var catTotal = 0;
            for (var s0 = 0; s0 < subNames.length; s0++) catTotal += subs[subNames[s0]].length;
            html += '<section class="dept-lib-category-section" data-category="' + esc(category) + '">';
            html += '<h2 class="dept-lib-section-title">' + esc(category) + ' <span class="dept-lib-section-title__count">' + catTotal + '</span></h2>';
            for (var sk = 0; sk < subNames.length; sk++) {
                var sub = subNames[sk];
                var list = subs[sub].slice().sort(cardCompare(mode));
                html += '<div class="dept-lib-subcategory-section" data-subcategory="' + esc(sub) + '">';
                html += '<h3 class="dept-lib-subcategory-title">' + esc(subLabel(sub)) + ' <span class="dept-lib-subcategory-title__count">' + list.length + '</span></h3>';
                html += '<div class="dept-lib-grid">';
                for (var j = 0; j < list.length; j++) {
                    html += renderCard(list[j], pagePath, category, sub);
                }
                html += "</div></div>";
            }
            html += "</section>";
        }
        html += '<div class="dept-lib-empty" style="display:none;"><svg aria-hidden="true" focusable="false" class="dept-lib-empty__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/><line x1="8" y1="11" x2="14" y2="11"/></svg><h3 class="dept-lib-empty__title">No components found</h3><p class="dept-lib-empty__desc">Try adjusting your search or filter criteria.</p></div>';
        main.innerHTML = html;
    }

    function orderSubs(subs, mode) {
        var names = Object.keys(subs);
        if (mode === "usage") {
            names.sort(function (x, y) { var d = sumUsage(subs[y]) - sumUsage(subs[x]); return d || x.localeCompare(y); });
        } else { names.sort(); }
        return names;
    }

    function bindSort(searchInput, data) {
        var el = document.getElementById("dept-lib-sort");
        if (!el) return;
        el.addEventListener("change", function () {
            renderSections(data, el.value);
            applyFilters(searchInput ? searchInput.value : "", getActiveFilter(), getFacetState());
            bindFavorites(data);
            writeUrlState({ sort: el.value });
        });
    }

    /* ------ facets (Status / Owner) ------ */
    function uniqueValues(components, key) {
        var seen = {};
        var out = [];
        for (var i = 0; i < components.length; i++) {
            var v = (components[i][key] || "").trim();
            if (v && !seen[v]) { seen[v] = true; out.push(v); }
        }
        return out.sort();
    }

    function selectFacet(id, label, values) {
        var html = '<label class="dept-lib-facet"><span class="dept-lib-facet__label">' + esc(label) + '</span>';
        html += '<select class="dept-lib-facet__select" id="' + id + '"><option value="">All</option>';
        for (var i = 0; i < values.length; i++) {
            html += '<option value="' + esc(values[i]) + '">' + esc(values[i]) + "</option>";
        }
        return html + "</select></label>";
    }

    function renderFacets(components) {
        var container = document.getElementById("dept-lib-facets");
        if (!container) return;
        var html = selectFacet("dept-lib-facet-status", "Status", uniqueValues(components, "status"));
        html += selectFacet("dept-lib-facet-owner", "Owner", uniqueValues(components, "owner"));
        html += '<button type="button" class="dept-lib-facet__reset" id="dept-lib-facet-reset">Reset</button>';
        container.innerHTML = html;
    }

    function getFacetState() {
        function val(id) { var el = document.getElementById(id); return el ? el.value : ""; }
        return { status: val("dept-lib-facet-status"), owner: val("dept-lib-facet-owner") };
    }

    function bindFacets(searchInput) {
        var container = document.getElementById("dept-lib-facets");
        if (!container) return;
        container.addEventListener("change", function () {
            applyFilters(searchInput ? searchInput.value : "", getActiveFilter(), getFacetState());
        });
        var reset = document.getElementById("dept-lib-facet-reset");
        if (reset) {
            reset.addEventListener("click", function () {
                ["dept-lib-facet-status", "dept-lib-facet-owner"].forEach(function (id) {
                    var el = document.getElementById(id);
                    if (el) el.value = "";
                });
                applyFilters(searchInput ? searchInput.value : "", getActiveFilter(), getFacetState());
            });
        }
    }

    function getActiveFilter() {
        var active = document.querySelector(".dept-lib-pill.dept-lib-pill--active:not(.dept-lib-pill--fav)");
        return active ? (active.getAttribute("data-filter") || "") : "";
    }

    var MAX_PILLS = 8;

    function clearCategoryPills() {
        document.querySelectorAll(".dept-lib-pill:not(.dept-lib-pill--fav)").forEach(function (p) {
            p.classList.remove("dept-lib-pill--active");
            p.setAttribute("aria-pressed", "false");
            if (p.classList.contains("dept-lib-pill--more")) {
                p.setAttribute("data-filter", "");
                p.firstChild.nodeValue = p.getAttribute("data-more-label") + " ";
            }
        });
    }

    function closeMoreMenu() {
        var menu = document.getElementById("dept-lib-more-menu");
        var btn = document.querySelector(".dept-lib-pill--more");
        if (menu) menu.hidden = true;
        if (btn) btn.setAttribute("aria-expanded", "false");
    }

    /* A searchable, scrollable list for the groups that did not get a pill. Fixed-position so the strip's
       horizontal scrolling on small screens cannot clip it. */
    function buildMoreMenu(pillsContainer, overflow, categories) {
        var old = document.getElementById("dept-lib-more-menu");
        if (old && old.parentNode) old.parentNode.removeChild(old);
        if (!overflow.length) return;
        var menu = document.createElement("div");
        menu.id = "dept-lib-more-menu";
        menu.className = "dept-lib-more";
        menu.hidden = true;
        var html = '<input type="search" class="dept-lib-more__search" placeholder="Filter ' + overflow.length + ' groups…" aria-label="Filter groups" autocomplete="off">';
        html += '<ul class="dept-lib-more__list" role="list">';
        for (var i = 0; i < overflow.length; i++) {
            html += '<li><button type="button" class="dept-lib-more__item" data-filter="' + esc(overflow[i]) + '"><span>' + esc(overflow[i]) +
                '</span><span class="dept-lib-pill__count">' + categories[overflow[i]] + "</span></button></li>";
        }
        html += '</ul><p class="dept-lib-more__empty" hidden>No matching groups</p>';
        menu.innerHTML = html;
        pillsContainer.parentNode.appendChild(menu);
    }

    function bindMoreMenu(searchInput) {
        var btn = document.querySelector(".dept-lib-pill--more");
        var menu = document.getElementById("dept-lib-more-menu");
        if (!btn || !menu) return;
        var filterInput = menu.querySelector(".dept-lib-more__search");
        var items = menu.querySelectorAll(".dept-lib-more__item");
        var empty = menu.querySelector(".dept-lib-more__empty");
        function position() {
            var r = btn.getBoundingClientRect();
            var width = Math.min(320, window.innerWidth - 16);
            menu.style.width = width + "px";
            menu.style.left = Math.max(8, Math.min(r.left, window.innerWidth - width - 8)) + "px";
            menu.style.top = (r.bottom + 6) + "px";
        }
        function open() {
            menu.hidden = false;
            btn.setAttribute("aria-expanded", "true");
            position();
            filterInput.value = "";
            applyMenuFilter();
            filterInput.focus();
        }
        function applyMenuFilter() {
            var q = filterInput.value.trim().toLowerCase();
            var any = false;
            items.forEach(function (it) {
                var hit = !q || it.getAttribute("data-filter").toLowerCase().indexOf(q) !== -1;
                it.parentNode.hidden = !hit;
                if (hit) any = true;
            });
            empty.hidden = any;
        }
        btn.addEventListener("click", function (ev) {
            ev.stopPropagation();
            if (menu.hidden) open(); else closeMoreMenu();
        });
        filterInput.addEventListener("input", applyMenuFilter);
        menu.addEventListener("click", function (ev) { ev.stopPropagation(); });
        menu.addEventListener("keydown", function (ev) {
            if (ev.key === "Escape") { ev.stopPropagation(); closeMoreMenu(); btn.focus(); }
        });
        items.forEach(function (it) {
            it.addEventListener("click", function () {
                var filter = it.getAttribute("data-filter");
                clearCategoryPills();
                btn.classList.add("dept-lib-pill--active");
                btn.setAttribute("aria-pressed", "true");
                btn.setAttribute("data-filter", filter);
                btn.firstChild.nodeValue = filter + " ";
                closeMoreMenu();
                btn.focus();
                writeUrlState({ category: filter });
                applyFilters(searchInput ? searchInput.value : "", filter, getFacetState());
            });
        });
        document.addEventListener("click", closeMoreMenu);
        window.addEventListener("resize", closeMoreMenu);
        window.addEventListener("scroll", function () { if (!menu.hidden) position(); }, { passive: true });
    }

    function bindPills(searchInput) {
        var pills = document.querySelectorAll(".dept-lib-pill:not(.dept-lib-pill--more)");
        pills.forEach(function (pill) {
            pill.addEventListener("click", function () {
                var filter = pill.getAttribute("data-filter") || "";
                if (filter === "__favorites__") {
                    pill.classList.toggle("dept-lib-pill--active");
                    _searchState.showFavOnly = pill.classList.contains("dept-lib-pill--active");
                    pill.setAttribute("aria-pressed", _searchState.showFavOnly ? "true" : "false");
                    writeUrlState({ favorites: _searchState.showFavOnly });
                    applyFilters(searchInput ? searchInput.value : "", getActiveFilter(), getFacetState());
                    return;
                }
                clearCategoryPills();
                pill.classList.add("dept-lib-pill--active");
                pill.setAttribute("aria-pressed", "true");
                writeUrlState({ category: filter });
                var query = searchInput ? searchInput.value : "";
                applyFilters(query, filter, getFacetState());
            });
        });
        bindMoreMenu(searchInput);
    }

    var _searchState = { needle: "", scope: "all", showFavOnly: false };

    function applyFilters(query, category, facets) {
        query = (query || "").trim();
        facets = facets || {};
        var scope = _searchState.scope;
        var favOnly = _searchState.showFavOnly;
        var cards = document.querySelectorAll(".dept-lib-card");
        var subSections = document.querySelectorAll(".dept-lib-subcategory-section");
        var sections = document.querySelectorAll(".dept-lib-category-section");
        var visibleCount = 0;
        cards.forEach(function (card, cardIndex) {
            // Remember the rendered order so an empty search can put the cards back where the sort placed them.
            if (card._deptLibOrder === undefined) card._deptLibOrder = cardIndex;
            var cat = card.getAttribute("data-category") || "";
            var fieldsVal = (card.getAttribute("data-fields") || "").trim();
            var hay;
            if (scope === "fields") {
                if (!fieldsVal) { card.style.display = "none"; card.setAttribute("data-score", "0"); return; }
                hay = fieldsVal;
            } else {
                hay = (card.getAttribute("data-title") || "") + " " + (card.getAttribute("data-desc") || "") + " " +
                    (card.getAttribute("data-group") || "") + " " + cat + " " + (card.getAttribute("data-subcategory") || "") + " " +
                    fieldsVal + " " + (card.getAttribute("data-tags") || "") + " " + (card.getAttribute("data-owner") || "");
            }
            var score = fuzzyScore(query, hay);
            var matchCategory = !category || cat === category;
            var matchFav = !favOnly || isFavorite(card.getAttribute("data-name") || "");
            var matchStatus = !facets.status || (card.getAttribute("data-status") || "") === facets.status;
            var matchOwner = !facets.owner || (card.getAttribute("data-owner") || "") === facets.owner;
            var show = score > 0 && matchCategory && matchFav && matchStatus && matchOwner;
            card.style.display = show ? "" : "none";
            card.setAttribute("data-score", score);
            var titleEl = card.querySelector(".dept-lib-card__title");
            if (titleEl) {
                var origTitle = card.getAttribute("data-title") || "";
                if (query && query.length >= 2 && show) { titleEl.innerHTML = highlightText(origTitle, query); }
                else { titleEl.textContent = origTitle; }
            }
            if (show) visibleCount++;
        });
        // Best matches first while searching; the chosen sort order otherwise.
        document.querySelectorAll(".dept-lib-grid").forEach(function (grid) {
            var inGrid = Array.prototype.filter.call(grid.children, function (child) { return child.classList.contains("dept-lib-card"); });
            inGrid.sort(function (a, b) {
                if (query) {
                    var byScore = Number(b.getAttribute("data-score")) - Number(a.getAttribute("data-score"));
                    if (byScore) return byScore;
                }
                return (a._deptLibOrder || 0) - (b._deptLibOrder || 0);
            });
            inGrid.forEach(function (card) { grid.appendChild(card); });
        });
        subSections.forEach(function (sub) {
            var vis = sub.querySelectorAll('.dept-lib-card:not([style*="display: none"])');
            sub.style.display = vis.length > 0 ? "" : "none";
        });
        sections.forEach(function (section) {
            var vis = section.querySelectorAll('.dept-lib-card:not([style*="display: none"])');
            section.style.display = vis.length > 0 ? "" : "none";
        });
        var empty = document.querySelector(".dept-lib-empty");
        if (empty) empty.style.display = visibleCount === 0 ? "" : "none";
        var resultsBar = document.getElementById("dept-lib-results-bar");
        var filteredEl = document.getElementById("dept-lib-filtered-count");
        var isFiltered = query || scope !== "all" || favOnly || category;
        if (resultsBar) resultsBar.style.display = isFiltered ? "" : "none";
        if (filteredEl && isFiltered) filteredEl.textContent = visibleCount;
    }

    /* ====================================================
       DETAIL VIEW
       ==================================================== */
    function renderDetail(comp) {
        var pagePath = getPagePath();
        var main = document.getElementById("dept-lib-main");
        var toolbar = document.getElementById("dept-lib-toolbar");
        if (toolbar) toolbar.style.display = "none";

        // the page title stays, the description and the generated numbers step aside (see the stylesheet)
        document.body.classList.add("dept-lib-is-detail");

        var html = '<div class="dept-lib-detail">';

        html += '<nav class="dept-lib-detail__breadcrumb">';
        html += '<a href="' + pagePath + '.html' + sectionsQuery() + '">Component Library</a>';
        html += '<svg aria-hidden="true" focusable="false" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="9 18 15 12 9 6"/></svg>';
        html += "<span>" + esc(comp.title) + "</span>";
        html += "</nav>";

        html += '<div class="dept-lib-detail__header">';
        html += '<span class="dept-lib-detail__header-badge">' + esc(comp.category || "General") + " › " + esc(subLabel(comp.subCategory || comp.group)) + "</span>";
        html += '<h1 class="dept-lib-detail__title">' + esc(comp.title) + "</h1>";
        html += '<p class="dept-lib-detail__desc">' + esc(comp.description || "A shared component from the " + groupLabel(comp.group) + " group.") + "</p>";
        html += "</div>";

        if (comp.deprecated || String(comp.status || "").toLowerCase() === "deprecated") {
            html += '<div class="dept-lib-deprecation-banner" role="alert">';
            html += '<svg aria-hidden="true" focusable="false" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>';
            html += '<div class="dept-lib-deprecation-banner__text"><strong>Deprecated</strong>';
            html += '<span>' + esc(comp.deprecationNote || "This component is deprecated and should not be used in new pages.") + '</span>';
            html += '</div></div>';
        }

        html += carouselSection(comp);

        var shown = shownSections();
        var carried = carriedSections();
        html += jumpNav(comp, shown);
        html += shown.indexOf("business") >= 0 ? businessGroup(comp, carried) : "";
        html += shown.indexOf("authors") >= 0 ? authorsGroup(comp) : "";
        html += shown.indexOf("tech") >= 0 ? techGroup(comp, pagePath) : "";

        if (comp.readmeText) {
            html += '<div class="dept-lib-readme" id="dept-lib-readme">' + (comp.readmeUnpublished ? unpublishedBadge() : "") + '<div id="dept-lib-readme-content"></div></div>';
        }

        html += "</div>";
        main.innerHTML = html;

        if (comp.readmeText) {
            // The README arrives as raw text in the page data and is rendered here; md2html escapes all of it first.
            var readmeEl = document.getElementById("dept-lib-readme-content");
            if (readmeEl) readmeEl.innerHTML = md2html(comp.readmeText);
        }

        bindCarousel();
        bindUsageModal(comp);
        bindCopyButtons();
        bindOptionFilters();
        bindLightbox();
    }

    /* A row of links to the parts of a long page. */
    function jumpNav(comp, shown) {
        var links = [];
        if (shown.indexOf("business") >= 0) links.push(["Overview", "#dept-lib-business"]);
        if (shown.indexOf("authors") >= 0) {
            links.push(["Authoring options", "#dept-lib-options"]);
            if (comp.designFields && comp.designFields.length) links.push(["Template settings", "#dept-lib-template-settings"]);
        }
        if (shown.indexOf("tech") >= 0) links.push(["Technical details", "#dept-lib-tech"]);
        if (comp.readmeText) links.push(["README", "#dept-lib-readme"]);
        if (links.length < 2) return "";
        var html = '<nav class="dept-lib-jump" aria-label="On this page">';
        for (var i = 0; i < links.length; i++) html += '<a class="dept-lib-jump__link" href="' + links[i][1] + '">' + esc(links[i][0]) + "</a>";
        return html + "</nav>";
    }

    /* ------ the three audience sections of the detail page ------ */
    /* `carried` lists the sections the library carries: a row about authoring options or the resource type is only shown when its
       own section is carried, because otherwise its data was left out of the page and the row would read 0 or be empty. */
    function businessGroup(comp, carried) {
        var html = '<div class="dept-lib-audience-group dept-lib-audience-group--business" id="dept-lib-business">';
        html += '<div class="dept-lib-audience-group__head"><span class="dept-lib-audience-group__eyebrow">For Business &amp; Designers</span>' +
            '<p class="dept-lib-audience-group__desc">What this component is, and where it\u2019s live today.</p></div>';
        html += '<div class="dept-lib-audience-group__body">';
        html += '<div class="dept-lib-info-card"><h3 class="dept-lib-info-card__title">Overview</h3>';
        html += infoRow("Category", esc(comp.category || "General"));
        html += infoRow("Sub category", esc(subLabel(comp.subCategory || comp.group)));
        var ov = comp.overview || {};
        if (comp.description) html += infoRow("Description", esc(comp.description));
        if (comp.group && subLabel(comp.group) !== subLabel(comp.subCategory || comp.group)) html += infoRow("Component group", esc(groupLabel(comp.group)));
        html += infoRow("Kind", esc(comp.isContainer ? "Container: holds other components" : "Content component"));
        if (ov.builtOn) html += infoRow("Built on", esc(ov.builtOn) + ' <span class="dept-lib-chain__pill dept-lib-chain__pill--' + esc(ov.builtOnOrigin) + '">' + esc(originLabel({ origin: ov.builtOnOrigin, originName: ov.builtOnOriginName })) + "</span>");
        else if (ov.chainLength === 1) html += infoRow("Built on", "Nothing: it is a base component");
        html += infoRow("Used on", esc(comp.usageCount || 0) + ((comp.usageCount === 1) ? " page" : " pages"));
        if (carried.indexOf("authors") >= 0) {
            var n = (comp.dialogFields || []).length;
            html += infoRow("Authoring options", esc(n === 0 ? "None" : n + (n === 1 ? " option" : " options") + (ov.dialogTabs > 1 ? " in " + ov.dialogTabs + " tabs" : "") +
                (comp.dialogInherited ? ", from the component it is built on" : "")));
            if (ov.designOptions > 0) html += infoRow("Template settings", esc(ov.designOptions + (ov.designOptions === 1 ? " option" : " options") + " for template authors"));
        }
        if (ov.inplaceEditing) html += infoRow("Editing", "Can be edited in place on the page");
        html += infoRow("Example images", esc((comp.layouts || []).length));
        if (carried.indexOf("tech") >= 0 && comp.resourceType) html += infoRow("Resource type", "<code>" + esc(comp.resourceType) + "</code>");
        if (comp.owner) html += infoRow("Owner", esc(comp.owner));
        if (comp.status) html += infoRow("Status", esc(comp.status));
        if (comp.version) html += infoRow("Version", esc(comp.version));
        if (comp.tags && comp.tags.length) html += infoRow("Tags", esc(comp.tags.join(", ")));
        var updatedLabel = formatDate(comp.updatedAt);
        var createdLabel = formatDate(comp.createdAt);
        if (updatedLabel) html += infoRow("Last updated", esc(updatedLabel));
        if (createdLabel) html += infoRow("Created", esc(createdLabel));
        html += "</div>";
        html += usageSection(comp);
        return html + "</div></div>";
    }

    /* Where a component comes from, in words. */
    function originLabel(n) {
        if (!n) return "";
        if (n.origin === "project") return "Your project" + (n.originName ? " (" + n.originName + ")" : "");
        if (n.origin === "app") return "App " + (n.originName || "");
        if (n.origin === "core") return "Core Components";
        return "AEM platform";
    }

    function yesNo(v) { return v ? "Yes" : "No"; }

    var FIELD_TYPES = { textfield: "Text", textarea: "Long text", select: "Dropdown", checkbox: "Checkbox", pathfield: "Path picker", pathbrowser: "Path picker",
        numberfield: "Number", richtext: "Rich text", multifield: "Repeatable list", fileupload: "File upload", colorfield: "Colour",
        datepicker: "Date", "switch": "Switch", radiogroup: "Radio buttons", autocomplete: "Autocomplete", tagfield: "Tags", password: "Password",
        heading: "Heading", fieldset: "Group", container: "Group", hidden: "Hidden" };

    function friendlyType(t) {
        var last = String(t || "").split("/").pop();
        return FIELD_TYPES[last] || last;
    }

    /* One dialog field as a card: what it is called and what kind of control it is, then where it is stored, what it stores, its
       default, validation, limits, placeholder, tooltip (the help text the dialog shows) and choices. Rows without data are left out,
       except the property, the data type and the default, which are always worth saying. */
    function optionCard(f) {
        var search = [f.label, f.name, f.description, f.dataType, friendlyType(f.resourceType), f.defaultValue, f.validation].join(" ").toLowerCase();
        var html = '<li class="dept-lib-opt" data-search="' + esc(search) + '">';
        html += '<div class="dept-lib-opt__head"><span class="dept-lib-opt__label">' + esc(f.label || f.name || "Option") + "</span>" +
            '<span class="dept-lib-opt__pill">' + esc(friendlyType(f.resourceType)) + "</span>" +
            (f.required ? '<span class="dept-lib-opt__pill dept-lib-opt__pill--req">Required</span>' : "") + "</div>";
        html += '<dl class="dept-lib-opt__grid">';
        html += '<div class="dept-lib-opt__row"><dt>Property</dt><dd><code>' + esc(f.name) + '</code> <button type="button" class="dept-lib-opt__copy" data-copy="' + esc(f.name) +
            '" aria-label="Copy the property name ' + esc(f.name) + '">Copy</button></dd></div>';
        html += '<div class="dept-lib-opt__row"><dt>Stores</dt><dd title="' + (f.dataTypeDeclared ? "Declared in the dialog" : "The type this kind of field normally stores") + '">' + esc(f.dataType || "String") + (f.multiple && !/\[\]$/.test(f.dataType || "") ? ", several values" : "") +
            (f.dataTypeDeclared ? ' <span class="dept-lib-opt__muted">declared in the dialog</span>' : "") + "</dd></div>";
        html += '<div class="dept-lib-opt__row"><dt>Default</dt><dd>' + (f.defaultValue ? "<code>" + esc(f.defaultValue) + "</code>" : '<span class="dept-lib-opt__muted">None</span>') + "</dd></div>";
        if (f.validation) html += '<div class="dept-lib-opt__row"><dt>Validation</dt><dd><code>' + esc(f.validation) + "</code></dd></div>";
        if (f.limits) html += '<div class="dept-lib-opt__row"><dt>Limits</dt><dd>' + esc(f.limits) + "</dd></div>";
        if (f.placeholder) html += '<div class="dept-lib-opt__row"><dt>Placeholder</dt><dd>' + esc(f.placeholder) + "</dd></div>";
        if (f.description) html += '<div class="dept-lib-opt__row"><dt>Tooltip</dt><dd>' + esc(f.description) + "</dd></div>";
        if (f.options && f.options.length) {
            html += '<div class="dept-lib-opt__row"><dt>Choices</dt><dd><ul class="dept-lib-opt__choices">';
            for (var i = 0; i < f.options.length; i++) {
                var o = f.options[i];
                html += "<li" + (o.selected ? ' class="is-default"' : "") + ">" + esc(o.text) + (o.value && o.value !== o.text ? ' <code>' + esc(o.value) + "</code>" : "") +
                    (o.selected ? ' <span class="dept-lib-opt__muted">default</span>' : "") + "</li>";
            }
            html += "</ul></dd></div>";
        }
        return html + "</dl></li>";
    }

    /* A list of dialog fields, grouped under the title of their dialog tab when the dialog has tabs. */
    function fieldsList(fields) {
        if (!fields.length) return "";
        var hasTabs = false, i;
        for (i = 0; i < fields.length; i++) if (fields[i].tab) hasTabs = true;
        var html = "", current = null;
        for (i = 0; i < fields.length; i++) {
            var tab = fields[i].tab || "";
            if (current === null || (hasTabs && tab !== current)) {
                if (current !== null) html += "</ul></section>";
                html += '<section class="dept-lib-opts__group">' + (hasTabs ? '<h4 class="dept-lib-fields__tab">' + esc(tab || "Other") + "</h4>" : "") + '<ul class="dept-lib-opts">';
                current = tab;
            }
            html += optionCard(fields[i]);
        }
        return html + "</ul></section>";
    }

    function filterBox(count, label) {
        if (count < 6) return "";
        return '<div class="dept-lib-opts__filter"><input type="search" class="dept-lib-opts__input" aria-label="Filter ' + esc(label) + '" placeholder="Filter ' + count +
            ' options by name, type or help text…"/><span class="dept-lib-opts__count" role="status" aria-live="polite"></span></div>';
    }

    function authorsGroup(comp) {
        var html = '<div class="dept-lib-audience-group dept-lib-audience-group--authors" id="dept-lib-authors">';
        html += '<div class="dept-lib-audience-group__head"><span class="dept-lib-audience-group__eyebrow">For Authors</span>' +
            '<p class="dept-lib-audience-group__desc">Everything an author can set when adding this component to a page.</p></div>';
        html += '<div class="dept-lib-audience-group__body">';
        html += '<div class="dept-lib-info-card" id="dept-lib-options"><h3 class="dept-lib-info-card__title">Authoring options' +
            (comp.dialogFields && comp.dialogFields.length ? ' <span class="dept-lib-usage-card__count">' + comp.dialogFields.length + "</span>" : "") + "</h3>";
        if (comp.dialogFields && comp.dialogFields.length > 0) {
            if (comp.dialogInherited) {
                html += '<p class="dept-lib-fields__note">These options come from ' + (comp.dialogFromTitle ? "<strong>" + esc(comp.dialogFromTitle) + "</strong>" : "the component this one is built on") + ".</p>";
            }
            html += filterBox(comp.dialogFields.length, "authoring options") + fieldsList(comp.dialogFields);
        } else {
            html += '<p class="dept-lib-fields__empty">No configurable options \u2014 this component renders as-is.</p>';
        }
        html += "</div>";
        if (comp.designFields && comp.designFields.length > 0) {
            html += '<div class="dept-lib-info-card" id="dept-lib-template-settings"><h3 class="dept-lib-info-card__title">Template settings <span class="dept-lib-usage-card__count">' + comp.designFields.length + "</span></h3>" +
                '<p class="dept-lib-fields__note">Template authors set these in the template editor (the component policy)' +
                (comp.designDialogFromTitle ? ", inherited from <strong>" + esc(comp.designDialogFromTitle) + "</strong>" : "") + ".</p>" +
                filterBox(comp.designFields.length, "template settings") + fieldsList(comp.designFields) + "</div>";
        }
        return html + "</div></div>";
    }

    /* The filter box of an options card: hides the options that do not match and the tab headings left empty. */
    function bindOptionFilters() {
        document.querySelectorAll(".dept-lib-opts__input").forEach(function (input) {
            var card = input.closest(".dept-lib-info-card");
            var count = card.querySelector(".dept-lib-opts__count");
            input.addEventListener("input", function () {
                var needle = input.value.trim().toLowerCase(), shown = 0, total = 0;
                card.querySelectorAll(".dept-lib-opts__group").forEach(function (group) {
                    var visible = 0;
                    group.querySelectorAll(".dept-lib-opt").forEach(function (opt) {
                        total++;
                        var match = !needle || (opt.getAttribute("data-search") || "").indexOf(needle) >= 0;
                        opt.hidden = !match;
                        if (match) visible++;
                    });
                    group.hidden = visible === 0;
                    shown += visible;
                });
                if (count) count.textContent = needle ? shown + " of " + total + " shown" : "";
            });
        });
        document.querySelectorAll(".dept-lib-opt__copy").forEach(function (btn) {
            btn.addEventListener("click", function () {
                copyText(btn.getAttribute("data-copy")).then(function () {
                    btn.textContent = "Copied";
                    setTimeout(function () { btn.textContent = "Copy"; }, 1800);
                }, function () { showToast("Copy is blocked here - select the name and press Ctrl+C"); });
            });
        });
    }

    /* Where an aspect of the component is defined: here, or on which component up the chain. */
    function definedWhere(chain, test) {
        for (var i = 0; i < chain.length; i++) {
            var v = test(chain[i]);
            if (v) return { index: i, node: chain[i], value: v };
        }
        return null;
    }

    function definedLabel(hit, detail) {
        if (!hit) return "None";
        var base = hit.index === 0 ? "Defined here" : "Inherited from " + esc(hit.node.title);
        return base + (detail ? ' <span class="dept-lib-chain__muted">' + esc(detail) + "</span>" : "");
    }

    function chainSection(comp, t) {
        var chain = t.chain || [];
        var html = '<div class="dept-lib-chain"><h3 class="dept-lib-chain__title">Inheritance chain</h3>';
        if (chain.length === 0) {
            var legacy = superTypeChainOf(comp);
            if (legacy.length === 0) return html + '<p class="dept-lib-fields__empty">This component is not built on another component.</p></div>';
            html += '<p class="dept-lib-fields__note">Refresh the library to see the full chain with details. Known so far:</p><ol class="dept-lib-chain__list">';
            for (var l = 0; l < legacy.length; l++) html += '<li class="dept-lib-chain__node"><code class="dept-lib-chain__code">' + esc(legacy[l]) + "</code></li>";
            return html + "</ol></div>";
        }
        html += '<p class="dept-lib-chain__intro">From this component (top) down to the component everything is built on. Each level adds to or replaces what the one below it defines.</p><ol class="dept-lib-chain__list">';
        for (var i = 0; i < chain.length; i++) {
            var n = chain[i];
            html += '<li class="dept-lib-chain__node' + (i === 0 ? " dept-lib-chain__node--self" : "") + '">';
            html += '<div class="dept-lib-chain__top"><span class="dept-lib-chain__name">' + esc(n.title) + "</span>" +
                (i === 0 ? '<span class="dept-lib-chain__pill dept-lib-chain__pill--self">This component</span>' : "") +
                '<span class="dept-lib-chain__pill dept-lib-chain__pill--' + esc(n.origin) + '">' + esc(originLabel(n)) + "</span></div>";
            html += '<code class="dept-lib-chain__code">' + esc(n.resourceType) + "</code>";
            if (n.description) html += '<p class="dept-lib-chain__desc">' + esc(n.description) + "</p>";
            var flags = [];
            if (n.ownDialog) flags.push("Author dialog");
            if (n.ownDesignDialog) flags.push("Design dialog");
            if (n.ownEditConfig) flags.push("Edit behaviour");
            if (n.container) flags.push("Container");
            if (n.scripts && n.scripts.length) flags.push(n.scripts.join(", "));
            if (n.clientLibraries && n.clientLibraries.length) flags.push("Client library " + n.clientLibraries.join(", "));
            if (flags.length) {
                html += '<ul class="dept-lib-chain__flags" aria-label="Defined at this level">';
                for (var k = 0; k < flags.length; k++) html += "<li>" + esc(flags[k]) + "</li>";
                html += "</ul>";
            }
            if (n.unresolvedSuperType) {
                html += '<p class="dept-lib-chain__warn" role="note">Built on <code>' + esc(n.unresolvedSuperType) + "</code>, which was not found in the repository.</p>";
            }
            html += "</li>";
        }
        return html + "</ol></div>";
    }

    function techFacts(comp, t) {
        var chain = t.chain || [];
        var self = chain[0];
        var html = '<div class="dept-lib-info-card"><h3 class="dept-lib-info-card__title">Component facts</h3>';
        html += infoRow("Resource type", "<code>" + esc(comp.resourceType) + "</code>");
        if (self) html += infoRow("Comes from", esc(originLabel(self)));
        if (comp.group) html += infoRow("Component group", esc(comp.group));
        html += infoRow("Container", esc(yesNo(comp.isContainer)));
        html += infoRow("Wrapper element", t.noDecoration ? "None (the component renders without a wrapper)" : esc(t.htmlTag || "div (default)"));
        if (t.cellName) html += infoRow("Cell name", "<code>" + esc(t.cellName) + "</code>");
        if (chain.length) {
            var dlg = definedWhere(chain, function (n) { return n.ownDialog; });
            var des = definedWhere(chain, function (n) { return n.ownDesignDialog; });
            var edit = definedWhere(chain, function (n) { return n.ownEditConfig; });
            var scr = definedWhere(chain, function (n) { return n.scripts && n.scripts.length ? n.scripts.join(", ") : ""; });
            var libs = definedWhere(chain, function (n) { return n.clientLibraries && n.clientLibraries.length ? n.clientLibraries.join(", ") : ""; });
            html += infoRow("Author dialog", definedLabel(dlg));
            html += infoRow("Design dialog", definedLabel(des));
            html += infoRow("Edit behaviour", definedLabel(edit));
            html += infoRow("Script", definedLabel(scr, scr && scr.value));
            html += infoRow("Client libraries", definedLabel(libs, libs && libs.value));
        }
        html += infoRow("Edit in place", esc(yesNo(t.inplaceEditing)));
        html += infoRow("Can be added", t.allowedParents && t.allowedParents.length ? "Only inside: " + esc(t.allowedParents.join(", ")) : "Inside any container");
        if (comp.isContainer) html += infoRow("Allowed inside it", t.allowedChildren && t.allowedChildren.length ? esc(t.allowedChildren.join(", ")) : "Any component the template allows");
        return html + "</div>";
    }

    function pairsCard(title, note, pairs) {
        if (!pairs || !pairs.length) return "";
        var html = '<div class="dept-lib-info-card"><h3 class="dept-lib-info-card__title">' + esc(title) + "</h3>";
        if (note) html += '<p class="dept-lib-fields__note">' + esc(note) + "</p>";
        for (var i = 0; i < pairs.length; i++) html += infoRow(pairs[i].name, esc(pairs[i].value));
        return html + "</div>";
    }

    function partsCard(parts) {
        if (!parts || !parts.length) return "";
        var html = '<div class="dept-lib-info-card"><h3 class="dept-lib-info-card__title">What the component is made of</h3><ul class="dept-lib-parts">';
        for (var i = 0; i < parts.length; i++) {
            html += '<li class="dept-lib-parts__item dept-lib-parts__item--' + esc(parts[i].kind) + '"><code>' + esc(parts[i].name) + "</code><span>" + esc(parts[i].detail) + "</span></li>";
        }
        return html + "</ul></div>";
    }

    function propertiesCard(props) {
        if (!props || !props.length) return "";
        var html = '<details class="dept-lib-info-card dept-lib-props"><summary class="dept-lib-props__summary">All component properties (' + props.length + ")</summary>";
        for (var i = 0; i < props.length; i++) html += infoRow(props[i].name, "<code>" + esc(props[i].value) + "</code>");
        return html + "</details>";
    }

    function techGroup(comp, pagePath) {
        var t = comp.technical || {};
        var html = '<div class="dept-lib-audience-group dept-lib-audience-group--tech" id="dept-lib-tech">';
        html += '<div class="dept-lib-audience-group__head"><span class="dept-lib-audience-group__eyebrow">For Tech</span>' +
            '<p class="dept-lib-audience-group__desc">Implementation details \u2014 what it is built on, what it defines, how it behaves, relationships and code snippets.</p></div>';
        html += '<div class="dept-lib-audience-group__body">';

        html += techFacts(comp, t);
        html += chainSection(comp, t);
        html += pairsCard("Editor behaviour", "How the component behaves in the page editor.", t.editConfig);
        html += partsCard(t.parts);
        html += relationshipsSection(comp, pagePath);
        html += propertiesCard(t.properties);

        html += '<div class="dept-lib-code-section"><div class="dept-lib-code-section__header"><h3 class="dept-lib-code-section__title">HTL Usage</h3><button class="dept-lib-code-section__copy">Copy</button></div>';
        var leafName = String(comp.name).split("/").pop();
        html += "<pre><code>" + esc('<sly data-sly-resource="${\'' + leafName + '\' @ resourceType=\'' + comp.resourceType + '\'}"/>') + "</code></pre></div>";

        html += '<div class="dept-lib-code-section"><div class="dept-lib-code-section__header"><h3 class="dept-lib-code-section__title">Content XML</h3><button class="dept-lib-code-section__copy">Copy</button></div>';
        html += "<pre><code>" + esc("<" + leafName + "\n    jcr:primaryType=\"nt:unstructured\"\n    sling:resourceType=\"" + comp.resourceType + "\"/>") + "</code></pre></div>";

        return html + "</div></div>";
    }

    /* ------ preview carousel (one image at a time; desktop / mobile / …) ------ */
    function carouselSection(comp) {
        var imgs = comp.layouts || [];
        if (imgs.length === 0) return "";
        var many = imgs.length > 1;
        var html = '<div class="dept-lib-carousel" tabindex="0">';
        html += '<div class="dept-lib-carousel__head"><h3 class="dept-lib-carousel__title">Preview</h3>' +
            '<span class="dept-lib-carousel__counter"><b class="dept-lib-carousel__index">1</b> / ' + imgs.length + "</span></div>";
        html += '<div class="dept-lib-carousel__viewport">';
        if (many) html += '<button type="button" class="dept-lib-carousel__nav dept-lib-carousel__nav--prev" aria-label="Previous"><svg aria-hidden="true" focusable="false" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="15 18 9 12 15 6"/></svg></button>';
        html += '<div class="dept-lib-carousel__stage">';
        for (var i = 0; i < imgs.length; i++) {
            html += '<img class="dept-lib-carousel__img' + (i === 0 ? " is-active" : "") + '" role="button" tabindex="0" src="' + esc(imgs[i].path) + '" alt="' + esc(imgs[i].name) + '" data-name="' + esc(imgs[i].name) + '" data-type="' + esc(imgs[i].type || "") + '" data-unpublished="' + (imgs[i].unpublished ? "1" : "") + '" loading="lazy"/>';
        }
        html += "</div>";
        if (many) html += '<button type="button" class="dept-lib-carousel__nav dept-lib-carousel__nav--next" aria-label="Next"><svg aria-hidden="true" focusable="false" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="9 6 15 12 9 18"/></svg></button>';
        html += "</div>";
        var firstType = imgs[0].type || "";
        html += '<div class="dept-lib-carousel__caption">' + (imgs[0].unpublished ? unpublishedBadge() + ' ' : '') + (firstType ? '<span class="dept-lib-carousel__badge dept-lib-carousel__badge--' + firstType + '">' + firstType.charAt(0).toUpperCase() + firstType.slice(1) + '</span> ' : '') + esc(imgs[0].name) + "</div>";
        if (many) {
            html += '<div class="dept-lib-carousel__dots">';
            for (var d = 0; d < imgs.length; d++) {
                html += '<button type="button" class="dept-lib-carousel__dot' + (d === 0 ? " is-active" : "") + '" data-i="' + d + '" aria-label="Image ' + (d + 1) + '"></button>';
            }
            html += "</div>";
        }
        return html + "</div>";
    }

    function bindCarousel() {
        var car = document.querySelector(".dept-lib-carousel");
        if (!car) return;
        var imgs = car.querySelectorAll(".dept-lib-carousel__img");
        var dots = car.querySelectorAll(".dept-lib-carousel__dot");
        var idxEl = car.querySelector(".dept-lib-carousel__index");
        var cap = car.querySelector(".dept-lib-carousel__caption");
        var cur = 0;
        function show(i) {
            if (i < 0) i = imgs.length - 1;
            if (i >= imgs.length) i = 0;
            cur = i;
            imgs.forEach(function (im, k) { im.classList.toggle("is-active", k === i); });
            dots.forEach(function (dt, k) { dt.classList.toggle("is-active", k === i); });
            if (idxEl) idxEl.textContent = i + 1;
            if (cap) {
                var imgType = imgs[i].getAttribute("data-type");
                var imgName = imgs[i].getAttribute("data-name");
                cap.innerHTML = (imgs[i].getAttribute("data-unpublished") ? unpublishedBadge() + ' ' : '') + (imgType ? '<span class="dept-lib-carousel__badge dept-lib-carousel__badge--' + imgType + '">' + imgType.charAt(0).toUpperCase() + imgType.slice(1) + '</span> ' : '') + esc(imgName);
            }
        }
        var prev = car.querySelector(".dept-lib-carousel__nav--prev");
        var next = car.querySelector(".dept-lib-carousel__nav--next");
        if (prev) prev.addEventListener("click", function () { show(cur - 1); });
        if (next) next.addEventListener("click", function () { show(cur + 1); });
        dots.forEach(function (dt) { dt.addEventListener("click", function () { show(parseInt(dt.getAttribute("data-i"), 10)); }); });
        car.addEventListener("keydown", function (e) {
            if (e.key === "ArrowLeft") show(cur - 1);
            if (e.key === "ArrowRight") show(cur + 1);
        });
    }

    /* Author only: the file exists but has not been published, so Publish will not show it. */
    function unpublishedBadge() {
        return '<span class="dept-lib-unpublished" title="This file is not published yet, so visitors on Publish do not see it">Not published</span>';
    }

    function infoRow(label, value) {
        return '<div class="dept-lib-info-card__row"><span class="dept-lib-info-card__label">' + esc(label) + '</span><span class="dept-lib-info-card__value">' + value + "</span></div>";
    }

    /* Where it's used: a compact summary + a button that opens the full, scrollable list in a
       modal (the list can run to thousands of pages, so it must not live inline on the page). */
    function usageSection(comp) {
        var count = comp.usageCount || 0;
        var html = '<div class="dept-lib-usage-card"><div class="dept-lib-usage-card__head">' +
            '<h3 class="dept-lib-usage-card__title">Where it’s used <span class="dept-lib-usage-card__count">' + count + "</span></h3>";
        if (count > 0) {
            html += '<button type="button" class="dept-lib-usage-card__view" data-usage-open>' +
                '<svg aria-hidden="true" focusable="false" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M4 6h16M4 12h16M4 18h16"/></svg>' +
                "View all pages</button>";
        }
        html += "</div>";
        html += count > 0
            ? '<p class="dept-lib-usage-card__hint">Instantiated on ' + count + (count === 1 ? " page" : " pages") + " across the sites. Open the list to browse and jump to any page.</p>"
            : '<p class="dept-lib-fields__empty">Not currently used on any page.</p>';
        return html + "</div>";
    }

    /* ------ "Where it's used" modal (shared, scrollable, filterable) ------ */
    var usagePages = [];
    var usageLabel = "";
    var usageModalReady = false;

    /* Prefer the absolute, cross-domain URL (already has .html) when the page's site has a
       domain configured server-side (see SiteDomainService); otherwise fall back to the old
       path-relative link, which only resolves when the catalog itself is browsed from the
       same host that serves /content directly (e.g. author/publish IP, localhost). */
    function usageHref(p) {
        if (p.url) return p.url;
        var path = String(p.path || "").split("/").map(encodeURIComponent).join("/");
        // On author the useful destination is the editor; on publish the mapped path is the best available guess.
        return (catalogData && catalogData.author ? "/editor.html" : "") + path + ".html";
    }

    function usageRow(p) {
        var href = esc(usageHref(p));
        return '<li class="dept-lib-usage-modal__item"><a href="' + href + '" target="_blank" rel="noopener">' +
            '<span class="dept-lib-usage-modal__item-title">' + esc(p.title || p.path) + "</span>" +
            '<span class="dept-lib-usage-modal__item-path">' + esc(p.path) + "</span></a></li>";
    }

    function renderUsageRows(query) {
        var list = document.getElementById("dept-lib-usage-modal-list");
        if (!list) return;
        var needle = (query || "").toLowerCase();
        var out = "", shown = 0;
        for (var i = 0; i < usagePages.length; i++) {
            var p = usagePages[i];
            if (needle) {
                var hay = ((p.title || "") + " " + p.path).toLowerCase();
                if (hay.indexOf(needle) < 0) continue;
            }
            out += usageRow(p);
            shown++;
        }
        list.innerHTML = out || '<li class="dept-lib-usage-modal__empty">No pages match your filter.</li>';
        var countEl = document.getElementById("dept-lib-usage-modal-count");
        if (countEl) countEl.textContent = shown === usagePages.length ? shown : shown + " / " + usagePages.length;
    }

    function openUsageModal() {
        var modal = document.getElementById("dept-lib-usage-modal");
        if (!modal) return;
        var titleEl = modal.querySelector(".dept-lib-usage-modal__title");
        var filterEl = modal.querySelector(".dept-lib-usage-modal__filter");
        if (titleEl) titleEl.textContent = "Where it’s used" + (usageLabel ? " — " + usageLabel : "");
        if (filterEl) filterEl.value = "";
        renderUsageRows("");
        rememberFocus();
        modal.classList.add("dept-lib-usage-modal--open");
        modal.setAttribute("aria-hidden", "false");
        document.body.style.overflow = "hidden";
        if (filterEl) filterEl.focus();
    }

    function closeUsageModal() {
        var modal = document.getElementById("dept-lib-usage-modal");
        if (!modal) return;
        modal.classList.remove("dept-lib-usage-modal--open");
        modal.setAttribute("aria-hidden", "true");
        document.body.style.overflow = "";
        restoreFocus();
    }

    function ensureUsageModal() {
        if (usageModalReady) return;
        var modal = document.getElementById("dept-lib-usage-modal");
        if (!modal) return;
        var closeEl = modal.querySelector(".dept-lib-usage-modal__close");
        var backdrop = modal.querySelector(".dept-lib-usage-modal__backdrop");
        var filterEl = modal.querySelector(".dept-lib-usage-modal__filter");
        if (closeEl) closeEl.addEventListener("click", closeUsageModal);
        if (backdrop) backdrop.addEventListener("click", closeUsageModal);
        if (filterEl) filterEl.addEventListener("input", function () { renderUsageRows(filterEl.value); });
        document.addEventListener("keydown", function (e) {
            if (e.key === "Escape" && modal.classList.contains("dept-lib-usage-modal--open")) closeUsageModal();
        });
        usageModalReady = true;
    }

    function bindUsageModal(comp) {
        ensureUsageModal();
        usagePages = comp.usages || [];
        usageLabel = comp.title || comp.name || "";
        var openers = document.querySelectorAll("[data-usage-open]");
        for (var i = 0; i < openers.length; i++) openers[i].addEventListener("click", openUsageModal);
    }

    /* Relationships: components that share this component's super type ("built on the
       same core component"), plus same-named variants in other website categories. */
    function relationshipsSection(comp, pagePath) {
        if (!catalogData || !catalogData.components) return "";
        var all = catalogData.components;
        var siblings = [], variants = [];
        var leaf = (comp.name || "").split("/").pop();
        for (var i = 0; i < all.length; i++) {
            var other = all[i];
            if (other.name === comp.name) continue;
            if (comp.superType && other.superType === comp.superType) siblings.push(other);
            else if (leaf && (other.name || "").split("/").pop() === leaf) variants.push(other);
        }
        if (siblings.length === 0 && variants.length === 0) return "";
        var html = '<div class="dept-lib-relations"><h3 class="dept-lib-relations__title">Relationships</h3>';
        html += relationGroup("Built on the same core component", comp.superType, siblings, pagePath);
        html += relationGroup("Variants in other categories", leaf, variants, pagePath);
        return html + "</div>";
    }

    function relationGroup(label, hint, list, pagePath) {
        if (!list || list.length === 0) return "";
        var html = '<div class="dept-lib-relations__group"><h4 class="dept-lib-relations__label">' + esc(label);
        if (hint) html += ' <code>' + esc(hint) + "</code>";
        html += "</h4><ul class=\"dept-lib-relations__list\">";
        for (var i = 0; i < list.length && i < 24; i++) {
            var c = list[i];
            html += '<li><a href="' + esc(detailHref(pagePath, c.name)) + '">' +
                esc(c.title) + ' <span class="dept-lib-relations__cat">' + esc(c.category || "") + "</span></a></li>";
        }
        if (list.length > 24) html += "<li>… and " + (list.length - 24) + " more</li>";
        return html + "</ul></div>";
    }

    function statusDot(yes) {
        return '<span class="dept-lib-status"><span class="dept-lib-status__dot dept-lib-status__dot--' + (yes ? "yes" : "no") + '"></span>' + (yes ? "Yes" : "No") + "</span>";
    }

    function bindCopyButtons() {
        var btns = document.querySelectorAll(".dept-lib-code-section__copy");
        btns.forEach(function (btn) {
            btn.addEventListener("click", function () {
                var pre = this.closest(".dept-lib-code-section").querySelector("pre");
                if (!pre) return;
                copyText(pre.textContent).then(function () {
                    btn.textContent = "Copied!";
                    setTimeout(function () { btn.textContent = "Copy"; }, 2000);
                }, function () {
                    showToast("Copy is blocked here - select the code and press Ctrl+C");
                });
            });
        });
    }

    function bindLightbox() {
        var lightbox = document.getElementById("dept-lib-lightbox");
        if (!lightbox) return;
        var items = document.querySelectorAll(".dept-lib-carousel__img");
        if (items.length === 0) return;

        var lbImg = lightbox.querySelector(".dept-lib-lightbox__content img");
        var lbCaption = lightbox.querySelector(".dept-lib-lightbox__caption");
        var lbClose = lightbox.querySelector(".dept-lib-lightbox__close");
        var lbBackdrop = lightbox.querySelector(".dept-lib-lightbox__backdrop");
        var lbPrev = lightbox.querySelector(".dept-lib-lightbox__nav--prev");
        var lbNext = lightbox.querySelector(".dept-lib-lightbox__nav--next");
        var images = [];
        var current = 0;

        items.forEach(function (item) {
            images.push({ src: item.src, alt: item.alt, label: item.dataset.name || item.alt || "", type: item.dataset.type || "" });
        });

        function open(idx) {
            if (idx < 0 || idx >= images.length) return;
            current = idx;
            lbImg.src = images[idx].src;
            lbImg.alt = images[idx].alt;
            var t = images[idx].type;
            rememberFocus();
            lbCaption.innerHTML = (t ? '<span class="dept-lib-carousel__badge dept-lib-carousel__badge--' + t + '">' + t.charAt(0).toUpperCase() + t.slice(1) + '</span> ' : '') + esc(images[idx].label || images[idx].alt);
            lightbox.classList.add("dept-lib-lightbox--open");
            lightbox.setAttribute("aria-hidden", "false");
            document.body.style.overflow = "hidden";
            lbPrev.style.display = current > 0 ? "" : "none";
            lbNext.style.display = current < images.length - 1 ? "" : "none";
            lbClose.focus();
        }
        function close() { lightbox.classList.remove("dept-lib-lightbox--open"); lightbox.setAttribute("aria-hidden", "true"); document.body.style.overflow = ""; restoreFocus(); }

        items.forEach(function (item, idx) {
            item.addEventListener("click", function () { open(idx); });
            item.addEventListener("keydown", function (e) {
                if (e.key === "Enter" || e.key === " ") { e.preventDefault(); open(idx); }
            });
        });
        lbClose.addEventListener("click", close);
        lbBackdrop.addEventListener("click", close);
        lbPrev.addEventListener("click", function () { open(current - 1); });
        lbNext.addEventListener("click", function () { open(current + 1); });
        document.addEventListener("keydown", function (e) {
            if (!lightbox.classList.contains("dept-lib-lightbox--open")) return;
            if (e.key === "Escape") close();
            if (e.key === "ArrowLeft") open(current - 1);
            if (e.key === "ArrowRight") open(current + 1);
        });
    }

    /* ====================================================
       KEYBOARD SHORTCUTS — global navigation
       ==================================================== */
    function bindKeyboardShortcuts() {
        var input = document.querySelector(".dept-lib-search__input");
        var helpModal = document.getElementById("dept-lib-shortcuts-modal");
        var focusedIdx = -1;

        function getVisibleCards() {
            var arr = [];
            document.querySelectorAll(".dept-lib-card").forEach(function (c) { if (c.style.display !== "none") arr.push(c); });
            return arr;
        }

        function setCardFocus(visible, idx) {
            visible.forEach(function (c) { c.classList.remove("dept-lib-card--focused"); });
            if (idx >= 0 && idx < visible.length) {
                visible[idx].classList.add("dept-lib-card--focused");
                visible[idx].scrollIntoView({ block: "nearest", behavior: "smooth" });
            }
        }

        document.addEventListener("keydown", function (e) {
            var tag = e.target.tagName;
            var isInput = tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT" || e.target.isContentEditable;
            var anyModalOpen = document.querySelector(".dept-lib-lightbox--open, .dept-lib-usage-modal--open");
            var openDialog = document.querySelector(".dept-lib-lightbox--open, .dept-lib-usage-modal--open, .dept-lib-shortcuts--open");
            if (openDialog) trapFocus(openDialog, e);
            // The listing shortcuts only make sense while the listing (and its toolbar) is on screen.
            var toolbar = document.getElementById("dept-lib-toolbar");
            var listingVisible = !!toolbar && toolbar.style.display !== "none";

            if (e.key === "Escape") {
                if (helpModal && helpModal.classList.contains("dept-lib-shortcuts--open")) {
                    setShortcutsOpen(false); e.preventDefault(); return;
                }
                // An open dialog handles its own Escape; never also clear the search behind it.
                if (anyModalOpen) return;
                // Only the search box clears itself: Escape in a facet select or any other field must not wipe the search.
                if (input && e.target === input) {
                    input.value = ""; input.dispatchEvent(new Event("input")); input.blur();
                    focusedIdx = -1; setCardFocus(getVisibleCards(), -1); e.preventDefault(); return;
                }
            }
            if (anyModalOpen) return;
            if (!isInput && listingVisible) {
                if (e.key === "/") { e.preventDefault(); if (input) input.focus(); return; }
                if (e.key === "?") { e.preventDefault(); setShortcutsOpen(!(helpModal && helpModal.classList.contains("dept-lib-shortcuts--open"))); return; }
                if (e.key === "f" && !e.ctrlKey && !e.metaKey) {
                    var favPill = document.querySelector(".dept-lib-pill--fav");
                    if (favPill) { favPill.click(); e.preventDefault(); }
                    return;
                }
            }
            if (input && document.activeElement === input) {
                var visible = getVisibleCards();
                if (e.key === "ArrowDown") { e.preventDefault(); focusedIdx = Math.min(focusedIdx + 1, visible.length - 1); setCardFocus(visible, focusedIdx); }
                else if (e.key === "ArrowUp") { e.preventDefault(); focusedIdx = Math.max(focusedIdx - 1, 0); setCardFocus(visible, focusedIdx); }
                else if (e.key === "Enter" && focusedIdx >= 0 && focusedIdx < visible.length) {
                    e.preventDefault();
                    var link = visible[focusedIdx].querySelector(".dept-lib-card__link");
                    if (link) link.click();
                }
            }
        });
    }

    function setShortcutsOpen(open) {
        var modal = document.getElementById("dept-lib-shortcuts-modal");
        if (!modal) return;
        if (open) rememberFocus();
        modal.classList.toggle("dept-lib-shortcuts--open", open);
        // aria-hidden must follow visibility, otherwise assistive tech skips a dialog that is on screen.
        modal.setAttribute("aria-hidden", open ? "false" : "true");
        if (open) {
            var close = modal.querySelector(".dept-lib-shortcuts-modal__close");
            if (close) close.focus();
        } else {
            restoreFocus();
        }
    }

    function bindShortcutsModal() {
        var modal = document.getElementById("dept-lib-shortcuts-modal");
        if (!modal) return;
        var closeBtn = modal.querySelector(".dept-lib-shortcuts-modal__close");
        var backdrop = modal.querySelector(".dept-lib-shortcuts-modal__backdrop");
        if (closeBtn) closeBtn.addEventListener("click", function () { setShortcutsOpen(false); });
        if (backdrop) backdrop.addEventListener("click", function () { setShortcutsOpen(false); });
    }

    /* ====================================================
       INIT
       ==================================================== */
    /* ------ sticky brand bar: reveal on scroll ------ */
    function bindTopbar() {
        var bar = document.getElementById("dept-lib-topbar");
        // the bar shows the title the authors wrote at the top of the page
        var authored = document.querySelector(".dept-lib-slot--hero h1.cmp-title__text");
        var barTitle = bar ? bar.querySelector(".dept-lib-topbar__title") : null;
        if (authored && barTitle && authored.textContent.trim()) barTitle.textContent = authored.textContent.trim();
        if (!bar) return;
        var toggle = function () {
            bar.classList.toggle("dept-lib-topbar--visible", window.scrollY > 200);
        };
        window.addEventListener("scroll", toggle, { passive: true });
        toggle();
    }

    function readData() {
        var el = document.getElementById("dept-lib-data");
        if (!el) return null;
        try { return JSON.parse(el.textContent); } catch (e) { return null; }
    }

    function showProblem(message) {
        var main = document.getElementById("dept-lib-main");
        var toolbar = document.getElementById("dept-lib-toolbar");
        if (toolbar) toolbar.style.display = "none";
        if (main) {
            main.innerHTML = '<div class="dept-lib-empty"><svg aria-hidden="true" focusable="false" class="dept-lib-empty__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/></svg><h3 class="dept-lib-empty__title">The component library is not available</h3><p class="dept-lib-empty__desc">' + esc(message) + "</p></div>";
        }
    }

    function start() {
        bindTopbar();
        bindKeyboardShortcuts();
        bindShortcutsModal();
        if (!getPagePath()) return;
        var data = readData();
        if (!data) { showProblem("The page data could not be read."); return; }
        if (data.problem) { showProblem(data.problem); return; }
        catalogData = data;
        var suffix = getSuffix();
        if (!suffix) { renderListing(data); return; }
        var found = null;
        for (var i = 0; i < data.components.length; i++) {
            if (data.components[i].name === suffix) { found = data.components[i]; break; }
        }
        if (found) renderDetail(found); else renderNotFound(suffix);
    }

    if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", start); else start();

    function renderNotFound(name) {

        var main = document.getElementById("dept-lib-main");
        if (!main) return;
        var toolbar = document.getElementById("dept-lib-toolbar");
        if (toolbar) toolbar.style.display = "none";
        main.innerHTML = '<div class="dept-lib-empty"><h3 class="dept-lib-empty__title">Component not found</h3>' +
            '<p class="dept-lib-empty__desc">No component named <code>' + esc(name) + '</code> is in the catalog. It may have been renamed, removed, or hidden.</p>' +
            '<p><a href="' + esc(getPagePath()) + '.html">Back to the Component Library</a></p></div>';
    }

    /* Walks sling:resourceSuperType through the catalog's own components; the last entry is whatever the catalog
       cannot resolve further (typically a Core Component). */
    function superTypeChainOf(comp) {
        var chain = [];
        if (!comp || !comp.superType) return chain;
        var byType = {};
        var list = (catalogData && catalogData.components) || [];
        for (var i = 0; i < list.length; i++) byType[list[i].resourceType] = list[i];
        var current = String(comp.superType).replace(/^\/(apps|libs)\//, "");
        for (var depth = 0; current && depth < 8; depth++) {
            chain.push(current);
            var parent = byType[current];
            current = parent && parent.superType ? String(parent.superType).replace(/^\/(apps|libs)\//, "") : "";
        }
        return chain;
    }


    window.DEPT_LIBRARY = { md2html: md2html };

    /* Test seam: lets the generated script's pure helpers be exercised without a browser. Inert unless a test sets the flag. */
    if (typeof window !== "undefined" && window.__DEPT_LIBRARY_TEST__ === true) {
        window.__DEPT_LIBRARY_TEST__ = {
            esc: esc, detailHref: detailHref, cardCompare: cardCompare, formatDate: formatDate,
            getSuffix: getSuffix, superTypeChainOf: superTypeChainOf, fuzzyScore: fuzzyScore,
            usageHref: usageHref, badgeStyle: badgeStyle, badgeClass: badgeClass, renderCard: renderCard, staleNotice: staleNotice,
            md2html: md2html, shownSections: shownSections, requestedSections: requestedSections, sectionsQuery: sectionsQuery,
            setCatalog: function (data) { catalogData = data; }
        };
    }
})();
