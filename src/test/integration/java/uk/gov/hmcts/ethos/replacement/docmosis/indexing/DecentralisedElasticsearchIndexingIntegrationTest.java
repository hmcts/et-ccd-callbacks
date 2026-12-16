package uk.gov.hmcts.ethos.replacement.docmosis.indexing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.elasticsearch.ElasticsearchContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import uk.gov.hmcts.ccd.sdk.config.DecentralisedFlywayAutoConfiguration;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.EtCosPostgresqlContainer;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Testcontainers
class DecentralisedElasticsearchIndexingIntegrationTest {

    private static final String CASE_TYPE = "ET_EnglandWales";
    private static final String CASE_INDEX = "et_englandwales_cases";
    private static final String GLOBAL_SEARCH_INDEX = "global_search";
    private static final long CASE_ID = 900_001L;
    private static final long CASE_REFERENCE = 1_700_000_000_000_001L;
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private static final EtCosPostgresqlContainer POSTGRES = EtCosPostgresqlContainer.getInstance();

    @Container
    private static final ElasticsearchContainer ELASTICSEARCH = new ElasticsearchContainer(
        DockerImageName.parse("docker.elastic.co/elasticsearch/elasticsearch:9.4.2"))
        .withEnv("xpack.security.enabled", "false");

    private ConfigurableApplicationContext context;

    @BeforeAll
    static void startPostgres() {
        POSTGRES.start();
    }

    @AfterEach
    void closeContext() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    void indexesNewAndUpdatedEtCaseIntoElasticsearch() throws Exception {
        context = startIndexerContext();

        String initialData = """
            {
              "ethosCaseReference": "1800001/2026",
              "claimant": "Jane Claimant",
              "respondent": "Acme Ltd",
              "currentPosition": "Manually Created",
              "SearchCriteria": {
                "SearchParties": [
                  {
                    "id": "party-1",
                    "value": {
                      "Name": "Jane Claimant"
                    }
                  }
                ]
              }
            }
            """;

        final long initialRevision = upsertCase("Submitted", initialData, "initiateCase");

        awaitQueueDrained();
        assertThat(deadLetterCount()).isZero();

        JsonNode initialDoc = fetchDocument(CASE_INDEX, CASE_ID);
        assertThat(initialDoc.path("found").asBoolean()).isTrue();
        assertThat(initialDoc.path("_version").asLong()).isEqualTo(initialRevision);
        assertThat(initialDoc.path("_source").path("reference").asLong()).isEqualTo(CASE_REFERENCE);
        assertThat(initialDoc.path("_source").path("state").asText()).isEqualTo("Submitted");
        assertThat(initialDoc.path("_source").path("data").path("ethosCaseReference").asText())
            .isEqualTo("1800001/2026");
        assertThat(initialDoc.path("_source").path("data").path("currentPosition").asText())
            .isEqualTo("Manually Created");

        JsonNode globalSearchDoc = fetchDocument(GLOBAL_SEARCH_INDEX, CASE_ID);
        assertThat(globalSearchDoc.path("found").asBoolean()).isTrue();
        assertThat(globalSearchDoc.path("_version").asLong()).isEqualTo(initialRevision);
        assertThat(globalSearchDoc.path("_source").path("data").has("SearchCriteria")).isTrue();

        String updatedData = """
            {
              "ethosCaseReference": "1800001/2026",
              "claimant": "Jane Claimant",
              "respondent": "Acme Ltd",
              "currentPosition": "Case Accepted",
              "SearchCriteria": {
                "SearchParties": [
                  {
                    "id": "party-1",
                    "value": {
                      "Name": "Jane Claimant"
                    }
                  }
                ]
              }
            }
            """;

        long updatedRevision = upsertCase("Accepted", updatedData, "updateCase");
        assertThat(updatedRevision).isGreaterThan(initialRevision);

        awaitQueueDrained();
        assertThat(deadLetterCount()).isZero();

        JsonNode updatedDoc = fetchDocument(CASE_INDEX, CASE_ID);
        assertThat(updatedDoc.path("found").asBoolean()).isTrue();
        assertThat(updatedDoc.path("_version").asLong()).isEqualTo(updatedRevision);
        assertThat(updatedDoc.path("_source").path("state").asText()).isEqualTo("Accepted");
        assertThat(updatedDoc.path("_source").path("data").path("currentPosition").asText())
            .isEqualTo("Case Accepted");
    }

    private ConfigurableApplicationContext startIndexerContext() {
        return new SpringApplicationBuilder(IndexerTestConfig.class)
            .properties(Map.of(
                "spring.main.web-application-type", "none",
                "spring.datasource.url", POSTGRES.getJdbcUrl(),
                "spring.datasource.username", POSTGRES.getUsername(),
                "spring.datasource.password", POSTGRES.getPassword(),
                "spring.flyway.locations", "classpath:db/migration",
                "ELASTIC_SEARCH_HOSTS", "http://" + ELASTICSEARCH.getHttpHostAddress(),
                "ccd.sdk.decentralised.es-indexer.enabled", "true",
                "ccd.sdk.decentralised.poll-interval-ms", "500",
                "ccd.sdk.indexing.drain-delay-ms", "50"
            ))
            .run();
    }

