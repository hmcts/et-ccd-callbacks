package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

/**
 * The coverage checker could not return a report. The message is safe to log. It does not include case text.
 */
public class Et3CoverageException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates an exception whose message can be logged.
     *
     * @param message a message that does not include case text
     */
    public Et3CoverageException(String message) {
        super(message);
    }
}
