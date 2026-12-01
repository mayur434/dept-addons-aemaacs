package com.dept.addons.core.audit.report;

/**
 * Text from the repository, made safe for a report. A workbook cell is written as text, never as a formula. A CSV file has
 * no cell types, so a spreadsheet program would run a value that starts like a formula: such a value gets a leading
 * apostrophe.
 */
final class SafeText {

    /** The most characters one Excel cell holds. */
    static final int MAX_CELL = 32767;
    static final String CUT = " … [cut: too long for one cell]";

    /** The usual signs and their full-width forms, which some spreadsheet programs read as the same. */
    private static final String FORMULA = "=+-@＝＋－＠";
    /** What some spreadsheet programs take as the start of a new cell, whatever the file says. */
    private static final String SEPARATORS = ";\t\r\n";

    private SafeText() {
    }

    /** Without the characters an XML file cannot hold, and cut to what one cell holds, with a note saying so. */
    static String cell(String text) {
        String clean = clean(text);
        if (clean.length() <= MAX_CELL) {
            return clean;
        }
        int end = MAX_CELL - CUT.length();
        if (Character.isHighSurrogate(clean.charAt(end - 1))) {
            end--;
        }
        return clean.substring(0, end) + CUT;
    }

    static String clean(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            boolean allowed = c == '\t' || c == '\n' || c == '\r' || c >= 0x20 && c < 0xD800 || c >= 0xE000 && c < 0xFFFE
                    || c >= 0x10000;
            if (allowed) {
                out.appendCodePoint(c);
            } else {
                out.append(' ');
            }
        }
        return out.toString();
    }

    /** A text value that no spreadsheet program takes for a formula, before CSV quoting. */
    static String csv(String text) {
        StringBuilder out = new StringBuilder(text.length() + 1);
        if (!text.isEmpty() && (Character.isISOControl(text.charAt(0)) || startsFormula(text, 0))) {
            out.append('\'');
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == 0 || c < 0x20 && c != '\t' && c != '\n' && c != '\r') {
                out.append(' ');
                continue;
            }
            out.append(c);
            // once per run of separators: after the last of them
            if (SEPARATORS.indexOf(c) >= 0 && startsFormula(text, i + 1) && SEPARATORS.indexOf(text.charAt(i + 1)) < 0) {
                out.append('\'');
            }
        }
        return out.toString();
    }

    /** Whether the first visible character from here on is the start of a formula. */
    private static boolean startsFormula(String text, int from) {
        int i = from;
        while (i < text.length() && (Character.isWhitespace(text.charAt(i)) || Character.isSpaceChar(text.charAt(i)))) {
            i++;
        }
        return i < text.length() && FORMULA.indexOf(text.charAt(i)) >= 0;
    }
}
