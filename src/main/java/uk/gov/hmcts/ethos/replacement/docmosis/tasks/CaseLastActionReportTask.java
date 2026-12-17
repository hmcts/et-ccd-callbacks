package uk.gov.hmcts.ethos.replacement.docmosis.tasks;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.ethos.replacement.docmosis.service.EmailService;
import uk.gov.service.notify.NotificationClientException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;

import static uk.gov.service.notify.NotificationClient.prepareUpload;

/**
 * Scheduled task that queries case details and the latest substantive CCD event for a configured
 * list of case IDs, formats the output as a CSV, and emails it via GOV.UK Notify.
 *
 * <p>Configure the target cases via {@code CRON_RECONFIGURATION_CASE_IDS} (comma- or
 * whitespace-separated CCD case references, optionally gzip+Base64 encoded with a {@code gzip:}
 * prefix) and set {@code TASK_NAME=CaseLastActionReportTask}.</p>
 */
@Component
@Slf4j
public class CaseLastActionReportTask implements Runnable {

    static final int QUERY_BATCH_SIZE = 500;
    static final String GZIP_PREFIX = "gzip:";
    static final String REPORT_RUN_MODE = "REPORT";
    static final String REPORT_FILENAME = "case-last-action-report.csv";
    static final String CSV_HEADER = "ccd_case_id,ethos_case_reference,case_type,managing_office,"
            + "conciliation_track,receipt_date,state,case_notes,last_action_event,last_action_date,"
            + "last_action_date_only";

    static final String FIND_CASE_LAST_ACTIONS_SQL = """
        SELECT
            cd.reference::varchar                   AS ccd_case_id,
            cd.data->>'ethosCaseReference'          AS ethos_case_reference,
            cd.data->>'caseType'                    AS case_type,
            cd.data->>'managingOffice'              AS managing_office,
            cd.data->>'conciliationTrack'           AS conciliation_track,
            NULLIF(cd.data->>'receiptDate', '')::date AS receipt_date,
            cd.state                                AS state,
            cd.data->>'caseNotes'                   AS case_notes,
            last_action.event_id                    AS last_action_event,
            last_action.created_date                AS last_action_date
        FROM ccd.case_data cd
        LEFT JOIN LATERAL (
            SELECT e.event_id, e.created_date
            FROM ccd.case_event e
            WHERE e.case_data_id = cd.id
              AND e.event_id NOT IN (
                  'UPDATE_HUBLINK_STATUS',
                  'UPDATE_NOTIFICATION_STATE',
                  'fixCaseAPI',
                  'STORE_CLAIMANT_TSE',
                  'migrateCaseFlags',
                  'WA_EXPIRED_BF_ACTION_TASK',
                  'UPDATE_CASE_SUBMITTED',
                  'INITIATE_CASE_DRAFT',
                  'RECONFIGURE_WA_TASKS',
                  'STORE_PSE_RESPONSE',
                  'SUBMIT_CASE_DRAFT',
                  'SUBMIT_STORED_PSE_RESPONSE',
                  'UPDATE_CASE_DRAFT',
                  'UPDATE_NOTIFICATION_RESPONSE'
              )
            ORDER BY e.id DESC
            LIMIT 1
        ) last_action ON TRUE
        WHERE cd.reference IN (:caseReferences)
        ORDER BY last_action.created_date
        """;

    static final RowMapper<CaseLastActionRow> CASE_LAST_ACTION_ROW_MAPPER = (rs, rowNum) -> {
        Timestamp lastActionTimestamp = rs.getTimestamp("last_action_date");
        return new CaseLastActionRow(
                rs.getString("ccd_case_id"),
                rs.getString("ethos_case_reference"),
                rs.getString("case_type"),
                rs.getString("managing_office"),
                rs.getString("conciliation_track"),
                rs.getString("receipt_date"),
                rs.getString("state"),
                rs.getString("case_notes"),
                rs.getString("last_action_event"),
                lastActionTimestamp == null ? null : lastActionTimestamp.toLocalDateTime()
        );
    };

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final EmailService emailService;
    private final String configuredCaseIdsString;
    private final String serviceOwnerEmail;
    private final String reportTemplateId;

    @Autowired
    public CaseLastActionReportTask(
            NamedParameterJdbcTemplate jdbcTemplate,
            EmailService emailService,
            @Value("${cron.reconfigurationCaseIds:}") String configuredCaseIdsString,
            @Value("${notifications.et1ServiceOwnerNotificationEmail}") String serviceOwnerEmail,
            @Value("${notifications.dataQualityReportTemplateId}") String reportTemplateId) {
        this.jdbcTemplate = jdbcTemplate;
        this.emailService = emailService;
        this.configuredCaseIdsString = configuredCaseIdsString;
        this.serviceOwnerEmail = serviceOwnerEmail;
        this.reportTemplateId = reportTemplateId;
    }

