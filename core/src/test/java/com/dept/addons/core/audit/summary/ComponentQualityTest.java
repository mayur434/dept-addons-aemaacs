package com.dept.addons.core.audit.summary;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.dept.addons.core.audit.component.ComponentInfo;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ComponentQualityTest {

    @Test
    void thePartsAddUpToOneHundred() {
        ComponentInfo c = new ComponentInfo();
        assertEquals(0, ComponentQuality.score(c));
        assertEquals(Arrays.asList("authoring dialog", "component group", "README", "description"), ComponentQuality.missing(c));
        c.hasDialog = true;
        assertEquals(40, ComponentQuality.score(c));
        c.group = ".hidden";
        assertEquals(70, ComponentQuality.score(c));
        c.hasReadme = true;
        assertEquals(90, ComponentQuality.score(c));
        c.description = "What it is for";
        assertEquals(100, ComponentQuality.score(c));
        assertEquals(0, ComponentQuality.missing(c).size());
    }

    @Test
    void anInheritedDialogCountsAndAClassicOneDoesNot() {
        ComponentInfo inherited = new ComponentInfo();
        inherited.dialogInherited = true;
        assertEquals(40, ComponentQuality.score(inherited));
        ComponentInfo classic = new ComponentInfo();
        classic.hasClassicDialog = true;
        assertEquals(0, ComponentQuality.score(classic));
    }
}
