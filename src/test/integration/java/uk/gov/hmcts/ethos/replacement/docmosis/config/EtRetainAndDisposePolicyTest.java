package uk.gov.hmcts.ethos.replacement.docmosis.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import uk.gov.hmcts.ccd.sdk.config.DecentralisedDataConfiguration;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.caseview.state.CaseState;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.EtCosPostgresqlContainer;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.CLOSED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SCOTLAND_CASE_TYPE_ID;

@SpringBootTest(
    classes = EtRetainAndDisposePolicyTest.TestApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.NONE
)
@ActiveProfiles("test")
class EtRetainAndDisposePolicyTest {

    private static final EtCosPostgresqlContainer POSTGRES = EtCosPostgresqlContainer.getInstance();

    static {
        POSTGRES.start();
    }

    @Autowired
    private NamedParameterJdbcTemplate jdbc;

    @Autowired
    private EtRetainAndDisposePolicy policy;

    @SpringBootConfiguration
    @Import({
        DecentralisedDataConfiguration.class,
        JacksonConfiguration.class,
        EtRetainAndDisposeClosedCaseRules.class,
        EtRetainAndDisposePolicy.class
    })
    @ImportAutoConfiguration({
        DataSourceAutoConfiguration.class,
        FlywayAutoConfiguration.class,
        JdbcTemplateAutoConfiguration.class
    })
    static class TestApplication {
    }

    @BeforeEach
    void setUp() {
        jdbc.getJdbcTemplate().execute("truncate table ccd.case_data cascade");
    }

    @Test
    void findsDeletedCasesImmediatelyDraftsAndClosedCasesPastTheRetentionPeriod() {
        insertCase(6, SCOTLAND_CASE_TYPE_ID, CaseState.Delete.name(), 0);
        insertCase(2, SCOTLAND_CASE_TYPE_ID, CaseState.AWAITING_SUBMISSION_TO_HMCTS.name(), 500);
        insertCase(1, ENGLANDWALES_CASE_TYPE_ID, CaseState.AWAITING_SUBMISSION_TO_HMCTS.name(), 366);
        insertCase(3, ENGLANDWALES_CASE_TYPE_ID, CaseState.AWAITING_SUBMISSION_TO_HMCTS.name(), 365);
        insertCase(4, ENGLANDWALES_CASE_TYPE_ID, CaseState.Submitted.name(), 500);
        insertCase(5, "ET_Admin", CaseState.AWAITING_SUBMISSION_TO_HMCTS.name(), 500);
        insertCase(7, "ET_Admin", CaseState.Delete.name(), 0);

        // Closed cases
        // 8: Rejected closed case > 1 year -> true
        insertCase(8, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, 500, rejectedSingleClosedData());
        // 9: Accepted closed case > 1 year with valid jurCodes -> true
        insertCase(9, SCOTLAND_CASE_TYPE_ID, CLOSED_STATE, 500, """
            {
              "caseType": "Single",
              "preAcceptCase": {"caseAccepted": "Yes"},
              "jurCodesCollection": [
                {
                  "id": "1",
                  "value": {
                    "juridictionCodesList": "BOC",
                    "judgmentOutcome": "Successful at hearing",
                    "disposalDate": "2023-01-15"
                  }
                }
              ]
            }
            """);
        // 10: Closed case <= 1 year (200 days) -> filtered by SQL
        insertCase(10, SCOTLAND_CASE_TYPE_ID, CLOSED_STATE, 200, rejectedSingleClosedData());
        // 11: Closed case without preAcceptCase -> returns false
        insertCase(11, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, 500, "{\"caseType\": \"Single\"}");
        // 12: Closed case for ET_Admin -> filtered by SQL
        insertCase(12, "ET_Admin", CLOSED_STATE, 500, rejectedSingleClosedData());
        // 13: Accepted closed case with 'Not allocated' outcome -> returns false
        insertCase(13, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, 500, """
            {
              "caseType": "Single",
              "preAcceptCase": {"caseAccepted": "Yes"},
              "jurCodesCollection": [
                {
                  "id": "1",
                  "value": {
                    "juridictionCodesList": "BOC",
                    "judgmentOutcome": "Not allocated",
                    "disposalDate": "2023-01-15"
                  }
                }
              ]
            }
            """);
        // 14: Accepted closed case missing disposal date -> returns false
        insertCase(14, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, 500, """
            {
              "caseType": "Single",
              "preAcceptCase": {"caseAccepted": "Yes"},
              "jurCodesCollection": [
                {"id": "1", "value": {"juridictionCodesList": "BOC", "judgmentOutcome": "Dismissed at hearing"}}
              ]
            }
            """);
        // 15: Accepted closed case with multiple jurisdictions, one missing disposal date -> returns false
        insertCase(15, SCOTLAND_CASE_TYPE_ID, CLOSED_STATE, 500, """
            {
              "caseType": "Single",
              "preAcceptCase": {"caseAccepted": "Yes"},
              "jurCodesCollection": [
                {
                  "id": "1",
                  "value": {
                    "juridictionCodesList": "BOC",
                    "judgmentOutcome": "Successful at hearing",
                    "disposalDate": "2023-01-15"
                  }
                },
                {
                  "id": "2",
                  "value": {
                    "juridictionCodesList": "WA",
                    "judgmentOutcome": "Dismissed at hearing"
                  }
                }
              ]
            }
            """);
        // 16: Accepted closed case with multiple valid jurisdictions -> returns true
        insertCase(16, SCOTLAND_CASE_TYPE_ID, CLOSED_STATE, 500, """
            {
              "caseType": "Single",
              "preAcceptCase": {"caseAccepted": "Yes"},
              "jurCodesCollection": [
                {
                  "id": "1",
                  "value": {
                    "juridictionCodesList": "BOC",
                    "judgmentOutcome": "Successful at hearing",
                    "disposalDate": "2023-01-15"
                  }
                },
                {
                  "id": "2",
                  "value": {
                    "juridictionCodesList": "WA",
                    "judgmentOutcome": "Dismissed at hearing",
                    "disposalDate": "2023-01-16"
                  }
                }
              ]
            }
            """);
        // 17: Accepted closed case with empty jurCodesCollection -> returns false
        insertCase(17, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, 500, """
            {
              "caseType": "Single",
              "preAcceptCase": {"caseAccepted": "Yes"},
              "jurCodesCollection": []
            }
            """);

        assertThat(policy.findCandidatesForDisposal()).containsExactly(1L, 2L, 6L, 8L, 9L, 16L);
    }

