package uk.gov.hmcts.ethos.replacement.docmosis.tasks;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import uk.gov.hmcts.ethos.replacement.docmosis.service.EmailService;
import uk.gov.hmcts.ethos.replacement.docmosis.tasks.CaseLastActionReportTask.CaseLastActionRow;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CaseLastActionReportTaskTest {

    private static final String SERVICE_OWNER_EMAIL = "service.owner@example.com";
    private static final String REPORT_TEMPLATE_ID = "report-template-id";
    private static final long CASE_REF_1 = 1_780_063_260_089_141L;
    private static final long CASE_REF_2 = 1_780_084_504_536_887L;

    @Mock
    private NamedParameterJdbcTemplate jdbcTemplate;
    @Mock
    private EmailService emailService;

    @Test
    void run_doesNothingWhenNoCaseIdsConfigured() {
        CaseLastActionReportTask task = createTask("   ");

        task.run();

        verify(jdbcTemplate, never()).query(any(String.class), any(MapSqlParameterSource.class), any(RowMapper.class));
        verify(emailService, never()).sendEmail(any(), any(), any());
    }

    @Test
    void run_skipsEmailWhenQueryReturnsNoRows() {
        when(jdbcTemplate.query(
                eq(CaseLastActionReportTask.FIND_CASE_LAST_ACTIONS_SQL),
                any(MapSqlParameterSource.class),
                any(RowMapper.class)))
                .thenReturn(List.of());

        CaseLastActionReportTask task = createTask(String.valueOf(CASE_REF_1));
        task.run();

        verify(emailService, never()).sendEmail(any(), any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void run_queriesCasesSortsByLastActionDateAndSendsCsvEmail() {
        LocalDateTime earlierDate = LocalDateTime.of(2025, 1, 10, 9, 30, 0);
        LocalDateTime laterDate = LocalDateTime.of(2025, 2, 15, 14, 0, 0);

        CaseLastActionRow laterRow = new CaseLastActionRow(
                String.valueOf(CASE_REF_1), "6000001/2025", "Single", "Manchester",
                "Short Track", "2025-01-01", "Accepted", "Note with, comma and \"quotes\"\nline2",
                "LIST_HEARING", laterDate);
        CaseLastActionRow nullDateRow = new CaseLastActionRow(
                "1780061249000627", "6000003/2025", "Single", "Leeds",
                null, null, "Submitted", null, null, null);
        CaseLastActionRow earlierRow = new CaseLastActionRow(
                String.valueOf(CASE_REF_2), "6000002/2025", "Multiple", "London Central",
                "Standard Track", "2025-01-02", "Submitted", "Plain note",
                "ACCEPT_CASE", earlierDate);

        when(jdbcTemplate.query(
                eq(CaseLastActionReportTask.FIND_CASE_LAST_ACTIONS_SQL),
                any(MapSqlParameterSource.class),
                any(RowMapper.class)))
                .thenReturn(List.of(laterRow, nullDateRow, earlierRow));

        CaseLastActionReportTask task = createTask(CASE_REF_1 + ", " + CASE_REF_2 + "\n1780061249000627");
        task.run();

        ArgumentCaptor<Map<String, ?>> personalisationCaptor = ArgumentCaptor.forClass(Map.class);
        verify(emailService).sendEmail(
                eq(REPORT_TEMPLATE_ID), eq(SERVICE_OWNER_EMAIL), personalisationCaptor.capture());

        Map<String, ?> personalisation = personalisationCaptor.getValue();
        assertThat(personalisation.get("runMode")).isEqualTo(CaseLastActionReportTask.REPORT_RUN_MODE);
        assertThat(personalisation.get("correctionsCount")).isEqualTo(3);
        assertThat(personalisation.get("failuresCount")).isEqualTo(0);

        JSONObject upload = (JSONObject) personalisation.get("dataQualityReportCsv");
        assertThat(upload.getString("filename")).isEqualTo(CaseLastActionReportTask.REPORT_FILENAME);
        String decodedCsv = new String(
                Base64.getDecoder().decode(upload.getString("file")), StandardCharsets.UTF_8);

        assertThat(decodedCsv).isEqualTo(
                CaseLastActionReportTask.CSV_HEADER + "\n"
                        + CASE_REF_2 + ",6000002/2025,Multiple,London Central,Standard Track,"
                        + "2025-01-02,Submitted,Plain note,ACCEPT_CASE,2025-01-10T09:30,2025-01-10\n"
                        + CASE_REF_1 + ",6000001/2025,Single,Manchester,Short Track,"
                        + "2025-01-01,Accepted,\"Note with, comma and \"\"quotes\"\"\nline2\","
                        + "LIST_HEARING,2025-02-15T14:00,2025-02-15\n"
                        + "1780061249000627,6000003/2025,Single,Leeds,,,Submitted,,,,");
    }

    @Test
    void run_batchesLargeCaseListsAndSortsAcrossBatches() {
        String manyIds = LongStream.range(1_700_000_000_000_001L, 1_700_000_000_000_503L)
                .mapToObj(String::valueOf)
                .collect(Collectors.joining(","));

        CaseLastActionRow batch1Row = new CaseLastActionRow(
                "1700000000000001", "6000001/2025", "Single", "Leeds",
                "Standard Track", "2025-01-01", "Accepted", null,
                "LIST_HEARING", LocalDateTime.of(2025, 3, 1, 10, 0));
        CaseLastActionRow batch2Row = new CaseLastActionRow(
                "1700000000000501", "6000002/2025", "Single", "Leeds",
                "Standard Track", "2025-01-01", "Accepted", null,
                "ACCEPT_CASE", LocalDateTime.of(2025, 1, 1, 10, 0));

        when(jdbcTemplate.query(
                eq(CaseLastActionReportTask.FIND_CASE_LAST_ACTIONS_SQL),
                any(MapSqlParameterSource.class),
                any(RowMapper.class)))
                .thenReturn(List.of(batch1Row))
                .thenReturn(List.of(batch2Row));

        CaseLastActionReportTask task = createTask(manyIds);
        task.run();

        ArgumentCaptor<MapSqlParameterSource> paramsCaptor = ArgumentCaptor.forClass(MapSqlParameterSource.class);
        verify(jdbcTemplate, times(2)).query(
                eq(CaseLastActionReportTask.FIND_CASE_LAST_ACTIONS_SQL),
                paramsCaptor.capture(),
                any(RowMapper.class));

        List<MapSqlParameterSource> capturedParams = paramsCaptor.getAllValues();
        assertThat((List<?>) capturedParams.get(0).getValue("caseReferences")).hasSize(500);
        assertThat((List<?>) capturedParams.get(1).getValue("caseReferences")).hasSize(2);
        verify(emailService).sendEmail(eq(REPORT_TEMPLATE_ID), eq(SERVICE_OWNER_EMAIL), any());
    }

    @Test
    void parseCaseReferences_handlesBlankDuplicatesCommasAndNewlines() {
        assertThat(CaseLastActionReportTask.parseCaseReferences(null)).isEmpty();
        assertThat(CaseLastActionReportTask.parseCaseReferences("")).isEmpty();
        assertThat(CaseLastActionReportTask.parseCaseReferences(
                " 1780063260089141 , 1780084504536887 \n 1780063260089141 "))
                .containsExactly(CASE_REF_1, CASE_REF_2);
    }

    @Test
    void parseCaseReferences_decodesGzipBase64Payload() throws IOException {
        String raw = CASE_REF_1 + "," + CASE_REF_2 + "\n" + CASE_REF_1;
        String encoded = CaseLastActionReportTask.GZIP_PREFIX + gzipAndBase64(raw);

        assertThat(CaseLastActionReportTask.parseCaseReferences(encoded))
                .containsExactly(CASE_REF_1, CASE_REF_2);
    }

    @Test
    void parseCaseReferences_throwsOnInvalidGzipPayload() {
        String invalidGzip = CaseLastActionReportTask.GZIP_PREFIX
                + Base64.getEncoder().encodeToString("not-gzip-data".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> CaseLastActionReportTask.parseCaseReferences(invalidGzip))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Failed to decompress gzip-encoded case IDs");
    }

    @Test
    void escapeCsv_handlesNullPlainAndSpecialCharacters() {
        assertThat(CaseLastActionReportTask.escapeCsv(null)).isEmpty();
        assertThat(CaseLastActionReportTask.escapeCsv("simple")).isEqualTo("simple");
        assertThat(CaseLastActionReportTask.escapeCsv("a,b")).isEqualTo("\"a,b\"");
        assertThat(CaseLastActionReportTask.escapeCsv("a\"b")).isEqualTo("\"a\"\"b\"");
        assertThat(CaseLastActionReportTask.escapeCsv("a\rb")).isEqualTo("\"a\rb\"");
        assertThat(CaseLastActionReportTask.escapeCsv("a\nb")).isEqualTo("\"a\nb\"");
    }

    @Test
    void buildCsv_returnsHeaderOnlyWhenRowsEmpty() {
        assertThat(CaseLastActionReportTask.buildCsv(List.of())).isEqualTo(CaseLastActionReportTask.CSV_HEADER);
    }

    @Test
    void rowMapper_mapsResultSetWithAndWithoutTimestamp() throws Exception {
        try (ResultSet rs = mock(ResultSet.class)) {
            LocalDateTime createdDate = LocalDateTime.of(2025, 5, 20, 11, 15, 30);
            when(rs.getString("ccd_case_id")).thenReturn(String.valueOf(CASE_REF_1));
            when(rs.getString("ethos_case_reference")).thenReturn("6000001/2025");
            when(rs.getString("case_type")).thenReturn("Single");
            when(rs.getString("managing_office")).thenReturn("Manchester");
            when(rs.getString("conciliation_track")).thenReturn("Short Track");
            when(rs.getString("receipt_date")).thenReturn("2025-05-01");
            when(rs.getString("state")).thenReturn("Accepted");
            when(rs.getString("case_notes")).thenReturn("Some notes");
            when(rs.getString("last_action_event")).thenReturn("ACCEPT_CASE");
            when(rs.getTimestamp("last_action_date"))
                    .thenReturn(Timestamp.valueOf(createdDate))
                    .thenReturn(null);

            CaseLastActionRow withDate = CaseLastActionReportTask.CASE_LAST_ACTION_ROW_MAPPER.mapRow(rs, 0);
            assertThat(withDate).isNotNull();
            assertThat(withDate.ccdCaseId()).isEqualTo(String.valueOf(CASE_REF_1));
            assertThat(withDate.ethosCaseReference()).isEqualTo("6000001/2025");
            assertThat(withDate.lastActionDate()).isEqualTo(createdDate);

            CaseLastActionRow withoutDate = CaseLastActionReportTask.CASE_LAST_ACTION_ROW_MAPPER.mapRow(rs, 1);
            assertThat(withoutDate).isNotNull();
            assertThat(withoutDate.lastActionDate()).isNull();
        }
    }

    private static String gzipAndBase64(String input) throws IOException {
        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            try (GZIPOutputStream gzipStream = new GZIPOutputStream(outputStream)) {
                gzipStream.write(input.getBytes(StandardCharsets.UTF_8));
            }
            return Base64.getEncoder().encodeToString(outputStream.toByteArray());
        }
    }

    private CaseLastActionReportTask createTask(String caseIds) {
        return new CaseLastActionReportTask(
                jdbcTemplate, emailService, caseIds, SERVICE_OWNER_EMAIL, REPORT_TEMPLATE_ID);
    }
}
