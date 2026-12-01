package com.dept.addons.core.common.platform;

import com.adobe.granite.license.ProductInfo;
import com.adobe.granite.license.ProductInfoProvider;
import org.osgi.framework.Version;

/**
 * Which AEM the code runs on, asked of the instance itself, so that one build of the sources can word its guidance for AEM
 * as a Cloud Service or for AEM 6.5. Nothing that protects the instance may depend on it.
 */
public final class AemPlatform {

    /** AEM as a Cloud Service numbers its releases by year; AEM 6.5 and 6.5 LTS are 6.x. */
    private static final int FIRST_CLOUD_MAJOR = 2000;

    private AemPlatform() {
    }

    /** False when the instance does not say, as well as on AEM 6.5. */
    public static boolean isCloudService(ProductInfoProvider provider) {
        ProductInfo product = provider == null ? null : provider.getProductInfo();
        Version version = product == null ? null : product.getVersion();
        return version != null && version.getMajor() >= FIRST_CLOUD_MAJOR;
    }
}