    @Test
    void excludesClosedCasesWithinRetentionPeriod() {
        insertCase(101, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, 200, rejectedSingleClosedData());

        assertThat(policy.findCandidatesForDisposal()).isEmpty();
    }

    @Test
    void excludesClosedCasesInAMultiple() {
        insertCase(201, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, 500, """
            {
              "caseType": "Multiple",
              "preAcceptCase": {"caseAccepted": "No"}
            }
            """);
        insertCase(202, SCOTLAND_CASE_TYPE_ID, CLOSED_STATE, 500, rejectedSingleClosedData());

        assertThat(policy.findCandidatesForDisposal()).containsExactly(202L);
    }

    @Test
    void excludesClosedCasesWithInterventionRequired() {
        insertCase(401, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, 500, """
            {
              "caseType": "Single",
              "preAcceptCase": {"caseAccepted": "No"},
              "additionalCaseInfo": {"interventionRequired": "Yes"}
            }
            """);
        insertCase(402, SCOTLAND_CASE_TYPE_ID, CLOSED_STATE, 500, rejectedSingleClosedData());

        assertThat(policy.findCandidatesForDisposal()).containsExactly(402L);
    }

    @Test
    void excludesClosedCasesWithLiveAppeal() {
        insertCase(301, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, 500, """
            {
              "caseType": "Single",
              "preAcceptCase": {"caseAccepted": "No"},
              "additionalCaseInfo": {"additional_live_appeal": "Yes"}
            }
            """);
        insertCase(302, SCOTLAND_CASE_TYPE_ID, CLOSED_STATE, 500, rejectedSingleClosedData());

        assertThat(policy.findCandidatesForDisposal()).containsExactly(302L);
    }

    private static String rejectedSingleClosedData() {
        return """
            {"caseType": "Single", "preAcceptCase": {"caseAccepted": "No"}}
            """;
    }

    private void insertCase(long reference, String caseType, String state, int ageInDays) {
        insertCase(reference, caseType, state, ageInDays, "{}");
    }

    private void insertCase(long reference, String caseType, String state, int ageInDays, String data) {
        jdbc.update(
            """
            insert into ccd.case_data (
                id,
                reference,
                created_date,
                last_modified,
                security_classification,
                jurisdiction,
                case_type_id,
                state,
                data
            ) values (
                :reference,
                :reference,
                current_timestamp - make_interval(days => :ageInDays),
                current_timestamp - make_interval(days => :ageInDays),
                'PUBLIC',
                'EMPLOYMENT',
                :caseType,
                :state,
                :data::jsonb
            )
            """,
            Map.of(
                "reference", reference,
                "caseType", caseType,
                "state", state,
                "ageInDays", ageInDays,
                "data", data
            )
        );
        jdbc.update(
            """
            update ccd.case_data
            set last_state_modified_date = current_timestamp - make_interval(days => :ageInDays)
            where reference = :reference
            """,
            Map.of(
                "reference", reference,
                "ageInDays", ageInDays
            )
        );
    }
}
