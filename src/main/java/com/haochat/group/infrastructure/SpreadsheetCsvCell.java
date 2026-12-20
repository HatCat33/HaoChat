package com.haochat.group.infrastructure;

import java.text.Normalizer;

/** Human-readable CSV projection; stored values and JSON representations are never rewritten. */
final class SpreadsheetCsvCell {
    private SpreadsheetCsvCell() { }

    static String encode(String value) {
        StringBuilder text = new StringBuilder(value.length());
        value.codePoints().forEach(codePoint -> text.appendCodePoint(
                Character.isISOControl(codePoint) ? ' ' : codePoint));
        String readable = text.toString();
        // Inspect compatibility forms without changing the actual displayed user text.
        String inspected = Normalizer.normalize(readable, Normalizer.Form.NFKC);
        if (hasFormulaPrefix(inspected)) readable = "文本：" + readable;
        return "\"" + readable.replace("\"", "\"\"") + "\"";
    }

    private static boolean hasFormulaPrefix(String value) {
        for (int offset = 0; offset < value.length();) {
            int codePoint = value.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)
                    || Character.getType(codePoint) == Character.FORMAT || codePoint == '\'' || codePoint == '"') {
                continue;
            }
            return codePoint == '=' || codePoint == '+' || codePoint == '-' || codePoint == '@';
        }
        return false;
    }
}
