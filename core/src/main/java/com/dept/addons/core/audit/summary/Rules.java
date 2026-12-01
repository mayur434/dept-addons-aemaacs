package com.dept.addons.core.audit.summary;

import com.dept.addons.core.audit.component.Classification;
import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.component.ComponentTypes;
import com.dept.addons.core.audit.component.Duplicate;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.FragmentInfo;
import com.dept.addons.core.audit.result.TemplateInfo;
import java.util.HashMap;
import java.util.Map;

/**
 * What each word of the reports means, defined once: the summary counts with these rules and the workbook lists with them, so
 * a figure and the rows behind it cannot disagree.
 *
 * <p>Whether something is used is always judged on everything the run read. The page status filter narrows the lists of
 * page paths only, so a page count here is the number of live and not live pages together, never the length of such a list.
 */
public final class Rules {

    /** Two components that are not identical and share at least this share of their files are near-identical. */
    public static final int NEAR_SIMILARITY = 80;
    /** A component on fewer pages than this is rarely used. */
    public static final int LOW_USE_PAGES = 3;
    /** A longer super type chain than this is deep. */
    public static final int DEEP_CHAIN = 3;

    private Rules() {
    }

    public static boolean componentsRead(AuditResult result) {
        return result.componentsRead && result.components != null;
    }

    /**
     * Whether the run can say that something is unused. With a template filter only the pages of the chosen templates are
     * read, so what is on none of them may well be used elsewhere.
     */
    public static boolean judgesUnused(AuditResult result) {
        return result.templateFilter.isEmpty();
    }

    /** Whether missing and deprecated resource types were looked for: a component filter looks up the chosen ones only. */
    public static boolean looksForMissingTypes(AuditResult result) {
        return result.usageRead && result.componentFilter.isEmpty() && result.componentGroupFilter.isEmpty();
    }

    public static Map<String, ComponentUsage> usageByType(AuditResult result) {
        Map<String, ComponentUsage> usage = new HashMap<String, ComponentUsage>();
        for (ComponentUsage u : result.usage) {
            usage.put(u.resourceType, u);
        }
        return usage;
    }

    /** Every page read that holds the component. */
    public static int pagesOf(ComponentUsage u) {
        return u == null ? 0 : Math.max(u.pages.size(), u.livePages + u.notLivePages);
    }

    /** Every page read that is made from the template. */
    public static int pagesOf(TemplateInfo template) {
        return Math.max(template.usedByPages.size(), template.livePages + template.notLivePages);
    }

    /** Every page read that includes the fragment. */
    public static int pagesOf(FragmentInfo fragment) {
        return Math.max(fragment.usedOnPages.size(), fragment.usedOnLivePages + fragment.usedOnNotLivePages);
    }

    /** {@link ComponentUsage#UNUSED} for a component without a usage record. */
    public static String usageStatus(ComponentUsage u) {
        return u == null ? ComponentUsage.UNUSED : u.status;
    }

    /** No page and no Experience Fragment variation read is made from it. */
    public static boolean isUnused(TemplateInfo template) {
        return pagesOf(template) == 0 && template.fragmentVariations == 0;
    }

    /** Included by no page, template or other fragment. */
    public static boolean isUnused(FragmentInfo fragment) {
        return pagesOf(fragment) == 0 && fragment.usedInTemplates.isEmpty() && fragment.usedInFragments.isEmpty();
    }

    public static boolean isStaticInUse(TemplateInfo template) {
        return TemplateInfo.STATIC.equals(template.kind) && !isUnused(template);
    }

    /** An editable template in draft or disabled that has pages. */
    public static boolean isNotReleasedInUse(TemplateInfo template) {
        return TemplateInfo.EDITABLE.equals(template.kind) && !isUnused(template)
                && ("draft".equals(template.status) || "disabled".equals(template.status));
    }

    public static boolean is(ComponentInfo c, Classification kind) {
        return kind.getId().equals(c.classification);
    }

    public static boolean isWithoutDialog(ComponentInfo c) {
        return is(c, Classification.CUSTOM) && !c.hasDialog && !c.dialogInherited && !c.hasClassicDialog;
    }

    public static boolean isWithoutGroup(ComponentInfo c) {
        return !is(c, Classification.OOTB) && (c.group == null || c.group.trim().isEmpty());
    }

    public static boolean isJspOnly(ComponentInfo c) {
        return c.hasJsp && !c.hasHtl;
    }

    public static boolean isDeprecated(ComponentInfo c) {
        if (ComponentTypes.isLegacy(c.superType)) {
            return true;
        }
        for (String ancestor : c.superTypeChain) {
            if (ComponentTypes.isLegacy(ancestor)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isOnOldCore(ComponentInfo c) {
        return c.coreVersionHint != null && !c.coreVersionHint.isEmpty();
    }

    public static boolean isDeeplyInherited(ComponentInfo c) {
        return c.superTypeChain.size() > DEEP_CHAIN;
    }

    public static boolean isUnusedCustom(ComponentInfo c, ComponentUsage u) {
        return is(c, Classification.CUSTOM) && ComponentUsage.UNUSED.equals(usageStatus(u));
    }

    /** Unused, no overlay, and still allowed by a template policy. */
    public static boolean isUnusedButOffered(ComponentInfo c, ComponentUsage u) {
        return u != null && u.policyAllowed && ComponentUsage.UNUSED.equals(u.status) && !is(c, Classification.OOTB);
    }

    /** Used on fewer than {@link #LOW_USE_PAGES} pages; one used only through others is not counted. */
    public static boolean isRarelyUsed(ComponentUsage u) {
        return !ComponentUsage.INDIRECT.equals(usageStatus(u)) && pagesOf(u) < LOW_USE_PAGES;
    }

    public static boolean isIdentical(Duplicate pair) {
        return "exact".equals(pair.kind);
    }

    public static boolean isNearIdentical(Duplicate pair) {
        return !isIdentical(pair) && pair.similarity >= NEAR_SIMILARITY;
    }
}
