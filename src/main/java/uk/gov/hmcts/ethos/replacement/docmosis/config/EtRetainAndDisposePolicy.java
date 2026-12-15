package uk.gov.hmcts.ethos.replacement.docmosis.config;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.ccd.sdk.RetainAndDisposePolicy;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.caseview.state.CaseState;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static uk.gov.hmcts.ecm.common.model.helper.Constants.CLOSED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SCOTLAND_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SINGLE_CASE_TYPE;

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
    private final EtRetainAndDisposeClosedCaseRules closedCaseRules;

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
     *   for more than a year (based on {@code last_state_modified_date}), are singles
     *   ({@code caseType} = {@code Single}), and pass custom evaluation logic. Cases in a multiple
     *   are excluded until a later backlog-clearance step.</li>
     * </ul>
     *
     * @return a list of case references (ordered ascending) eligible for disposal
     */
    @Override
    public List<Long> findCandidatesForDisposal() {
        List<CandidateCase> candidates = jdbc.query(
            """
                select reference,
                       case
                         when state = :closedState then
                           jsonb_build_object(
                             'preAcceptCase', data->'preAcceptCase',
                             'additionalCaseInfo', data->'additionalCaseInfo',
                             'jurCodesCollection', data->'jurCodesCollection'
                           )::text
                       end as data,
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
                      and data->>'caseType' = :singleCaseType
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
                "closedState", CLOSED_STATE,
                "singleCaseType", SINGLE_CASE_TYPE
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

    private boolean shouldDisposeClosedCase(CandidateCase candidate) {
        CaseData caseData = parseCaseData(candidate);
        return closedCaseRules.isEligibleForDisposal(caseData);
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