    @Override
    public void run() {
        List<Long> caseReferences = parseCaseReferences(configuredCaseIdsString);
        if (caseReferences.isEmpty()) {
            log.info("No case IDs configured for case last action report task");
            return;
        }

        log.info("Case last action report task started; configuredCases={}", caseReferences.size());

        List<CaseLastActionRow> rows = new ArrayList<>();
        for (int start = 0; start < caseReferences.size(); start += QUERY_BATCH_SIZE) {
            List<Long> batch = caseReferences.subList(start, Math.min(start + QUERY_BATCH_SIZE, caseReferences.size()));
            MapSqlParameterSource parameters = new MapSqlParameterSource()
                    .addValue("caseReferences", batch);
            List<CaseLastActionRow> batchRows = jdbcTemplate.query(
                    FIND_CASE_LAST_ACTIONS_SQL, parameters, CASE_LAST_ACTION_ROW_MAPPER);
            rows.addAll(batchRows);
        }

        rows.sort(Comparator.comparing(
                CaseLastActionRow::lastActionDate,
                Comparator.nullsLast(Comparator.naturalOrder())));

        int unmatchedCount = Math.max(0, caseReferences.size() - rows.size());
        log.info("Case last action report query completed; matched={}, unmatched={}",
                rows.size(), unmatchedCount);

        if (rows.isEmpty()) {
            log.info("No matching cases found; skipping report email");
            return;
        }

        sendReport(rows);
    }

    static List<Long> parseCaseReferences(String rawCaseIds) {
        if (StringUtils.isBlank(rawCaseIds)) {
            return List.of();
        }
        String decodedCaseIds = decodeIfGzipped(rawCaseIds.strip());
        return Arrays.stream(decodedCaseIds.split("[,\\s]+"))
                .map(String::strip)
                .filter(StringUtils::isNotBlank)
                .map(Long::parseLong)
                .distinct()
                .toList();
    }

    private static String decodeIfGzipped(String value) {
        if (!value.startsWith(GZIP_PREFIX)) {
            return value;
        }
        String encodedPayload = value.substring(GZIP_PREFIX.length()).strip();
        byte[] compressedBytes = Base64.getMimeDecoder().decode(encodedPayload);
        try (ByteArrayInputStream byteStream = new ByteArrayInputStream(compressedBytes);
             GZIPInputStream gzipStream = new GZIPInputStream(byteStream)) {
            return new String(gzipStream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalArgumentException("Failed to decompress gzip-encoded case IDs", ex);
        }
    }

    static String buildCsv(List<CaseLastActionRow> rows) {
        String body = rows.stream()
                .map(CaseLastActionReportTask::toCsvRow)
                .collect(Collectors.joining("\n"));
        return body.isEmpty() ? CSV_HEADER : CSV_HEADER + "\n" + body;
    }

    static String escapeCsv(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuoting = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needsQuoting) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static String toCsvRow(CaseLastActionRow row) {
        String lastActionDate = row.lastActionDate() == null ? "" : row.lastActionDate().toString();
        String lastActionDateOnly = row.lastActionDate() == null ? "" : row.lastActionDate().toLocalDate().toString();
        return String.join(",",
                escapeCsv(row.ccdCaseId()),
                escapeCsv(row.ethosCaseReference()),
                escapeCsv(row.caseType()),
                escapeCsv(row.managingOffice()),
                escapeCsv(row.conciliationTrack()),
                escapeCsv(row.receiptDate()),
                escapeCsv(row.state()),
                escapeCsv(row.caseNotes()),
                escapeCsv(row.lastActionEvent()),
                escapeCsv(lastActionDate),
                escapeCsv(lastActionDateOnly));
    }

    private void sendReport(List<CaseLastActionRow> rows) {
        String csv = buildCsv(rows);
        try {
            emailService.sendEmail(reportTemplateId, serviceOwnerEmail, Map.of(
                    "runMode", REPORT_RUN_MODE,
                    "correctionsCount", rows.size(),
                    "failuresCount", 0,
                    "dataQualityReportCsv", prepareUpload(csv.getBytes(StandardCharsets.UTF_8), REPORT_FILENAME)));
            log.info("Case last action report email sent with {} rows", rows.size());
        } catch (NotificationClientException ex) {
            log.error("Unable to prepare case last action CSV report attachment", ex);
        }
    }

    record CaseLastActionRow(
            String ccdCaseId,
            String ethosCaseReference,
            String caseType,
            String managingOffice,
            String conciliationTrack,
            String receiptDate,
            String state,
            String caseNotes,
            String lastActionEvent,
            LocalDateTime lastActionDate) {
    }
}
