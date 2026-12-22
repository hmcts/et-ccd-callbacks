package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ecm.common.client.CcdClient;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiGatewayProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobType;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.Et3ProcessingRun;
import uk.gov.hmcts.ethos.replacement.docmosis.service.AdminUserService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.ai.AiGatewayClient;
import uk.gov.hmcts.ethos.replacement.docmosis.service.ai.AiJobHandler;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;

import static uk.gov.hmcts.ecm.common.model.helper.Constants.EMPLOYMENT;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

/**
 * Records an ET3 coverage run through the shared AI job queue. It does not submit a case event.
 */
@Slf4j
@Service
public class Et3ProcessingHandler implements AiJobHandler {

    private static final String PROVIDER_GATEWAY = "gateway";
    private static final String PROVIDER_LOCAL = "local_checker";

    private final CcdClient ccdClient;
    private final AdminUserService adminUserService;
    private final AiGatewayClient aiGatewayClient;
    private final AiGatewayProperties aiGatewayProperties;
    private final Et3CoverageClient coverageClient;
    private final Et3StatementExtractor statementExtractor;
    private final Et3ProcessingPrompt prompt;
    private final Et3ProcessingRunStore runStore;
    private final ObjectMapper objectMapper;

    @Autowired
    public Et3ProcessingHandler(CcdClient ccdClient,
                                AdminUserService adminUserService,
                                AiGatewayClient aiGatewayClient,
                                AiGatewayProperties aiGatewayProperties,
                                Et3CoverageClient coverageClient,
                                Et3StatementExtractor statementExtractor,
                                Et3ProcessingPrompt prompt,
                                Et3ProcessingRunStore runStore,
                                ObjectMapper objectMapper) {
        this.ccdClient = ccdClient;
        this.adminUserService = adminUserService;
        this.aiGatewayClient = aiGatewayClient;
        this.aiGatewayProperties = aiGatewayProperties;
        this.coverageClient = coverageClient;
        this.statementExtractor = statementExtractor;
        this.prompt = prompt;
        this.runStore = runStore;
        this.objectMapper = objectMapper;
    }

    @Override
    public AiJobType getJobType() {
        return AiJobType.ET3_PROCESSING;
    }

    @Override
    public boolean process(long caseReference, String caseTypeId) {
        String caseId = String.valueOf(caseReference);
        if (StringUtils.isBlank(caseTypeId) || ccdClient == null || adminUserService == null) {
            log.warn("ET3 processing skipped for case {}: case type or CCD client is missing", caseId);
            return true;
        }
        try {
            String adminToken = adminUserService.getAdminUserToken();
            SubmitEvent submitEvent = ccdClient.retrieveCase(adminToken, caseTypeId, EMPLOYMENT, caseId);
            if (submitEvent == null || submitEvent.getCaseData() == null) {
                log.warn("CCD returned no case data for ET3 processing on case {}", caseId);
                return false;
            }
            return recordRuns(caseReference, submitEvent.getCaseData(), adminToken);
        } catch (Exception ex) {
            log.error("ET3 processing failed for case {}: {}", caseId, ex.getClass().getSimpleName());
            return false;
        }
    }

    private boolean recordRuns(long caseReference, CaseData caseData, String userToken) {
        String caseId = String.valueOf(caseReference);
        List<RespondentSumTypeItem> respondents = caseData.getRespondentCollection();
        if (respondents == null || respondents.isEmpty()) {
            log.info("ET3 processing skipped for case {}: no respondent has submitted", caseId);
            return true;
        }
        boolean anySubmitted = false;
        for (RespondentSumTypeItem item : respondents) {
            if (item == null || item.getValue() == null || !YES.equals(item.getValue().getResponseReceived())) {
                continue;
            }
            anySubmitted = true;
            if (!recordRun(caseReference, caseData, item.getValue(), userToken)) {
                return false;
            }
        }
        if (!anySubmitted) {
            log.info("ET3 processing skipped for case {}: no respondent has submitted", caseId);
        }
        return true;
    }

