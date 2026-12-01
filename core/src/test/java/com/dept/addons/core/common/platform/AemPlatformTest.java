package com.dept.addons.core.common.platform;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.adobe.granite.license.ProductInfo;
import com.adobe.granite.license.ProductInfoProvider;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Version;

class AemPlatformTest {

    @Test
    void anInstanceThatDoesNotSayIsNotTakenForCloudService() {
        assertFalse(AemPlatform.isCloudService(null));
        ProductInfoProvider silent = mock(ProductInfoProvider.class);
        assertFalse(AemPlatform.isCloudService(silent));
        when(silent.getProductInfo()).thenReturn(mock(ProductInfo.class));
        assertFalse(AemPlatform.isCloudService(silent));
    }

    @Test
    void releasesNumberedByYearAreCloudService() {
        assertTrue(AemPlatform.isCloudService(provider(new Version(2026, 11, 29643))));
        assertFalse(AemPlatform.isCloudService(provider(new Version(6, 5, 25))));
    }

    @Test
    void onlyAnUnfilledPlaceholderIsUnresolved() {
        assertTrue(EnvironmentPlaceholders.isUnresolved(" $[env:X;default=1]"));
        assertTrue(EnvironmentPlaceholders.isUnresolved("$[secret:X]"));
        assertFalse(EnvironmentPlaceholders.isUnresolved("false"));
        assertFalse(EnvironmentPlaceholders.isUnresolved(null));
    }

    private static ProductInfoProvider provider(Version version) {
        ProductInfo info = mock(ProductInfo.class);
        when(info.getVersion()).thenReturn(version);
        ProductInfoProvider provider = mock(ProductInfoProvider.class);
        when(provider.getProductInfo()).thenReturn(info);
        return provider;
    }
}
