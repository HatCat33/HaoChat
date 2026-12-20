package com.haochat.group.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SpreadsheetCsvCellTest {
    @ParameterizedTest
    @ValueSource(strings = {
            "=1+1", "+1+1", "-12", "@SUM(1,2)", " =1+1", "\t\r\n=1+1", "\u0001=1+1",
            "\u0085=1+1", "\u00a0=1+1", "\u200b\ufeff=1+1", "' =1+1", "\"=1+1",
            "＝1+1", "＋1+1", "－12", "＠SUM(1,2)", "\u3000\uff02＝1+1", "\u202e=1+1"
    })
    void riskyTextGetsVisibleNonFormulaPrefix(String value) {
        assertThat(SpreadsheetCsvCell.encode(value)).startsWith("\"文本：").endsWith("\"")
                .doesNotContain("\r", "\n", "\t", "\u0001", "\u0085");
    }

    @Test
    void preservesNormalTextAndEscapesColumnSeparatorsAndQuotes() {
        assertThat(SpreadsheetCsvCell.encode("张三，项目 A")).isEqualTo("\"张三，项目 A\"");
        assertThat(SpreadsheetCsvCell.encode("12.5")).isEqualTo("\"12.5\"");
        assertThat(SpreadsheetCsvCell.encode("2026-12-19")).isEqualTo("\"2026-12-19\"");
        assertThat(SpreadsheetCsvCell.encode("备注 =1+1")).isEqualTo("\"备注 =1+1\"");
        assertThat(SpreadsheetCsvCell.encode("正常,\"=1+1\"")).isEqualTo("\"正常,\"\"=1+1\"\"\"");
        assertThat(SpreadsheetCsvCell.encode("第一行\r\n第二行\t补充")).isEqualTo("\"第一行  第二行 补充\"");
        assertThat(SpreadsheetCsvCell.encode("")).isEqualTo("\"\"");
        assertThat(SpreadsheetCsvCell.encode(" 😀 ")).isEqualTo("\" 😀 \"");
    }

    @Test
    void leavesCompatibilityTextIntactAfterPrefixing() {
        assertThat(SpreadsheetCsvCell.encode("\u3000＝1+1")).isEqualTo("\"文本：\u3000＝1+1\"");
        assertThat(SpreadsheetCsvCell.encode("\"=1+1\"")).isEqualTo("\"文本：\"\"=1+1\"\"\"");
        assertThat(SpreadsheetCsvCell.encode("文本：=1+1")).isEqualTo("\"文本：=1+1\"");
    }
}
