package com.dept.addons.core.inventory.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Instant;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class ManualRefreshStateTest {

    private final AemContext context = new AemContext();
    private static final Instant T1 = Instant.parse("2026-11-28T09:00:00Z");
    private static final Instant T2 = Instant.parse("2026-11-28T09:30:00Z");

    @Test
    void thereIsNothingBeforeTheFirstRefresh() {
        assertNull(ManualRefreshState.read(context.resourceResolver()));
    }

    @Test
    void theTimeAndThePersonAreRemembered() throws Exception {
        ManualRefreshState.write(context.resourceResolver(), T1, "admin");
        ManualRefreshState.Marker m = ManualRefreshState.read(context.resourceResolver());
        assertNotNull(m);
        assertEquals(T1, m.at);
        assertEquals("admin", m.by);
    }

    @Test
    void aLaterRefreshReplacesTheEarlierRecord() throws Exception {
        ManualRefreshState.write(context.resourceResolver(), T1, "admin");
        ManualRefreshState.write(context.resourceResolver(), T2, "maria");
        ManualRefreshState.Marker m = ManualRefreshState.read(context.resourceResolver());
        assertEquals(T2, m.at);
        assertEquals("maria", m.by);
    }

    @Test
    void whenNothingWasQueuedThePreviousRecordComesBack() throws Exception {
        ManualRefreshState.write(context.resourceResolver(), T1, "admin");
        ManualRefreshState.Marker before = ManualRefreshState.read(context.resourceResolver());
        ManualRefreshState.write(context.resourceResolver(), T2, "maria");
        ManualRefreshState.restore(context.resourceResolver(), before);
        ManualRefreshState.Marker m = ManualRefreshState.read(context.resourceResolver());
        assertEquals(T1, m.at);
        assertEquals("admin", m.by);
    }

    @Test
    void whenThereWasNoPreviousRecordRestoringRemovesIt() throws Exception {
        ManualRefreshState.write(context.resourceResolver(), T2, "maria");
        ManualRefreshState.restore(context.resourceResolver(), null);
        assertNull(ManualRefreshState.read(context.resourceResolver()));
    }

    @Test
    void anUnreadableTimeIsTreatedAsNoRecordNotAsAnError() throws Exception {
        ManualRefreshState.write(context.resourceResolver(), T1, "admin");
        ModifiableValueMap map = context.resourceResolver().getResource(ManualRefreshState.PATH).adaptTo(ModifiableValueMap.class);
        map.put("lastManualRefreshAt", "yesterday afternoon");
        context.resourceResolver().commit();
        assertNull(ManualRefreshState.read(context.resourceResolver()));
    }
}
