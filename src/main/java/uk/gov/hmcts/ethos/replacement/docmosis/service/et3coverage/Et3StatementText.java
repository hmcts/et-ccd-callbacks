package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import java.util.regex.Pattern;

/**
 * Removes leftover Docmosis merge fields from copied ET3 words.
 * Those tags are template markup, not the respondent's statement.
 */
final class Et3StatementText {

    private static final Pattern TEMPLATE_MARKUP = Pattern.compile("<<[^>]*>>|<<[^>]*$|<>");

    private Et3StatementText() {
    }

    /**
     * Replaces Docmosis tags with spaces so neighbouring words stay separate.
     *
     * @param value copied statement or checker quote
     * @return the same text without template tags, or an empty string
     */
    static String withoutTemplateMarkup(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        return TEMPLATE_MARKUP.matcher(value).replaceAll(" ");
    }
}