    private long upsertCase(String state, String data, String eventId) {
        NamedParameterJdbcTemplate jdbc = context.getBean(NamedParameterJdbcTemplate.class);
        TransactionTemplate tx = context.getBean(TransactionTemplate.class);

        Long revision = tx.execute(status -> {
            Boolean exists = jdbc.queryForObject(
                "select exists(select 1 from ccd.case_data where reference = :reference)",
                Map.of("reference", CASE_REFERENCE),
                Boolean.class);

            MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", CASE_ID)
                .addValue("reference", CASE_REFERENCE)
                .addValue("case_type", CASE_TYPE)
                .addValue("state", state)
                .addValue("data", data);

            if (Boolean.TRUE.equals(exists)) {
                jdbc.update(
                    """
                    update ccd.case_data
                       set state = :state,
                           data = :data::jsonb,
                           last_modified = now() at time zone 'UTC'
                     where reference = :reference
                    """,
                    params);
            } else {
                jdbc.update(
                    """
                    insert into ccd.case_data (
                        id,
                        reference,
                        version,
                        jurisdiction,
                        case_type_id,
                        state,
                        data,
                        supplementary_data,
                        security_classification,
                        created_date,
                        last_modified,
                        last_state_modified_date
                    ) values (
                        :id,
                        :reference,
                        1,
                        'EMPLOYMENT',
                        :case_type,
                        :state,
                        :data::jsonb,
                        '{"HMCTSServiceId": "BHA1"}'::jsonb,
                        'PUBLIC',
                        now() at time zone 'UTC',
                        now() at time zone 'UTC',
                        now() at time zone 'UTC'
                    )
                    """,
                    params);
            }

            Long currentRevision = jdbc.queryForObject(
                "select case_revision from ccd.case_data where reference = :reference",
                Map.of("reference", CASE_REFERENCE),
                Long.class);

            jdbc.update(
                """
                insert into ccd.case_event (
                    case_data_id,
                    case_type_version,
                    event_id,
                    summary,
                    description,
                    user_id,
                    case_type_id,
                    state_id,
                    data,
                    user_first_name,
                    user_last_name,
                    event_name,
                    state_name,
                    security_classification,
                    version,
                    case_revision,
                    idempotency_key
                ) values (
                    :id,
                    1,
                    :event_id,
                    'Integration test event',
                    'Integration test event',
                    'test-user',
                    :case_type,
                    :state,
                    :data::jsonb,
                    'Test',
                    'User',
                    'Integration test event',
                    :state,
                    'PUBLIC',
                    1,
                    :case_revision,
                    :idempotency_key
                )
                """,
                new MapSqlParameterSource()
                    .addValue("id", CASE_ID)
                    .addValue("event_id", eventId)
                    .addValue("case_type", CASE_TYPE)
                    .addValue("state", state)
                    .addValue("data", data)
                    .addValue("case_revision", currentRevision)
                    .addValue("idempotency_key", UUID.randomUUID()));

            return currentRevision;
        });

        assertThat(revision).isNotNull();
        return revision;
    }

    private void awaitQueueDrained() {
        NamedParameterJdbcTemplate jdbc = context.getBean(NamedParameterJdbcTemplate.class);
        await().atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(250))
            .untilAsserted(() -> {
                Integer remaining = jdbc.queryForObject(
                    "select count(*) from ccd.es_queue where reference = :reference",
                    Map.of("reference", CASE_REFERENCE),
                    Integer.class);
                assertThat(remaining).isZero();
            });
    }

    private int deadLetterCount() {
        NamedParameterJdbcTemplate jdbc = context.getBean(NamedParameterJdbcTemplate.class);
        Integer count = jdbc.queryForObject(
            """
            select count(*)
            from ccd.es_dead_letter_queue dlq
            join ccd.case_event ce on ce.id = dlq.case_event_id
            join ccd.case_data cd on cd.id = ce.case_data_id
            where cd.reference = :reference
            """,
            Map.of("reference", CASE_REFERENCE),
            Integer.class);
        return count == null ? 0 : count;
    }

    private JsonNode fetchDocument(String index, long docId) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create("http://" + ELASTICSEARCH.getHttpHostAddress() + "/" + index + "/_doc/" + docId))
            .GET()
            .build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode())
            .as("Expected ES document %s/%s to exist, body=%s", index, docId, response.body())
            .isEqualTo(200);
        return MAPPER.readTree(response.body());
    }

    @SpringBootConfiguration
    @ImportAutoConfiguration({
        DataSourceAutoConfiguration.class,
        DataSourceTransactionManagerAutoConfiguration.class,
        JdbcTemplateAutoConfiguration.class,
        TransactionAutoConfiguration.class,
        FlywayAutoConfiguration.class,
        DecentralisedFlywayAutoConfiguration.class
    })
    @ComponentScan(
        basePackages = "uk.gov.hmcts.ccd.sdk",
        useDefaultFilters = false,
        includeFilters = @ComponentScan.Filter(
            type = FilterType.REGEX,
            pattern = "uk\\.gov\\.hmcts\\.ccd\\.sdk\\.DecentralisedESIndexer"
        )
    )
    static class IndexerTestConfig {
    }
}
