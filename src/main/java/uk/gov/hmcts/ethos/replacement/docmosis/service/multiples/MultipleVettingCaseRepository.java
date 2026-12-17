package uk.gov.hmcts.ethos.replacement.docmosis.service.multiples;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.MultipleFailureNoteHelper;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static uk.gov.hmcts.ecm.common.model.helper.Constants.REJECTED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SUBMITTED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.VETTED_STATE;

@Slf4j
@Repository
@RequiredArgsConstructor
public class MultipleVettingCaseRepository {

    private static final String FIND_LEAD_CASE_SQL = """
            SELECT cd.reference,
                   cd.state,
                   cd.case_type_id,
                   cd.data::text AS case_data
            FROM ccd.case_data cd
            WHERE cd.case_type_id = :singleCaseTypeId
              AND cd.data ->> 'multipleReference' = :multipleReference
              AND cd.data ->> 'caseType' = 'Multiple'
              AND (
                    cd.data ->> 'leadClaimant' = 'Yes'
                    OR (:leadEthosCaseRef <> '' AND cd.data ->> 'ethosCaseReference' = :leadEthosCaseRef)
                  )
            ORDER BY CASE WHEN cd.data ->> 'leadClaimant' = 'Yes' THEN 0 ELSE 1 END,
                     cd.reference
            LIMIT 1
            """;

    private static final String FIND_LEAD_CASE_BY_MULTIPLE_CASE_REF_SQL = """
            SELECT cd.reference,
                   cd.state,
                   cd.case_type_id,
                   cd.data::text AS case_data
            FROM ccd.case_data cd
            WHERE cd.data ->> 'multipleReference' = :multipleReference
              AND cd.data ->> 'caseType' = 'Multiple'
              AND cd.case_type_id = REPLACE(
                    (SELECT current_case.case_type_id
                     FROM ccd.case_data current_case
                     WHERE current_case.reference = :multipleCaseReference),
                    '_Multiple',
                    ''
                  )
              AND (
                    cd.data ->> 'leadClaimant' = 'Yes'
                    OR (:leadEthosCaseRef <> '' AND cd.data ->> 'ethosCaseReference' = :leadEthosCaseRef)
                  )
            ORDER BY CASE WHEN cd.data ->> 'leadClaimant' = 'Yes' THEN 0 ELSE 1 END,
                     cd.reference
            LIMIT 1
            """;

    private static final String FIND_ELIGIBLE_SINGLE_REFS_BY_STATES_SQL = """
            SELECT cd.data ->> 'ethosCaseReference' AS ethos_case_reference
            FROM ccd.case_data cd
            WHERE cd.case_type_id = :singleCaseTypeId
              AND cd.data ->> 'multipleReference' = :multipleReference
              AND cd.data ->> 'caseType' = 'Multiple'
              AND cd.state IN (:states)
              AND cd.data ->> 'ethosCaseReference' IS NOT NULL
            ORDER BY cd.reference
            """;

    private static final String FIND_MULTIPLE_NOTE_BY_CASE_ID_SQL = """
            SELECT cd.data ->> 'multipleNote' AS multiple_note
            FROM ccd.case_data cd
            WHERE cd.reference = :multipleCaseId
            LIMIT 1
            """;

    private static final String FIND_MULTIPLE_DATA_BY_CASE_ID_SQL = """
            SELECT cd.data::text AS case_data
            FROM ccd.case_data cd
            WHERE cd.reference = :multipleCaseId
            LIMIT 1
            """;

    private static final String IS_VETTING_IN_PROGRESS_SQL = """
            SELECT EXISTS (
                SELECT 1
                FROM multiple_counter mc
                WHERE mc.multipleref = :vettingTrackingKey
            )
            OR EXISTS (
                SELECT 1
                FROM create_updates_queue cuq
                WHERE cuq.status IN ('PENDING', 'PROCESSING')
                  AND cuq.message_body::jsonb ->> 'multipleRef' = :multipleReference
                  AND cuq.message_body::jsonb -> 'updateData' ->> 'type' = 'et1VettingDataModel'
            )
            OR EXISTS (
                SELECT 1
                FROM update_case_queue ucq
                WHERE ucq.status IN ('PENDING', 'PROCESSING')
                  AND ucq.message_body::jsonb ->> 'multipleRef' = :multipleReference
                  AND ucq.message_body::jsonb -> 'updateData' ->> 'type' = 'et1VettingDataModel'
            )
            """;

    private static final String IS_SHELL_VETTED_SQL = """
            SELECT EXISTS (
                SELECT 1
                FROM ccd.case_data cd
                WHERE cd.reference = :multipleCaseId
                  AND (
                        NULLIF(TRIM(COALESCE(cd.data ->> 'et1VettingCompletedBy', '')), '') IS NOT NULL
                        OR (cd.data -> 'et1VettingDocument' IS NOT NULL
                            AND cd.data ->> 'et1VettingDocument' <> 'null')
                      )
            )
            """;

    private static final List<String> ACCEPT_ELIGIBLE_STATES = List.of(VETTED_STATE, REJECTED_STATE);
    private static final List<String> REJECT_ELIGIBLE_STATES = List.of(VETTED_STATE);
    private static final List<String> SUBMITTED_ONLY_STATES = List.of(SUBMITTED_STATE);

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public Optional<CaseDetails> findLeadCase(String singleCaseTypeId,
                                              String multipleReference,
                                              String leadEthosCaseRef) {
        if (StringUtils.isBlank(singleCaseTypeId) || StringUtils.isBlank(multipleReference)) {
            return Optional.empty();
        }

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("singleCaseTypeId", singleCaseTypeId)
                .addValue("multipleReference", multipleReference)
                .addValue("leadEthosCaseRef", StringUtils.defaultString(leadEthosCaseRef));

        return queryLeadCaseDetails(FIND_LEAD_CASE_SQL, params);
    }

