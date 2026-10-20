package uk.gov.hmcts.ethos.replacement.docmosis.config;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.ccd.sdk.RetainAndDisposePolicy;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.JurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.JurCodesType;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.caseview.state.CaseState;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.apache.commons.lang3.StringUtils.isNotBlank;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.CLOSED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NOT_ALLOCATED;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SCOTLAND_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

@Slf4j
@Component
@RequiredArgsConstructor
public class EtRetainAndDisposePolicy implements RetainAndDisposePolicy {

    private static final int DRAFT_RETENTION_DAYS = 365;
    private static final int CLOSED_RETENTION_DAYS = 365;
    private static final String DELETE_STATE = CaseState.Delete.name();
    private static final String DRAFT_STATE = CaseState.AWAITING_SUBMISSION_TO_HMCTS.name();
    private static final Set<String> CASE_TYPES = Set.of(
        ENGLANDWALES_CASE_TYPE_ID,
        SCOTLAND_CASE_TYPE_ID
    );

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public record CandidateCase(
        Long reference,
        String data,
        String state,
        LocalDateTime lastStateModifiedDate
    ) {}

    @Override
    public Set<String> caseTypes() {
        return CASE_TYPES;
    }

    /**
     * Identifies cases eligible for disposal across Employment Tribunals case types according to ET retention policy.
     * <ul>
     *   <li><strong>Deleted Cases:</strong> Cases in the {@code Delete} state are eligible for
     *   disposal immediately.</li>
     *   <li><strong>Expired Draft Cases:</strong> Unsubmitted draft cases in the
     *   {@code AWAITING_SUBMISSION_TO_HMCTS} state are retained for 365 days from their creation date
     *   ({@code created_date}), after which they become eligible for disposal.</li>
     *   <li><strong>Closed Cases:</strong> Cases in the {@code Closed} state that have been closed
     *   for more than a year (based on {@code last_state_modified_date}), subject to custom evaluation logic.</li>
     * </ul>
     *
     * @return a list of case references (ordered ascending) eligible for disposal
     */
    @Override
    public List<Long> findCandidatesForDisposal() {
        List<CandidateCase> candidates = jdbc.query(
            """
                select reference,
                       data,
                       state,
                       coalesce(last_state_modified_date, last_modified) as last_state_modified_date
                from ccd.case_data
                where case_type_id in (:caseTypeIds)
                  and (
                    state = :deleteState
                    or (
                      state = :draftState
                      and created_date::date + :draftRetentionDays < current_date
                    )
                    or (
                      state = :closedState
                      and coalesce(last_state_modified_date, last_modified)::date + :closedRetentionDays < current_date
                    )
                  )
                order by reference asc
                """,
            Map.of(
                "caseTypeIds", CASE_TYPES,
                "draftRetentionDays", DRAFT_RETENTION_DAYS,
                "closedRetentionDays", CLOSED_RETENTION_DAYS,
                "deleteState", DELETE_STATE,
                "draftState", DRAFT_STATE,
                "closedState", CLOSED_STATE
            ),
            (rs, rowNum) -> new CandidateCase(
                rs.getLong("reference"),
                rs.getString("data"),
                rs.getString("state"),
                rs.getTimestamp("last_state_modified_date") != null
                    ? rs.getTimestamp("last_state_modified_date").toLocalDateTime()
                    : null
            )
        );

        return candidates.stream()
            .filter(this::shouldDispose)
            .map(CandidateCase::reference)
            .toList();
    }

    private boolean shouldDispose(CandidateCase candidate) {
        if (DELETE_STATE.equals(candidate.state()) || DRAFT_STATE.equals(candidate.state())) {
            return true;
        }
        return CLOSED_STATE.equals(candidate.state()) && shouldDisposeClosedCase(candidate);
    }

    /**
     * Evaluates custom Java business logic for closed cases to determine if they should be disposed of.
     *
     * @param candidate the case record containing reference, data, state, and last state modified timestamp
     * @return true if the closed case is eligible for disposal and should be added to the deletion list;
     *         false otherwise
     */
    private boolean shouldDisposeClosedCase(CandidateCase candidate) {
        CaseData caseData = parseCaseData(candidate);
        if (caseData == null) {
            return false;
        }

        if (isCaseRejected(caseData)) {
            return true;
        } else if (isCaseAccepted(caseData)) {
            return shouldDisposeAcceptedClosedCase(caseData);
        }

        return false;
    }

    private boolean isCaseRejected(CaseData caseData) {
        return caseData.getPreAcceptCase() != null
            && NO.equals(caseData.getPreAcceptCase().getCaseAccepted());
    }

    private boolean isCaseAccepted(CaseData caseData) {
        return caseData.getPreAcceptCase() != null
            && YES.equals(caseData.getPreAcceptCase().getCaseAccepted());
    }

    /**
     * Evaluates whether an accepted closed case should be disposed of.
     * All jurisdictions on the case must have a disposal outcome that is not 'Not allocated',
     * and each must have a disposal date populated.
     *
     * @param caseData the deserialized case data
     * @return true if all jurisdiction codes have a valid disposal outcome and disposal date, false otherwise
     */
    private boolean shouldDisposeAcceptedClosedCase(CaseData caseData) {
        if (CollectionUtils.isEmpty(caseData.getJurCodesCollection())) {
            return false;
        }

        return caseData.getJurCodesCollection().stream()
            .allMatch(this::isValidDisposedJurisdiction);
    }

    private boolean isValidDisposedJurisdiction(JurCodesTypeItem item) {
        if (item == null || item.getValue() == null) {
            return false;
        }
        JurCodesType jurCodesType = item.getValue();
        return isNotBlank(jurCodesType.getDisposalDate())
            && isNotBlank(jurCodesType.getJudgmentOutcome())
            && !NOT_ALLOCATED.equals(jurCodesType.getJudgmentOutcome());
    }

    private CaseData parseCaseData(CandidateCase candidate) {
        try {
            return objectMapper.readValue(candidate.data(), CaseData.class);
        } catch (JsonProcessingException e) {
            log.error("Failed to deserialize case data for reference {}", candidate.reference(), e);
            return null;
        }
    }
}
