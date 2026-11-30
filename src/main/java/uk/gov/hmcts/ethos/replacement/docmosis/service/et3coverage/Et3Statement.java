package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

/**
 * Words copied from one section 6 statement, plus how far the copy reached.
 *
 * @param text words from the opening of the file, or an empty string
 * @param truncated true when the copy stops before the end of the file
 * @param pageCount pages included in {@code text}
 * @param unreadable true when a file was stored but no words could be copied
 */
public record Et3Statement(String text, boolean truncated, int pageCount, boolean unreadable) {

    /**
     * No statement file was stored.
     *
     * @return an empty statement
     */
    public static Et3Statement none() {
        return new Et3Statement("", false, 0, false);
    }

    /**
     * A statement file was stored and its words could not be copied.
     *
     * @return an unreadable statement
     */
    public static Et3Statement couldNotRead() {
        return new Et3Statement("", false, 0, true);
    }

    /**
     * Whether any words were copied.
     *
     * @return true when {@code text} contains something other than space
     */
    public boolean hasText() {
        return text != null && !text.isBlank();
    }
}
