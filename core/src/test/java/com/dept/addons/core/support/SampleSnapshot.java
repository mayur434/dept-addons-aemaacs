package com.dept.addons.core.support;

import com.dept.addons.core.inventory.snapshot.ComponentEntry;
import com.dept.addons.core.inventory.snapshot.DialogField;
import com.dept.addons.core.inventory.snapshot.PageRef;
import com.dept.addons.core.inventory.snapshot.ProjectStatus;
import com.dept.addons.core.inventory.snapshot.SnapshotBuilder;
import com.dept.addons.core.inventory.snapshot.SnapshotFiles;
import com.dept.addons.core.inventory.snapshot.SnapshotInput;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;

/** A small, complete snapshot (one project, one component, two pages) for tests of the reading side. */
public final class SampleSnapshot {

    private SampleSnapshot() {
    }

    public static SnapshotFiles snapshot(String title) {
        ComponentEntry e = ComponentEntry.builder("acme", "content/hero", "acme/components/content/hero").title(title).description("Big banner")
                .group("G").category("content", "Content").subCategory("G").superType("core/wcm/components/teaser/v2/teaser")
                .dialog(true, false, true, false, Arrays.asList(new DialogField("./title", "Headline", "granite/ui/x/textfield", true)))
                .governance("web", "active", "2.1.0", Arrays.asList("hero")).dates(1_700_000_000_000L, 1_760_000_000_000L)
                .quality(true, 90, "A", Collections.<String>emptyList())
                .usage(2, Arrays.asList(new PageRef("/content/acme/en", "Home"), new PageRef("/content/acme/en/a", "A"))).build();
        return SnapshotBuilder.build(new SnapshotInput(Instant.parse("2026-11-22T10:00:00Z"), "0.1.0", "Acme Library", "d", "published", "h",
                Collections.singletonList(new ProjectStatus("acme", ProjectStatus.State.OK, 1, "", "/content/dam/acme/catalog")), Arrays.asList(e)));
    }
}
