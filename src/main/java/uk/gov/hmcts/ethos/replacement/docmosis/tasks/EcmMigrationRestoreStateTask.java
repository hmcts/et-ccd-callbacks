package uk.gov.hmcts.ethos.replacement.docmosis.tasks;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import uk.gov.hmcts.ecm.common.client.CcdClient;
import uk.gov.hmcts.ecm.common.client.CcdSubmitEventParams;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.ethos.replacement.docmosis.service.AdminUserService;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static uk.gov.hmcts.ecm.common.model.helper.Constants.ACCEPTED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.CLOSED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.EMPLOYMENT;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.REJECTED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SUBMITTED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.TRANSFERRED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.VETTED_STATE;

/**
 * Restores the CCD case state for a configured list of case IDs whose state was
 * inadvertently changed by {@code fixCaseAPI} while a stale {@code stateAPI} value
 * remained on the case.
 *
 * <p>Configure the target cases via {@code CRON_ECM_MIGRATION_RESTORE_STATE_CASE_IDS}
 * (comma-separated CCD case references) and set {@code TASK_NAME=EcmMigrationRestoreStateTask}.
 * Defaults to dry-run mode ({@code CRON_ECM_MIGRATION_RESTORE_STATE_DRY_RUN=true}).</p>
 */
@Component
@Slf4j
public class EcmMigrationRestoreStateTask implements Runnable {

    static final String FIX_CASE_API = "fixCaseAPI";
    static final String RECTIFY_EVENT_SUMMARY = "Restore state after ECM migration NOC task";
    static final String RECTIFY_EVENT_DESCRIPTION =
            "Restores case state to its pre-fixCaseAPI state via stateAPI";
    static final int QUERY_BATCH_SIZE = 500;

    static final Set<String> SUPPORTED_RESTORE_STATES = Set.of(
            SUBMITTED_STATE,
            ACCEPTED_STATE,
            REJECTED_STATE,
            TRANSFERRED_STATE,
            CLOSED_STATE,
            VETTED_STATE
    );

    static final String FIND_AFFECTED_CASES_BY_REFERENCES_SQL = """
        SELECT
            cd.reference      AS case_reference,
            cd.case_type_id   AS case_type_id,
            prev_ce.state_id  AS previous_state,
            ce.state_id       AS changed_state
        FROM ccd.case_event ce
        JOIN ccd.case_data cd
          ON cd.id = ce.case_data_id
        JOIN LATERAL (
            SELECT e.state_id
            FROM ccd.case_event e
            WHERE e.case_data_id = ce.case_data_id
              AND e.id < ce.id
            ORDER BY e.id DESC
            LIMIT 1
        ) prev_ce ON TRUE
        WHERE cd.reference IN (:caseReferences)
          AND ce.event_id = 'fixCaseAPI'
          AND ce.summary IS DISTINCT FROM :rectifyEventSummary
          AND NOT EXISTS (
              SELECT 1
              FROM ccd.case_event later
              WHERE later.case_data_id = ce.case_data_id
                AND later.id > ce.id
          )
          AND prev_ce.state_id IS DISTINCT FROM ce.state_id
          AND cd.state = ce.state_id
        ORDER BY cd.reference ASC
        """;

    private static final RowMapper<AffectedCase> AFFECTED_CASE_ROW_MAPPER = (rs, rowNum) -> new AffectedCase(
            rs.getLong("case_reference"),
            rs.getString("case_type_id"),
            rs.getString("previous_state"),
            rs.getString("changed_state")
    );

    private final AdminUserService adminUserService;
    private final CcdClient ccdClient;
    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final String configuredCaseIdsString;
    private final boolean dryRun;
    private final int concurrency;

    @Autowired
    public EcmMigrationRestoreStateTask(
            AdminUserService adminUserService,
            CcdClient ccdClient,
            NamedParameterJdbcTemplate jdbcTemplate,
            @Value("${cron.ecmMigrationRestoreStateCaseIds:}") String configuredCaseIdsString,
            @Value("${cron.ecmMigrationRestoreStateDryRun:true}") boolean dryRun,
            @Value("${cron.ecmMigrationRestoreStateConcurrency:15}") int concurrency) {
        this.adminUserService = adminUserService;
        this.ccdClient = ccdClient;
        this.jdbcTemplate = jdbcTemplate;
        this.configuredCaseIdsString = configuredCaseIdsString;
        this.dryRun = dryRun;
        this.concurrency = concurrency;
    }

    @Override
    public void run() {
        validateConfiguration();
        List<Long> caseReferences = parseCaseReferences(configuredCaseIdsString);
        if (caseReferences.isEmpty()) {
            log.info("No case IDs configured for ECM migration restore state task");
            return;
        }

        log.info("ECM migration restore state task started; configuredCases={}, dryRun={}, concurrency={}",
                caseReferences.size(), dryRun, concurrency);

        String adminUserToken = adminUserService.getAdminUserToken();
        RestoreSummary summary = new RestoreSummary();

        for (int start = 0; start < caseReferences.size(); start += QUERY_BATCH_SIZE) {
            List<Long> batch = caseReferences.subList(start, Math.min(start + QUERY_BATCH_SIZE, caseReferences.size()));
            processReferenceBatch(adminUserToken, batch, summary);
        }

        log.info("ECM migration restore state task completed; found={}, restored={}, wouldRestore={}, "
                        + "skipped={}, failed={}",
                summary.found.get(),
                summary.restored.get(),
                summary.wouldRestore.get(),
                summary.skipped.get(),
                summary.failed.get());
    }

    private void validateConfiguration() {
        if (concurrency <= 0) {
            throw new IllegalArgumentException(
                    "cron.ecmMigrationRestoreStateConcurrency must be greater than zero");
        }
    }

