package com.studyroom.common.text;

public final class TextNormalizer {
    // Unicode 17.0 White_Space 25자. DB studyroom_trim_whitespace와 같은 고정 집합이다.
    private static final String BOUNDARY_WHITESPACE = "\t\n\u000B\f\r \u0085\u00A0\u1680"
            + "\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200A"
            + "\u2028\u2029\u202F\u205F\u3000";

    private TextNormalizer() {}

    public static String trimBoundaryWhitespace(String value) {
        if (value == null) return null;
        int start = 0;
        int end = value.length();
        while (start < end && BOUNDARY_WHITESPACE.indexOf(value.charAt(start)) >= 0) start++;
        while (end > start && BOUNDARY_WHITESPACE.indexOf(value.charAt(end - 1)) >= 0) end--;
        return value.substring(start, end);
    }
}
