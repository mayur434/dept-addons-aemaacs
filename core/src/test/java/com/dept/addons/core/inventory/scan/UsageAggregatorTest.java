package com.dept.addons.core.inventory.scan;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.dept.addons.core.inventory.settings.WhereUsedMode;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class UsageAggregatorTest {

    private static Set<String> types(String... t) {
        return new HashSet<String>(Arrays.asList(t));
    }

    private static PageInfo page(String path, boolean published) {
        return new PageInfo(path, "T " + path, published);
    }

    @Test
    void publishedModeCountsOnlyPublishedPages() {
        UsageAggregator u = new UsageAggregator(WhereUsedMode.PUBLISHED, 10);
        u.page(page("/content/a", true), types("acme/c/hero"));
        u.page(page("/content/b", false), types("acme/c/hero"));
        assertEquals(1, u.of("acme/c/hero").total());
        assertEquals(1, u.of("acme/c/hero").pages().size());
        assertEquals(2, u.pagesSeen());
        assertEquals(1, u.pagesCounted());
    }

    @Test
    void allModeCountsEveryPage() {
        UsageAggregator u = new UsageAggregator(WhereUsedMode.ALL, 10);
        u.page(page("/content/a", true), types("acme/c/hero"));
        u.page(page("/content/b", false), types("acme/c/hero"));
        assertEquals(2, u.of("acme/c/hero").total());
    }

    @Test
    void countsOnlyKeepsNoPageList() {
        UsageAggregator u = new UsageAggregator(WhereUsedMode.COUNTS_ONLY, 10);
        u.page(page("/content/a", true), types("acme/c/hero"));
        u.page(page("/content/b", true), types("acme/c/hero"));
        assertEquals(2, u.of("acme/c/hero").total());
        assertEquals(0, u.of("acme/c/hero").pages().size());
    }

    @Test
    void theListIsCappedButTheTotalIsNot() {
        UsageAggregator u = new UsageAggregator(WhereUsedMode.PUBLISHED, 3);
        for (int i = 0; i < 10; i++) {
            u.page(page("/content/p" + i, true), types("acme/c/hero"));
        }
        assertEquals(10, u.of("acme/c/hero").total());
        assertEquals(3, u.of("acme/c/hero").pages().size());
        assertEquals("/content/p0", u.of("acme/c/hero").pages().get(0).path);
    }

    @Test
    void anOverlayAndItsOriginalAreOneComponent() {
        UsageAggregator u = new UsageAggregator(WhereUsedMode.PUBLISHED, 10);
        u.page(page("/content/a", true), types("/apps/acme/c/hero", "acme/c/hero"));
        assertEquals(1, u.of("acme/c/hero").total(), "one page, counted once");
        assertEquals(1, u.of("/apps/acme/c/hero").total());
    }

    @Test
    void anUnknownComponentIsUsedZeroTimes() {
        assertEquals(0, new UsageAggregator(WhereUsedMode.ALL, 5).of("nothing/here").total());
    }
}
