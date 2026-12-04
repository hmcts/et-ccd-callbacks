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
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.EtCosPostgresqlContainer;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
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
    @Import({DecentralisedDataConfiguration.class, EtRetainAndDisposePolicy.class})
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
    void findsDeletedCasesImmediatelyAndDraftsPastTheExistingRetentionPeriod() {
        insertCase(6, SCOTLAND_CASE_TYPE_ID, "Delete", 0);
        insertCase(2, SCOTLAND_CASE_TYPE_ID, "AWAITING_SUBMISSION_TO_HMCTS", 500);
        insertCase(1, ENGLANDWALES_CASE_TYPE_ID, "AWAITING_SUBMISSION_TO_HMCTS", 366);
        insertCase(3, ENGLANDWALES_CASE_TYPE_ID, "AWAITING_SUBMISSION_TO_HMCTS", 365);
        insertCase(4, ENGLANDWALES_CASE_TYPE_ID, "Submitted", 500);
        insertCase(5, "ET_Admin", "AWAITING_SUBMISSION_TO_HMCTS", 500);
        insertCase(7, "ET_Admin", "Delete", 0);

        assertThat(policy.findCandidatesForDisposal()).containsExactly(1L, 2L, 6L);
    }

    @Test
    void disposeRemovesOffBlobDomainRowsForCaseReference() {
        long reference = 42L;
        insertCase(reference, ENGLANDWALES_CASE_TYPE_ID, "Delete", 0);
        insertOffBlobDomainRows(reference);

        policy.dispose(reference);

        assertThat(countOffBlobDomainRows(reference)).isZero();
        assertThat(caseExists(reference)).isTrue();
    }

    @Test
    void disposeDoesNothingWhenOffBlobDomainRowsAreMissing() {
        long reference = 99L;
        insertCase(reference, SCOTLAND_CASE_TYPE_ID, "Delete", 0);

        policy.dispose(reference);

        assertThat(countOffBlobDomainRows(reference)).isZero();
        assertThat(caseExists(reference)).isTrue();
    }

    private void insertCase(long reference, String caseType, String state, int ageInDays) {
        jdbc.update(
            """
            insert into ccd.case_data (
                id,
                reference,
                created_date,
                security_classification,
                jurisdiction,
                case_type_id,
                state,
                data
            ) values (
                :reference,
                :reference,
                current_timestamp - make_interval(days => :ageInDays),
                'PUBLIC',
                'EMPLOYMENT',
                :caseType,
                :state,
                '{}'::jsonb
            )
            """,
            Map.of(
                "reference", reference,
                "caseType", caseType,
                "state", state,
                "ageInDays", ageInDays
            )
        );
    }

    private void insertOffBlobDomainRows(long reference) {
        jdbc.update(
            "insert into public.hub_link_status (case_reference, data) values (:reference, '{}'::jsonb)",
            Map.of("reference", reference)
        );
        jdbc.update(
            "insert into public.digital_case_file (case_reference) values (:reference)",
            Map.of("reference", reference)
        );
        jdbc.update(
            """
                insert into public.notification_view (case_reference, item_id)
                values (:reference, 'notification-1')
                """,
            Map.of("reference", reference)
        );
    }

    private int countOffBlobDomainRows(long reference) {
        Map<String, Long> params = Map.of("reference", reference);
        return countRows("select count(*) from public.hub_link_status where case_reference = :reference", params)
            + countRows("select count(*) from public.digital_case_file where case_reference = :reference", params)
            + countRows("select count(*) from public.notification_view where case_reference = :reference", params);
    }

    private int countRows(String sql, Map<String, Long> params) {
        Integer count = jdbc.queryForObject(sql, params, Integer.class);
        return count == null ? 0 : count;
    }

    private boolean caseExists(long reference) {
        Integer count = jdbc.queryForObject(
            "select count(*) from ccd.case_data where reference = :reference",
            Map.of("reference", reference),
            Integer.class
        );
        return count != null && count == 1;
    }
}