    static List<Long> parseCaseReferences(String rawCaseIds) {
        if (StringUtils.isBlank(rawCaseIds)) {
            return List.of();
        }
        return Arrays.stream(rawCaseIds.split(","))
                .map(String::strip)
                .filter(StringUtils::isNotBlank)
                .map(Long::parseLong)
                .distinct()
                .toList();
    }

    private void processReferenceBatch(
            String adminUserToken,
            List<Long> caseReferences,
            RestoreSummary summary) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("caseReferences", caseReferences)
                .addValue("rectifyEventSummary", RECTIFY_EVENT_SUMMARY);

        List<AffectedCase> affectedCases = jdbcTemplate.query(
                FIND_AFFECTED_CASES_BY_REFERENCES_SQL, parameters, AFFECTED_CASE_ROW_MAPPER);
        log.info("Found {} affected cases out of {} configured case references in batch",
                affectedCases.size(), caseReferences.size());

        logUnmatchedReferences(caseReferences, affectedCases, summary);
        processBatch(adminUserToken, affectedCases, summary);
    }

    private void logUnmatchedReferences(
            List<Long> requestedReferences,
            List<AffectedCase> affectedCases,
            RestoreSummary summary) {
        Set<Long> matchedReferences = affectedCases.stream()
                .map(AffectedCase::caseReference)
                .collect(Collectors.toSet());

        for (Long requested : requestedReferences) {
            if (!matchedReferences.contains(requested)) {
                summary.skipped.incrementAndGet();
                log.info("Skipping case {}: no state-changing latest fixCaseAPI event found", requested);
            }
        }
    }

    private void processBatch(String adminUserToken, List<AffectedCase> affectedCases, RestoreSummary summary) {
        if (affectedCases.isEmpty()) {
            return;
        }
        try (var executor = Executors.newFixedThreadPool(concurrency, Thread.ofVirtual().factory())) {
            for (AffectedCase affectedCase : affectedCases) {
                summary.found.incrementAndGet();
                executor.submit(() -> restoreCaseState(adminUserToken, affectedCase, summary));
            }
        }
    }

    void restoreCaseState(String adminUserToken, AffectedCase affectedCase, RestoreSummary summary) {
        String caseId = String.valueOf(affectedCase.caseReference());
        String caseTypeId = affectedCase.caseTypeId();
        String previousState = affectedCase.previousState();
        String changedState = affectedCase.changedState();

        if (!SUPPORTED_RESTORE_STATES.contains(previousState)) {
            summary.skipped.incrementAndGet();
            log.warn("Skipping case {} ({}): previous state '{}' is not supported by fixCaseAPI post-conditions",
                    caseId, caseTypeId, previousState);
            return;
        }

        try {
            CCDRequest request = startFixCaseApiEvent(adminUserToken, caseTypeId, caseId);
            CaseDetails caseDetails = request.getCaseDetails();
            if (!changedState.equals(caseDetails.getState())) {
                summary.skipped.incrementAndGet();
                log.info("Skipping case {} ({}): current state '{}' no longer matches expected changed state '{}'",
                        caseId, caseTypeId, caseDetails.getState(), changedState);
                return;
            }

            if (dryRun) {
                summary.wouldRestore.incrementAndGet();
                log.info("Dry run would restore case {} ({}) state from '{}' back to '{}'",
                        caseId, caseTypeId, changedState, previousState);
                return;
            }

            CaseData caseData = caseDetails.getCaseData();
            caseData.setStateAPI(previousState);

            CcdSubmitEventParams submitParams = CcdSubmitEventParams.builder()
                    .authToken(adminUserToken)
                    .caseId(caseId)
                    .caseTypeId(caseTypeId)
                    .jurisdiction(StringUtils.defaultIfBlank(caseDetails.getJurisdiction(), EMPLOYMENT))
                    .caseData(caseData)
                    .ccdRequest(request)
                    .eventSummary(RECTIFY_EVENT_SUMMARY)
                    .eventDescription(RECTIFY_EVENT_DESCRIPTION)
                    .build();

            SubmitEvent result = ccdClient.submitEventForCase(submitParams);
            if (result == null || !previousState.equals(result.getState())) {
                throw new IllegalStateException("CCD returned state '"
                        + (result == null ? "null" : result.getState())
                        + "' instead of expected '" + previousState + "' for case " + caseId);
            }

            summary.restored.incrementAndGet();
            log.info("Restored case {} ({}) state from '{}' back to '{}'",
                    caseId, caseTypeId, changedState, previousState);
        } catch (IOException | RestClientException | IllegalStateException ex) {
            summary.failed.incrementAndGet();
            log.error("Failed to restore state for case {} ({}) from '{}' to '{}'",
                    caseId, caseTypeId, changedState, previousState, ex);
        }
    }

    private CCDRequest startFixCaseApiEvent(String adminUserToken, String caseTypeId, String caseId)
            throws IOException {
        CCDRequest request = ccdClient.startEventForCase(adminUserToken, caseTypeId, EMPLOYMENT, caseId, FIX_CASE_API);
        if (request == null || request.getCaseDetails() == null || request.getCaseDetails().getCaseData() == null) {
            throw new IllegalStateException("CCD returned no case data for case " + caseId);
        }
        return request;
    }

    record AffectedCase(long caseReference, String caseTypeId, String previousState, String changedState) {
    }

    static final class RestoreSummary {
        final AtomicInteger found = new AtomicInteger();
        final AtomicInteger restored = new AtomicInteger();
        final AtomicInteger wouldRestore = new AtomicInteger();
        final AtomicInteger skipped = new AtomicInteger();
        final AtomicInteger failed = new AtomicInteger();
    }
}
