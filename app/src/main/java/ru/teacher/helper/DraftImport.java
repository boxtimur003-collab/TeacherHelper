package ru.teacher.helper;

import java.io.IOException;
import java.io.Reader;

/** Bounded, all-or-nothing worksheet import. Null means the limit was exceeded. */
final class DraftImport {
    private DraftImport() {}

    static String readBounded(Reader reader, int limit) throws IOException {
        if (limit < 0 || limit == Integer.MAX_VALUE) throw new IllegalArgumentException("Invalid limit");
        char[] out = new char[limit + 1];
        int n = 0;
        while (n < out.length) {
            int count = reader.read(out, n, out.length - n);
            if (count < 0) break;
            if (count == 0) {
                int next = reader.read();
                if (next < 0) break;
                out[n++] = (char) next;
            } else {
                n += count;
            }
        }
        // Check before trimming: even a whitespace overflow means more input exists.
        return n > limit ? null : new String(out, 0, n);
    }

    static String append(String existing, String incoming, int limit) {
        if (limit < 0) throw new IllegalArgumentException("Invalid limit");
        int begin = 0;
        int end = incoming.length();
        while (begin < end && whitespace(incoming.charAt(begin))) begin++;
        while (begin < end && whitespace(incoming.charAt(end - 1))) end--;
        if (begin == end) return existing; // caller displays the existing empty-text message
        int separator = existing.isEmpty() ? 0 : 2;
        long length = (long) existing.length() + separator + (end - begin);
        if (length > limit) return null;
        String cleaned = incoming.substring(begin, end);
        // Keep already-entered text verbatim, including leading or trailing whitespace.
        return separator == 0 ? cleaned : existing + "\n\n" + cleaned;
    }

    private static boolean whitespace(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }
}
