package com.dept.addons.core.platform;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** The flavour (aemaacs or aemams) and version this bundle was built as, from a file Maven fills in. */
public final class BuildInfo {

    private static final Properties PROPS = load();

    private BuildInfo() {
    }

    public static String flavour() {
        return PROPS.getProperty("flavour", "unknown");
    }

    public static String version() {
        return PROPS.getProperty("version", "unknown");
    }

    private static Properties load() {
        Properties p = new Properties();
        InputStream in = BuildInfo.class.getResourceAsStream("/dept-addons-build.properties");
        if (in != null) {
            try {
                p.load(in);
            } catch (IOException e) {
                // the defaults above are used
            } finally {
                try {
                    in.close();
                } catch (IOException ignored) {
                    // nothing to do
                }
            }
        }
        return p;
    }
}
