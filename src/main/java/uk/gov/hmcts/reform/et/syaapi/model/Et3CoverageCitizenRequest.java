package uk.gov.hmcts.reform.et.syaapi.model;

import lombok.Data;

/**
 * The contest answer the citizen has typed, plus the case that holds the ET1.
 * The contest text may not have been saved yet.
 */
@Data
public class Et3CoverageCitizenRequest {
    private String caseId;
    private String et3ResponseRespondentContestClaim;
    private String et3ResponseContestClaimDetails;
}
