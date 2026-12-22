package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import lombok.Data;
import uk.gov.hmcts.et.common.model.ccd.types.Et3VettingType;

/**
 * Advisory ET3 processing result for one respondent. The caseworker event shows it and records
 * their own answers separately.
 */
@Data
public class Et3ProcessingAssessment {

    private String respondentName;
    private Et3VettingType suggestions = new Et3VettingType();
    private String issueNote;
    private Et3CoverageReport coverage;
}
