package com.studyroom.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextNormalizerTest {
    @Test
    void trimsEveryDefinedWhitespaceFromBothEnds() {
        int[] codePoints = {9, 10, 11, 12, 13, 32, 133, 160, 5760,
                8192, 8193, 8194, 8195, 8196, 8197, 8198, 8199, 8200, 8201, 8202,
                8232, 8233, 8239, 8287, 12288};
        for (int codePoint : codePoints) {
            String space = Character.toString(codePoint);
            assertThat(TextNormalizer.trimBoundaryWhitespace(space + "스터디 Room" + space))
                    .as("U+%04X", codePoint).isEqualTo("스터디 Room");
        }
    }

    @Test
    void preservesInternalWhitespaceCaseAndUnrelatedCharacters() {
        assertThat(TextNormalizer.trimBoundaryWhitespace("\t\u00A0 Room\tA \r\n\u3000"))
                .isEqualTo("Room\tA");
        assertThat(TextNormalizer.trimBoundaryWhitespace("\u200BRoom\uFEFF"))
                .isEqualTo("\u200BRoom\uFEFF");
    }

    @Test
    void retainsNullAndConvertsWhitespaceOnlyToEmpty() {
        assertThat(TextNormalizer.trimBoundaryWhitespace(null)).isNull();
        assertThat(TextNormalizer.trimBoundaryWhitespace("")).isEmpty();
        assertThat(TextNormalizer.trimBoundaryWhitespace("\t\n \u00A0\u3000")).isEmpty();
    }
}