    public Optional<CaseData> findLeadCaseDataByMultipleCaseRef(long multipleCaseReference,
                                                                String multipleReference,
                                                                String leadEthosCaseRef) {
        if (StringUtils.isBlank(multipleReference)) {
            return Optional.empty();
        }

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("multipleCaseReference", multipleCaseReference)
                .addValue("multipleReference", multipleReference)
                .addValue("leadEthosCaseRef", StringUtils.defaultString(leadEthosCaseRef));

        return queryLeadCaseDetails(FIND_LEAD_CASE_BY_MULTIPLE_CASE_REF_SQL, params)
                .map(CaseDetails::getCaseData);
    }

    public List<String> findEligibleSingleCaseRefsForVetting(String singleCaseTypeId, String multipleReference) {
        return findEligibleSingleCaseRefsByStates(singleCaseTypeId, multipleReference, SUBMITTED_ONLY_STATES);
    }

    public List<String> findEligibleSingleCaseRefsForPreAccept(String singleCaseTypeId,
                                                               String multipleReference,
                                                               boolean accepting) {
        List<String> states = accepting ? ACCEPT_ELIGIBLE_STATES : REJECT_ELIGIBLE_STATES;
        return findEligibleSingleCaseRefsByStates(singleCaseTypeId, multipleReference, states);
    }

    public boolean hasSubmittedSingleCases(String singleCaseTypeId, String multipleReference) {
        return !findEligibleSingleCaseRefsByStates(singleCaseTypeId, multipleReference, SUBMITTED_ONLY_STATES)
                .isEmpty();
    }

    public boolean isShellVetted(long multipleCaseId) {
        if (multipleCaseId <= 0) {
            return false;
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("multipleCaseId", multipleCaseId);
        Boolean vetted = jdbcTemplate.queryForObject(IS_SHELL_VETTED_SQL, params, Boolean.class);
        return Boolean.TRUE.equals(vetted);
    }

    public boolean isVettingInProgress(String multipleReference) {
        if (StringUtils.isBlank(multipleReference)) {
            return false;
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("multipleReference", multipleReference)
                .addValue("vettingTrackingKey", MultipleFailureNoteHelper.vettingTrackingKey(multipleReference));
        Boolean inProgress = jdbcTemplate.queryForObject(IS_VETTING_IN_PROGRESS_SQL, params, Boolean.class);
        return Boolean.TRUE.equals(inProgress);
    }

    public Optional<String> findMultipleNoteByCaseId(long multipleCaseId) {
        if (multipleCaseId <= 0) {
            return Optional.empty();
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("multipleCaseId", multipleCaseId);
        List<String> notes = jdbcTemplate.query(
                FIND_MULTIPLE_NOTE_BY_CASE_ID_SQL,
                params,
                (resultSet, rowNum) -> resultSet.getString("multiple_note")
        );
        return notes.stream().filter(StringUtils::isNotBlank).findFirst();
    }

    public Optional<MultipleData> findMultipleDataByCaseId(long multipleCaseId) {
        if (multipleCaseId <= 0) {
            return Optional.empty();
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("multipleCaseId", multipleCaseId);
        List<MultipleData> results = jdbcTemplate.query(
                FIND_MULTIPLE_DATA_BY_CASE_ID_SQL,
                params,
                (resultSet, rowNum) -> deserializeMultipleData(resultSet.getString("case_data"), multipleCaseId)
        );
        return results.stream().filter(Objects::nonNull).findFirst();
    }

    private List<String> findEligibleSingleCaseRefsByStates(String singleCaseTypeId,
                                                            String multipleReference,
                                                            List<String> states) {
        if (StringUtils.isBlank(singleCaseTypeId) || StringUtils.isBlank(multipleReference)) {
            return List.of();
        }

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("singleCaseTypeId", singleCaseTypeId)
                .addValue("multipleReference", multipleReference)
                .addValue("states", states);

        return jdbcTemplate.query(
                FIND_ELIGIBLE_SINGLE_REFS_BY_STATES_SQL,
                params,
                (resultSet, rowNum) -> resultSet.getString("ethos_case_reference")
        );
    }

    private Optional<CaseDetails> queryLeadCaseDetails(String sql, MapSqlParameterSource params) {
        List<CaseDetails> results = jdbcTemplate.query(sql, params, (resultSet, rowNum) -> {
            String rawJson = resultSet.getString("case_data");
            CaseData caseData = deserializeCaseData(rawJson, resultSet.getLong("reference"));
            if (caseData == null) {
                return null;
            }
            CaseDetails details = new CaseDetails();
            details.setCaseId(Long.toString(resultSet.getLong("reference")));
            details.setState(resultSet.getString("state"));
            details.setCaseTypeId(resultSet.getString("case_type_id"));
            details.setCaseData(caseData);
            return details;
        });

        return results.stream().filter(Objects::nonNull).findFirst();
    }

    private CaseData deserializeCaseData(String rawJson, long caseRef) {
        if (StringUtils.isBlank(rawJson)) {
            return null;
        }
        try {
            return objectMapper.readValue(rawJson, CaseData.class);
        } catch (Exception ex) {
            log.error("Failed to deserialize lead case data for case reference {}", caseRef, ex);
            return null;
        }
    }

    private MultipleData deserializeMultipleData(String rawJson, long caseRef) {
        if (StringUtils.isBlank(rawJson)) {
            return null;
        }
        try {
            return objectMapper.readValue(rawJson, MultipleData.class);
        } catch (Exception ex) {
            log.error("Failed to deserialize multiple case data for case reference {}", caseRef, ex);
            return null;
        }
    }
}
