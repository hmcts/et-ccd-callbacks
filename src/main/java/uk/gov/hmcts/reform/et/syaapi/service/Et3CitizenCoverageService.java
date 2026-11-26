package uk.gov.hmcts.reform.et.syaapi.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageView;
import uk.gov.hmcts.reform.authorisation.generators.AuthTokenGenerator;
import uk.gov.hmcts.reform.ccd.client.CoreCaseDataApi;
import uk.gov.hmcts.reform.ccd.client.model.CaseDetails;
import uk.gov.hmcts.reform.et.syaapi.helper.EmployeeObjectMapper;
import uk.gov.hmcts.reform.et.syaapi.model.Et3CoverageCitizenRequest;

import static org.apache.commons.lang3.StringUtils.isBlank;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

/**
 * Reads the stored ET1 and checks it against the contest text the citizen is about to submit.
 * This does not start a CCD event and does not save the case.
 */
@Slf4j
@Service
public class Et3CitizenCoverageService {

    private final CoreCaseDataApi ccdApi;
    private final AuthTokenGenerator authTokenGenerator;
    private final Et3CoverageService et3CoverageService;
    private final boolean enabled;

    public Et3CitizenCoverageService(CoreCaseDataApi ccdApi,
                                     AuthTokenGenerator authTokenGenerator,
                                     Et3CoverageService et3CoverageService,
                                     @Value("${et3-coverage.enabled:false}") boolean enabled) {
        this.ccdApi = ccdApi;
        this.authTokenGenerator = authTokenGenerator;
        this.et3CoverageService = et3CoverageService;
        this.enabled = enabled;
    }

    /**
     * Coverage labels for the citizen check-your-answers page.
     *
     * @param authorisation the citizen bearer token, used to read the case
     * @param request the case id and the contest answer from the open form
     * @return a read-only view; a failure here does not stop the ET3 being submitted
     */
    public Et3CoverageView check(String authorisation, Et3CoverageCitizenRequest request) {
        if (!enabled) {
            return Et3CoverageView.statusOnly(Et3CoverageView.DISABLED);
        }
        if (request == null || isBlank(request.getCaseId())) {
            return Et3CoverageView.statusOnly(Et3CoverageView.UNAVAILABLE);
        }
        String contestText = request.getEt3ResponseContestClaimDetails() == null
            ? ""
            : request.getEt3ResponseContestClaimDetails().trim();
        if (!YES.equals(request.getEt3ResponseRespondentContestClaim()) || contestText.isBlank()) {
            return Et3CoverageView.statusOnly(Et3CoverageView.EMPTY);
        }
        try {
            CaseDetails caseDetails = ccdApi.getCase(
                authorisation, authTokenGenerator.generate(), request.getCaseId());
            if (caseDetails == null || caseDetails.getData() == null) {
                return Et3CoverageView.statusOnly(Et3CoverageView.UNAVAILABLE);
            }
            CaseData caseData = EmployeeObjectMapper.convertCaseDataMapToCaseDataObject(caseDetails.getData());
            useThisContestText(caseData, contestText);
            return et3CoverageService.view(caseData, request.getCaseId());
        } catch (RuntimeException ex) {
            log.warn("Coverage check could not read case {} ({})",
                     request.getCaseId(), ex.getClass().getSimpleName());
            return Et3CoverageView.statusOnly(Et3CoverageView.UNAVAILABLE);
        }
    }

    private static void useThisContestText(CaseData caseData, String contestText) {
        caseData.setEt3ResponseContestClaimDetails(contestText);
        if (caseData.getRespondentCollection() == null) {
            return;
        }
        for (RespondentSumTypeItem item : caseData.getRespondentCollection()) {
            if (item != null && item.getValue() != null) {
                item.getValue().setEt3ResponseContestClaimDetails(null);
            }
        }
    }
}
