package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ecm.common.client.CcdClient;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiGatewayProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobType;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.Et3ProcessingRun;
import uk.gov.hmcts.ethos.replacement.docmosis.service.AdminUserService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.ai.AiGatewayClient;
import uk.gov.hmcts.ethos.replacement.docmosis.service.ai.AiJobHandler;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static uk.gov.hmcts.ecm.common.model.helper.Constants.EMPLOYMENT;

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
            return recordRun(caseReference, submitEvent.getCaseData(), adminToken);
        } catch (Exception ex) {
            log.error("ET3 processing failed for case {}: {}", caseId, ex.getClass().getSimpleName());
            return false;
        }
    }

    private boolean recordRun(long caseReference, CaseData caseData, String userToken) {
        String caseId = String.valueOf(caseReference);
        Et3Statement statement = statementExtractor.extract(caseData, userToken, caseId);
        Et3CoverageRequest request = Et3CoverageCaseMapper.toRequest(caseData);
        request.setEt3StatementText(statement.text() == null ? "" : statement.text());
        request.setEt3StatementTruncated(statement.truncated());
        request.setEt3StatementPageCount(statement.pageCount());
        request.setEt3StatementUnreadable(statement.unreadable());
        CoverageCall call = coverage(request);
        if (call.report() == null) {
            return false;
        }
        try {
            Et3ProcessingRun run = Et3ProcessingRun.create(
                    UUID.randomUUID().toString(),
                    caseReference,
                    Instant.now(),
                    Et3ProcessingPrompt.VERSION,
                    call.provider(),
                    call.model(),
                    objectMapper.writeValueAsString(call.report()));
            runStore.append(run);
            log.info("Recorded ET3 processing run for case {}", caseId);
            return true;
        } catch (Exception ex) {
            log.error("ET3 processing run was not stored for case {}: {}", caseId, ex.getClass().getSimpleName());
            return false;
        }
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
