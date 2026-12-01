package com.dept.addons.core.audit.component;

import com.dept.addons.core.common.util.ResourceTypes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a resource type tells about a component: whether it ships with AEM, whether it is deprecated, whether a newer Core
 * Component version exists. The lists are the reference engine's, and are advisory.
 */
public final class ComponentTypes {

    private static final List<String> SHIPPED = Arrays.asList("core/wcm/components/", "core/cif/components/",
            "core/email/components/", "core/fd/components/", "wcm/foundation/components/", "foundation/components/",
            "commerce/components/", "cq/experience-fragments/", "dam/cfm/", "fd/af/", "social/commons/components/",
            "core/wcm/sandbox/", "core/franklin/", "cq/gui/components/", "cq/wcm/", "cq/Page", "granite/ui/components/",
            "wcm/msm/", "wcm/core/components/", "dam/components/", "dam/gui/", "cq/personalization/", "cq/cloudserviceconfigs/");

    private static final Set<String> LEGACY_WCM_FOUNDATION = new HashSet<String>(Arrays.asList("text", "image", "textimage", "title",
            "download", "list", "flash", "table", "sitemap", "carousel", "reference", "logo", "search", "toolbar", "breadcrumb",
            "profile", "form", "external", "embed", "iparsys", "colctrl", "mobile", "video", "slideshow", "chart", "accordion",
            "tagcloud", "teaser"));

    private static final Pattern CORE_VERSION = Pattern.compile("^core/wcm/components/([a-z]+)/v(\\d{1,4})/");
    private static final Pattern VERSION_FOLDER = Pattern.compile("(?i)v\\d+");
    private static final Map<String, Integer> LATEST = new HashMap<String, Integer>();

    static {
        String[] latest = {"accordion=1", "breadcrumb=3", "button=2", "carousel=1", "container=2", "download=2", "embed=3",
                "image=3", "languagenavigation=2", "list=4", "navigation=2", "page=3", "tabs=1", "teaser=2", "text=2", "title=3"};
        for (String entry : latest) {
            String[] parts = entry.split("=");
            LATEST.put(parts[0], Integer.valueOf(parts[1]));
        }
    }

    private ComponentTypes() {
    }

    /** So that {@code /apps/x/y}, {@code /libs/x/y} and {@code x/y} compare equal. */
    public static String normalise(String resourceType) {
        String type = ResourceTypes.normalise(resourceType == null ? "" : resourceType.trim());
        int from = 0;
        int to = type.length();
        while (from < to && type.charAt(from) == '/') {
            from++;
        }
        while (to > from && type.charAt(to - 1) == '/') {
            to--;
        }
        return type.substring(from, to);
    }

    /** True for a component that ships with AEM or the Core Components. */
    public static boolean isShipped(String resourceType) {
        String type = normalise(resourceType);
        for (String prefix : SHIPPED) {
            if (type.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /** True for a deprecated foundation component. */
    public static boolean isLegacy(String resourceType) {
        String type = normalise(resourceType);
        if (type.startsWith("foundation/components/")) {
            return true;
        }
        String foundation = "wcm/foundation/components/";
        if (type.startsWith(foundation)) {
            String rest = type.substring(foundation.length());
            int slash = rest.indexOf('/');
            return LEGACY_WCM_FOUNDATION.contains(slash < 0 ? rest : rest.substring(0, slash));
        }
        return false;
    }

    /** Advice when a Core Component base is older than the latest known version; empty otherwise. */
    public static String coreVersionHint(String shippedBase) {
        Matcher m = CORE_VERSION.matcher(normalise(shippedBase));
        if (!m.find()) {
            return "";
        }
        Integer latest = LATEST.get(m.group(1));
        int current = Integer.parseInt(m.group(2));
        if (latest == null || current >= latest.intValue()) {
            return "";
        }
        return "Core " + m.group(1) + " v" + current + " → v" + latest
                + " available (advisory; verify against your Core Components release)";
    }

    /** {@code teaser/v2} is a {@code teaser}: versioned proxies are grouped by what they are. */
    public static String baseName(String name) {
        List<String> segments = new ArrayList<String>();
        for (String segment : name.split("/")) {
            if (!segment.isEmpty()) {
                segments.add(segment);
            }
        }
        while (segments.size() > 1 && VERSION_FOLDER.matcher(segments.get(segments.size() - 1)).matches()) {
            segments.remove(segments.size() - 1);
        }
        return segments.isEmpty() ? name : segments.get(segments.size() - 1);
    }
}
