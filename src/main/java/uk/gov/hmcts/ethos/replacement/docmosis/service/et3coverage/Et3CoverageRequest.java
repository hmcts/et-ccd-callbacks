package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import lombok.Data;

/**
 * JSON body for the local ET3 coverage checker.
 */
@Data
public class Et3CoverageRequest {
    private boolean caseData;
    private String matcher;
    private String et3Text;
    private Section8 et1Section8;
    /**
     * Text copied from the section 6 statement of case. Empty when there is no PDF, or it could not be read.
     * This is the opening of the file only. It is not a summary.
     */
    private String et3StatementText = "";
    /**
     * True when {@link #et3StatementText} stops before the end of the file.
     */
    private boolean et3StatementTruncated;
    /**
     * Pages whose text was copied into {@link #et3StatementText}.
     */
    private int et3StatementPageCount;
    /**
     * True when a statement file was stored but its text could not be copied. The text box is still sent.
     */
    private boolean et3StatementUnreadable;

    /**
     * Section 8.1 ticks and the two section 8.2 text boxes.
     */
    @Data
    public static class Section8 {
        private boolean unfairDismissal;
        private Discrimination discrimination = new Discrimination();
        private boolean whistleblowing;
        private boolean redundancyPay;
        private Owed owed = new Owed();
        private String otherClaimText = "";
        private String backgroundText = "";
    }

    /**
     * One flag per discrimination ground. The parent and ground are one allegation in the checker.
     */
    @Data
    public static class Discrimination {
        private boolean age;
        private boolean race;
        private boolean genderReassignment;
        private boolean disability;
        private boolean pregnancyOrMaternity;
        private boolean marriageOrCivilPartnership;
        private boolean sexualOrientation;
        private boolean sex;
        private boolean religionOrBelief;
    }

    /**
     * One flag per sum owed. Redundancy pay is not in this group.
     */
    @Data
    public static class Owed {
        private boolean noticePay;
        private boolean holidayPay;
        private boolean arrearsOfPay;
        private boolean otherPayments;
    }
}
