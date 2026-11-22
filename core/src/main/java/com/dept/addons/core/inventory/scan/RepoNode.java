package com.dept.addons.core.inventory.scan;

/**
 * The few things the scan needs from a repository node. On AEM it is a thin adapter over a Sling {@code Resource}; in the
 * tests it is an in-memory tree. Keeping the walk independent of Sling makes it testable on a build machine and keeps
 * the same bytecode on every platform.
 *
 * <p>Contract for implementations: {@link #children()} must be lazy (never load a whole level into memory) and must not
 * return {@code null}.
 */
public interface RepoNode {

    String path();

    String name();

    /** The {@code jcr:primaryType}, or null. */
    String primaryType();

    /** A single-valued string property, or null when missing or not a string. */
    String string(String property);

    /** True when the property is a boolean true or the text "true"; false when missing. */
    boolean bool(String property);

    /** A date property as epoch milliseconds, or 0 when missing. */
    long millis(String property);

    /** A multi-valued or single-valued string property as a list; empty when missing. */
    java.util.List<String> strings(String property);

    /** The child with this name, or null. A direct lookup: never iterates the siblings. */
    RepoNode child(String name);

    /** The children, in repository order, produced lazily. */
    Iterable<RepoNode> children();
}