    private boolean recordRun(long caseReference, CaseData caseData, RespondentSumType respondent, String userToken) {
        String caseId = String.valueOf(caseReference);
        String name = respondent.getRespondentName() == null ? "" : respondent.getRespondentName().trim();
        if (!name.isEmpty()) {
            caseData.setEt3ChooseRespondent(DynamicFixedListType.from(name, name, true));
        }
        Et3Statement statement = statementExtractor.extract(caseData, userToken, caseId);
        Et3CoverageRequest request = Et3CoverageCaseMapper.toRequest(caseData);
        Et3CoverageCaseMapper.useThisContestText(request, respondent.getEt3ResponseContestClaimDetails());
        request.setEt3StatementText(statement.text() == null ? "" : statement.text());
        request.setEt3StatementTruncated(statement.truncated());
        request.setEt3StatementPageCount(statement.pageCount());
        request.setEt3StatementUnreadable(statement.unreadable());
        Et3CoverageReport report = null;
        String provider = PROVIDER_LOCAL;
        String model = null;
        if ((!request.getEt3Text().isBlank() || statement.hasText())
                && Et3CoverageCaseMapper.hasEt1Claims(caseData)) {
            CoverageCall call = coverage(request);
            if (call.report() == null) {
                log.warn("ET3 coverage was not stored for case {}; processing answers will still be recorded",
                        caseId);
            } else {
                report = call.report();
                provider = call.provider();
                model = call.model();
            }
        }
        try {
            Et3ProcessingAssessment assessment = Et3ProcessingSuggestions.assess(caseData, respondent, report);
            Et3ProcessingRun run = Et3ProcessingRun.create(
                    runId(caseReference, respondent),
                    caseReference,
                    Instant.now(),
                    Et3ProcessingPrompt.VERSION,
                    provider,
                    model,
                    objectMapper.writeValueAsString(assessment));
            runStore.append(run);
            log.info("Recorded ET3 processing run for case {}", caseId);
            return true;
        } catch (Exception ex) {
            log.error("ET3 processing run was not stored for case {}: {}", caseId, ex.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * Same respondent and the same submitted response keep one run id, so a retry does not add a second row.
     * The id fits the 36-character run id column.
     */
    private static String runId(long caseReference, RespondentSumType respondent) throws NoSuchAlgorithmException {
        String name = respondent.getRespondentName() == null ? "" : respondent.getRespondentName().trim();
        String material = caseReference + "|" + name + "|"
                + nullToEmpty(respondent.getResponseReceivedCount()) + "|"
                + nullToEmpty(respondent.getResponseReceivedDate()) + "|"
                + nullToEmpty(respondent.getEt3ResponseContestClaimDetails());
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(material.getBytes(StandardCharsets.UTF_8));
        return "et3-" + HexFormat.of().formatHex(hash).substring(0, 32);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private CoverageCall coverage(Et3CoverageRequest request) {
        if (aiGatewayProperties != null && aiGatewayProperties.isEnabled()) {
            String raw = aiGatewayClient.generateContent(
                    prompt.systemInstruction(), prompt.casePrompt(request), List.of());
            Et3CoverageReport report = parse(raw);
            if (report != null) {
                return new CoverageCall(report, PROVIDER_GATEWAY, aiGatewayProperties.getModel());
            }
            log.warn("AI Gateway returned no usable ET3 coverage JSON; trying the local checker");
        }
        try {
            return new CoverageCall(coverageClient.check(request), PROVIDER_LOCAL, null);
        } catch (Et3CoverageException ex) {
            log.warn("Local ET3 coverage checker did not respond ({})", ex.getClass().getSimpleName());
            return new CoverageCall(null, PROVIDER_LOCAL, null);
        }
    }

    private Et3CoverageReport parse(String raw) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        try {
            return objectMapper.readValue(raw, Et3CoverageReport.class);
        } catch (Exception ex) {
            log.warn("ET3 coverage JSON could not be read ({})", ex.getClass().getSimpleName());
            return null;
        }
    }

    private record CoverageCall(Et3CoverageReport report, String provider, String model) {
    }
}
