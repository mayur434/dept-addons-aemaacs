package com.dept.addons.core.audit.settings;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The email addresses the audit accepts: plain ASCII addresses, and only in a domain the environment allows. Also masks
 * addresses, so that none is ever written to a log.
 */
public final class EmailAddresses {

    private static final int MAX_ADDRESS = 254;
    private static final int MAX_LOCAL = 64;
    private static final String ATOM = "[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+";
    private static final String LABEL = "[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?";
    private static final String DOMAIN = "(?:" + LABEL + "\\.)+(?:[A-Za-z]{2,63}|[Xx][Nn]--[A-Za-z0-9-]{2,59})";
    private static final Pattern ADDRESS = Pattern.compile(ATOM + "(?:\\." + ATOM + ")*@" + DOMAIN);
    private static final Pattern DOMAIN_ONLY = Pattern.compile(DOMAIN);
    private static final Pattern IN_TEXT = Pattern.compile("[^\\s<>()\\[\\],;:\"=@]+@([^\\s<>()\\[\\],;:\"'=@]+)");

    private EmailAddresses() {
    }

    public static boolean isValid(String address) {
        return address != null && address.length() <= MAX_ADDRESS && address.indexOf('@') <= MAX_LOCAL
                && ADDRESS.matcher(address).matches();
    }

    /** The domain of a valid address in lower case; "" for anything else. */
    public static String domainOf(String address) {
        return isValid(address) ? address.substring(address.indexOf('@') + 1).toLowerCase(Locale.ROOT) : "";
    }

    /** The usable entries of an allow-list, in lower case. Subdomains are not included: each domain is listed itself. */
    public static Set<String> domains(String... configured) {
        Set<String> domains = new LinkedHashSet<String>();
        if (configured != null) {
            for (String entry : configured) {
                String domain = entry == null ? "" : entry.trim().toLowerCase(Locale.ROOT);
                if (domain.startsWith("@")) {
                    domain = domain.substring(1);
                }
                if (DOMAIN_ONLY.matcher(domain).matches()) {
                    domains.add(domain);
                }
            }
        }
        return domains;
    }

    /** True only for a valid address whose domain is on the list; an empty list allows nothing. */
    public static boolean isAllowed(String address, Collection<String> allowedDomains) {
        return allowedDomains != null && allowedDomains.contains(domainOf(address));
    }

    /** The text with every address in it reduced to its first character and domain, for logs. */
    public static String mask(String text) {
        if (text == null) {
            return "";
        }
        Matcher m = IN_TEXT.matcher(text);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String found = m.group();
            int start = found.startsWith("'") && found.length() > 1 ? 1 : 0;
            m.appendReplacement(out, Matcher.quoteReplacement(found.substring(0, start + 1) + "***@" + m.group(1)));
        }
        m.appendTail(out);
        return out.toString();
    }
}
