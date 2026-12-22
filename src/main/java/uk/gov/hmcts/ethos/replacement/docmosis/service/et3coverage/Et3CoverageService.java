package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.Et3VettingType;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.Et3ProcessingRun;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageReport.Item;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageReport.Summary;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.TableMarkupConstants.TABLE_STRING;

/**
 * Asks the checker for coverage labels and turns them into caseworker warnings. Case text is not written back.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class Et3CoverageService {

    public static final String COVERAGE_MARKDOWN_MARK = "| <h2>Coverage check</h2>| |";
    private static final int WARNING_TEXT_LIMIT = 120;
    private static final int EXCERPT_LIMIT = 400;
    private static final String NO_MATCHING_TEXT = "ET3: the checker found no matching text.";
    private static final String UNAVAILABLE = "The coverage check could not be completed. Review the ET3 yourself.";
    private static final String NO_ET1_CLAIMS =
            "The ET1 claim details are missing, so the coverage check was not run. Review the ET3 yourself.";
    private static final String EMPTY_ET3 = "The ET3 response text is empty, so the coverage check was not run.";
    private static final String UNREADABLE_EMPTY =
            "The statement of case could not be read, and the text box is empty, so the coverage check was not run.";
    private static final String UNREADABLE =
            "The statement of case could not be read. The check used the text box only.";
    private static final String ADVISORY = "Advisory only. It does not decide the case.";
    private static final String DEGRADED = "The model did not return a usable label. Review the ET3 yourself.";

    private final Et3CoverageClient client;
    private final Et3StatementExtractor statementExtractor;
    private final Map<String, List<String>> warningsSeen = new ConcurrentHashMap<>();

    @Autowired(required = false)
    private Et3ProcessingRunStore processingRuns;

    @Autowired(required = false)
    private ObjectMapper objectMapper;

    /**
     * Removes the advisory tables from the display field so a saved case does not keep them.
     *
     * @param caseData the case being saved
     */
    public static void clearCoverageMarkdown(CaseData caseData) {
        if (caseData == null || caseData.getEt3Date() == null) {
            return;
        }
        String shown = caseData.getEt3Date();
        if (shown.startsWith(COVERAGE_MARKDOWN_MARK)
                || shown.startsWith(Et3ProcessingSuggestions.MARKDOWN_MARK)) {
            caseData.setEt3Date(null);
            return;
        }
        int mark = firstAdvisoryMark(shown);
        if (mark >= 0) {
            caseData.setEt3Date(shown.substring(0, mark));
        }
    }

    private static int firstAdvisoryMark(String shown) {
        int processing = shown.indexOf("\r\n\r\n" + Et3ProcessingSuggestions.MARKDOWN_MARK);
        int coverage = shown.indexOf("\r\n\r\n" + COVERAGE_MARKDOWN_MARK);
        if (processing < 0) {
            return coverage;
        }
        if (coverage < 0) {
            return processing;
        }
        return Math.min(processing, coverage);
    }

    /**
     * Runs a coverage check for the open case.
     *
     * @param caseData the case open in ExUI
     * @param caseId the case id, used only in the failure log
     * @param userToken the caseworker bearer token, used only to read the statement of case
     * @return warnings for the caseworker
     */
    public List<String> check(CaseData caseData, String caseId, String userToken) {
        if (caseId != null) {
            List<String> seen = warningsSeen.remove(caseId);
            if (seen != null) {
                return seen;
            }
        }
        Et3CoverageReport stored = storedReport(caseId, selectedRespondent(caseData));
        if (usable(stored)) {
            return warningsFor(stored, statementExtractor.extract(caseData, userToken, caseId));
        }
        return prepare(caseData, caseId, userToken).warnings();
    }

    /**
     * Markdown table for the ET3 Processing dates page. ExUI renders a Label, not the warning list.
     *
     * @param caseData the case open in ExUI
     * @param caseId the case id, used only in the failure log
     * @param userToken the caseworker bearer token, used only to read the statement of case
     * @return markdown for the coverage table
     */
    public String markdown(CaseData caseData, String caseId, String userToken) {
        Et3CoverageReport stored = storedReport(caseId, selectedRespondent(caseData));
        if (usable(stored)) {
            return markdownFor(stored, statementExtractor.extract(caseData, userToken, caseId));
        }
        Prepared prepared = prepare(caseData, caseId, userToken);
        if (caseId != null) {
            warningsSeen.put(caseId, prepared.warnings());
        }
        return prepared.markdown();
    }

    /**
     * Copies current processing answers onto blank fields for the selected respondent.
     * Answers that follow from the case are recalculated, including when no job run is stored.
     *
     * @param caseData the event case data, after any saved answers have been restored
     * @param caseId the case id
     */
    public void applySuggestions(CaseData caseData, String caseId) {
        Et3ProcessingSuggestions.applyIfBlank(caseData, currentAssessment(caseData, caseId));
    }

    /**
     * Markdown table of the processing answers for the dates page. Case-derived answers are
     * recalculated from the open case. A stored coverage result is kept when one exists.
     *
     * @param caseData the case open in ExUI
     * @param caseId the case id
     * @return markdown for the processing table
     */
    public String processingMarkdown(CaseData caseData, String caseId) {
        return Et3ProcessingSuggestions.markdown(currentAssessment(caseData, caseId), caseData);
    }

    /**
     * Stores the caseworker's saved answers as the current run for the selected respondent.
     * The same answers do not add a second row.
     *
     * @param caseData the case after the processing answers have been saved onto the respondent
     * @param caseId the case id
     */
    public void recordCaseworkerDecision(CaseData caseData, String caseId) {
        if (processingRuns == null || objectMapper == null || caseData == null) {
            return;
        }
        String respondentName = selectedRespondent(caseData);
        Et3VettingType answers = savedAnswers(caseData, respondentName);
        if (answers == null) {
            return;
        }
        long caseReference = caseReference(caseId);
        if (caseReference < 0) {
            return;
        }
        try {
            String decisionJson = objectMapper.writeValueAsString(answers);
            String runId = "cw-" + digest(caseId + "|" + respondentName + "|" + decisionJson);
            Et3ProcessingAssessment shown = latestAssessment(caseId, respondentName);
            String reportJson = shown == null ? "{}" : objectMapper.writeValueAsString(shown);
            processingRuns.append(Et3ProcessingRun.decided(
                    runId,
                    caseReference,
                    Instant.now(),
                    Et3ProcessingPrompt.VERSION,
                    reportJson,
                    decisionJson));
        } catch (Exception ex) {
            log.warn("Caseworker ET3 processing answers were not stored for case {} ({})",
                    caseId, ex.getClass().getSimpleName());
        }
    }

    /**
     * Read-only labels for the citizen check-your-answers page. This does not cache or write the case.
     *
     * @param caseData the stored ET1, with the citizen contest text already placed on the case
     * @param caseId the case id, used only in the failure log
     * @return the coverage view
     */
    public Et3CoverageView view(CaseData caseData, String caseId) {
        if (Et3CoverageCaseMapper.contestClaimText(caseData).isBlank()) {
            return Et3CoverageView.statusOnly(Et3CoverageView.EMPTY);
        }
        if (!Et3CoverageCaseMapper.hasEt1Claims(caseData)) {
            return Et3CoverageView.statusOnly(Et3CoverageView.UNAVAILABLE);
        }
        try {
            return Et3CoverageView.fromReport(client.check(Et3CoverageCaseMapper.toRequest(caseData)));
        } catch (Et3CoverageException ex) {
            log.warn("Coverage check failed for case {} ({})", caseId, ex.getClass().getSimpleName());
            return Et3CoverageView.statusOnly(Et3CoverageView.UNAVAILABLE);
        }
    }

    private Et3CoverageReport storedReport(String caseId, String respondentName) {
        Et3ProcessingAssessment assessment = latestAssessment(caseId, respondentName);
        return assessment == null ? null : assessment.getCoverage();
    }

    private Et3ProcessingAssessment latestAssessment(String caseId, String respondentName) {
        if (processingRuns == null || objectMapper == null) {
            return null;
        }
        long caseReference = caseReference(caseId);
        if (caseReference < 0) {
            return null;
        }
        for (Et3ProcessingRun run : processingRuns.history(caseReference)) {
            if (run.getDecisionJson() != null && !run.getDecisionJson().isBlank()) {
                continue;
            }
            Et3ProcessingAssessment assessment = readAssessment(run.getReportJson(), caseId);
            if (assessment != null && matchesRespondent(respondentName, assessment)) {
                return assessment;
            }
        }
        return null;
    }

    /**
     * A legacy coverage row has no respondent name and can be shown for the selected respondent.
     * A named assessment matches only that respondent.
     */
    private static boolean matchesRespondent(String respondentName, Et3ProcessingAssessment assessment) {
        String stored = assessment.getRespondentName();
        if (stored == null) {
            return true;
        }
        if (respondentName == null || respondentName.isBlank()) {
            return true;
        }
        return respondentName.equals(stored.trim());
    }

    private static boolean usable(Et3CoverageReport report) {
        return report != null && (report.isDegraded()
                || (report.getItems() != null && !report.getItems().isEmpty()));
    }

    private Et3ProcessingAssessment readAssessment(String reportJson, String caseId) {
        if (reportJson == null || reportJson.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(reportJson);
            if (node.has("suggestions") || node.has("respondentName")) {
                return objectMapper.treeToValue(node, Et3ProcessingAssessment.class);
            }
            Et3ProcessingAssessment assessment = new Et3ProcessingAssessment();
            assessment.setCoverage(objectMapper.treeToValue(node, Et3CoverageReport.class));
            return assessment;
        } catch (Exception ex) {
            log.warn("Stored ET3 processing run for case {} could not be read ({})",
                    caseId, ex.getClass().getSimpleName());
            return null;
        }
    }

    private static long caseReference(String caseId) {
        if (caseId == null) {
            return -1L;
        }
        try {
            return Long.parseLong(caseId.trim());
        } catch (NumberFormatException ex) {
            return -1L;
        }
    }

    /**
     * Uses a stored run when one exists, otherwise the answers that follow from the case.
     * In-time, identity, and hearing answers are always taken from the open case.
     */
    private Et3ProcessingAssessment currentAssessment(CaseData caseData, String caseId) {
        Et3ProcessingAssessment stored = latestAssessment(caseId, selectedRespondent(caseData));
        Et3ProcessingAssessment fromCase = assessmentFromCase(caseData);
        if (stored == null || stored.getSuggestions() == null) {
            return fromCase;
        }
        if (fromCase != null && fromCase.getSuggestions() != null) {
            refreshCaseDerivedAnswers(stored.getSuggestions(), fromCase.getSuggestions());
        }
        return stored;
    }

    private static Et3ProcessingAssessment assessmentFromCase(CaseData caseData) {
        RespondentSumType respondent = selectedRespondentValue(caseData);
        if (respondent == null) {
            return null;
        }
        return Et3ProcessingSuggestions.assess(caseData, respondent, null);
    }

    private static void refreshCaseDerivedAnswers(Et3VettingType stored, Et3VettingType current) {
        stored.setEt3IsThereAnEt3Response(current.getEt3IsThereAnEt3Response());
        stored.setEt3ResponseInTime(current.getEt3ResponseInTime());
        stored.setEt3DoWeHaveRespondentsName(current.getEt3DoWeHaveRespondentsName());
        stored.setEt3DoesRespondentsNameMatch(current.getEt3DoesRespondentsNameMatch());
        stored.setEt3DoWeHaveRespondentsAddress(current.getEt3DoWeHaveRespondentsAddress());
        stored.setEt3DoesRespondentsAddressMatch(current.getEt3DoesRespondentsAddressMatch());
        stored.setEt3IsCaseListedForHearing(current.getEt3IsCaseListedForHearing());
    }

    private static RespondentSumType selectedRespondentValue(CaseData caseData) {
        String respondentName = selectedRespondent(caseData);
        if (respondentName == null || caseData.getRespondentCollection() == null) {
            return null;
        }
        for (RespondentSumTypeItem item : caseData.getRespondentCollection()) {
            if (item == null || item.getValue() == null || item.getValue().getRespondentName() == null) {
                continue;
            }
            if (respondentName.equals(item.getValue().getRespondentName().trim())) {
                return item.getValue();
            }
        }
        return null;
    }

    private static String selectedRespondent(CaseData caseData) {
        if (caseData == null || caseData.getEt3ChooseRespondent() == null) {
            return null;
        }
        String label = caseData.getEt3ChooseRespondent().getSelectedLabel();
        if (label == null || label.isBlank()) {
            return null;
        }
        return label.trim();
    }

    private static Et3VettingType savedAnswers(CaseData caseData, String respondentName) {
        if (respondentName == null || caseData.getRespondentCollection() == null) {
            return null;
        }
        for (RespondentSumTypeItem item : caseData.getRespondentCollection()) {
            if (item == null || item.getValue() == null || item.getValue().getRespondentName() == null) {
                continue;
            }
            if (respondentName.equals(item.getValue().getRespondentName().trim())) {
                return item.getValue().getEt3Vetting();
            }
        }
        return null;
    }

    private static String digest(String value) throws NoSuchAlgorithmException {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash).substring(0, 32);
    }

    private Prepared prepare(CaseData caseData, String caseId, String userToken) {
        Et3Statement statement = statementExtractor.extract(caseData, userToken, caseId);
        if (Et3CoverageCaseMapper.contestClaimText(caseData).isBlank() && !statement.hasText()) {
            String message = statement.unreadable() ? UNREADABLE_EMPTY : EMPTY_ET3;
            return new Prepared(List.of(message), plainMarkdown(message));
        }
        if (!Et3CoverageCaseMapper.hasEt1Claims(caseData)) {
            return new Prepared(List.of(NO_ET1_CLAIMS), plainMarkdown(NO_ET1_CLAIMS));
        }
        try {
            Et3CoverageRequest request = Et3CoverageCaseMapper.toRequest(caseData);
            applyStatement(request, statement);
            Et3CoverageReport report = client.check(request);
            return new Prepared(warningsFor(report, statement), markdownFor(report, statement));
        } catch (Et3CoverageException ex) {
            log.warn("Coverage check failed for case {} ({})", caseId, ex.getClass().getSimpleName());
            return new Prepared(List.of(UNAVAILABLE), plainMarkdown(UNAVAILABLE));
        }
    }

    private static void applyStatement(Et3CoverageRequest request, Et3Statement statement) {
        request.setEt3StatementText(statement.text() == null ? "" : statement.text());
        request.setEt3StatementTruncated(statement.truncated());
        request.setEt3StatementPageCount(statement.pageCount());
        request.setEt3StatementUnreadable(statement.unreadable());
    }

    private static String plainMarkdown(String message) {
        return COVERAGE_MARKDOWN_MARK + "\r\n" + TABLE_STRING + "| " + message + "| |\r\n";
    }

    private static String markdownFor(Et3CoverageReport report, Et3Statement statement) {
        final Summary summary = report.getSummary() == null ? new Summary() : report.getSummary();
        StringBuilder markdown = new StringBuilder();
        markdown.append(COVERAGE_MARKDOWN_MARK).append("\r\n").append(TABLE_STRING);
        markdown.append("| ").append(ADVISORY).append("| |\r\n");
        String statementLine = statementLine(statement);
        if (!statementLine.isEmpty()) {
            markdown.append("| ").append(statementLine).append("| |\r\n");
        }
        if (report.isDegraded()) {
            markdown.append("| ").append(DEGRADED).append("| |\r\n");
        }
        List<Item> items = report.getItems() == null ? List.of() : report.getItems();
        markdown.append("|Addressed| ")
                .append(countWithNumbers(summary.getAddressed(), numbersFor(items, "addressed")))
                .append("|\r\n");
        markdown.append("|Partially addressed| ")
                .append(countWithNumbers(summary.getPartiallyAddressed(), numbersFor(items, "partially_addressed")))
                .append("|\r\n");
        markdown.append("|Missing| ")
                .append(countWithNumbers(summary.getMissing(), numbersFor(items, "missing")))
                .append("|\r\n");
        markdown.append("|Unclear| ")
                .append(countWithNumbers(summary.getUnclear(), numbersFor(items, "unclear")))
                .append("|\r\n");
        markdown.append("|Denied without explanation| ")
                .append(countWithNumbers(
                        summary.getDeniedWithoutExplanation(), numbersFor(items, "denied_without_explanation")))
                .append("|\r\n");
        markdown.append("\r\n| <h2>Claims</h2>| |\r\n").append(TABLE_STRING);
        if (items.isEmpty()) {
            markdown.append("|No claims were returned.| |\r\n");
            return markdown.toString();
        }
        int number = 1;
        for (Item item : items) {
            markdown.append('|').append(number).append(". ").append(cell(claimText(item))).append("| ")
                    .append(cell(resultText(item))).append("|\r\n");
            String excerpt = excerptLine(item, statement);
            if (!excerpt.isEmpty()) {
                markdown.append("| ").append(excerpt).append("| |\r\n");
            }
            String extraDetail = extraDetailLine(item);
            if (!extraDetail.isEmpty()) {
                markdown.append("| ").append(extraDetail).append("| |\r\n");
            }
            number++;
        }
        return markdown.toString();
    }

    /**
     * Count for one label, with the claim numbers that make it up. A zero count has no numbers.
     */
    private static String countWithNumbers(int summaryCount, List<Integer> numbers) {
        if (numbers.isEmpty()) {
            return Integer.toString(summaryCount);
        }
        StringBuilder shown = new StringBuilder();
        shown.append(numbers.size()).append(" (");
        for (int index = 0; index < numbers.size(); index++) {
            if (index > 0) {
                shown.append(", ");
            }
            shown.append(numbers.get(index));
        }
        return shown.append(')').toString();
    }

    private static List<Integer> numbersFor(List<Item> items, String label) {
        List<Integer> numbers = new ArrayList<>();
        for (int index = 0; index < items.size(); index++) {
            Item item = items.get(index);
            if (item != null && label.equals(item.getLabel())) {
                numbers.add(index + 1);
            }
        }
        return numbers;
    }

    /**
     * The words in the ET3 that the label rests on, so the caseworker can agree or disagree with it.
     */
    private static String excerptLine(Item item, Et3Statement statement) {
        String quote = item.getGrounding() == null ? "" : cleanText(item.getGrounding().getQuote());
        if (quote.isEmpty()) {
            return "missing".equals(item.getLabel()) ? NO_MATCHING_TEXT : "";
        }
        String shown = quote.length() > EXCERPT_LIMIT ? quote.substring(0, EXCERPT_LIMIT - 3) + "..." : quote;
        return "ET3 (" + sourceOf(quote, statement) + "): \"" + shown + "\"";
    }

    /**
     * The sentence the extra detail tag rests on. Empty when the tag is off or the checker did not say which.
     */
    private static String extraDetailLine(Item item) {
        String text = item.isExtraDetail() ? cleanText(item.getExtraDetailText()) : "";
        if (text.isEmpty()) {
            return "";
        }
        String shown = text.length() > EXCERPT_LIMIT ? text.substring(0, EXCERPT_LIMIT - 3) + "..." : text;
        return "Extra detail: \"" + shown + "\"";
    }

    private static String sourceOf(String quote, Et3Statement statement) {
        if (statement == null || !statement.hasText()) {
            return "text box";
        }
        return cleanText(statement.text()).contains(quote) ? "statement of case" : "text box";
    }

    private static String cleanText(String value) {
        return value == null ? "" : value.replace("|", "/").replaceAll("\\s+", " ").trim();
    }

    private static String claimText(Item item) {
        String text = item.getAllegationText() == null ? "" : item.getAllegationText();
        return text.replace("|", "/");
    }

    private static String resultText(Item item) {
        String extra = item.isExtraDetail() ? ". Extra detail was provided." : "";
        return labelText(item.getLabel()) + extra;
    }

    private static String cell(String value) {
        String text = value.replaceAll("\\s+", " ").trim();
        if (text.length() > WARNING_TEXT_LIMIT) {
            return text.substring(0, WARNING_TEXT_LIMIT - 3) + "...";
        }
        return text;
    }

    private record Prepared(List<String> warnings, String markdown) {
    }

    private static String statementLine(Et3Statement statement) {
        if (statement == null) {
            return "";
        }
        if (statement.unreadable()) {
            return UNREADABLE;
        }
        if (!statement.hasText()) {
            return "";
        }
        String pages = statement.pageCount() + (statement.pageCount() == 1 ? " page" : " pages");
        if (statement.truncated()) {
            return "The opening of the statement of case was sent (" + pages + ").";
        }
        return "The statement of case was sent (" + pages + ").";
    }

    private static List<String> warningsFor(Et3CoverageReport report, Et3Statement statement) {
        List<String> warnings = new ArrayList<>();
        warnings.add("Advisory coverage check. It does not decide merits or write to the case.");
        String statementLine = statementLine(statement);
        if (!statementLine.isEmpty()) {
            warnings.add(statementLine);
        }
        if (report.isDegraded()) {
            warnings.add(DEGRADED);
        }
        Summary summary = report.getSummary() == null ? new Summary() : report.getSummary();
        warnings.add(summaryLine(summary));
        List<Item> items = report.getItems() == null ? List.of() : report.getItems();
        for (Item item : items) {
            warnings.add(itemLine(item));
        }
        return warnings;
    }

    private static String summaryLine(Summary summary) {
        return "Addressed "
                + summary.getAddressed()
                + ". Partially addressed "
                + summary.getPartiallyAddressed()
                + ". Missing "
                + summary.getMissing()
                + ". Unclear "
                + summary.getUnclear()
                + ". Denied without explanation "
                + summary.getDeniedWithoutExplanation()
                + ".";
    }

    private static String itemLine(Item item) {
        String text = item.getAllegationText() == null ? "" : item.getAllegationText().replaceAll("\\s+", " ").trim();
        if (text.length() > WARNING_TEXT_LIMIT) {
            text = text.substring(0, WARNING_TEXT_LIMIT - 3) + "...";
        }
        if (!text.isEmpty() && !text.endsWith(".") && !text.endsWith("!") && !text.endsWith("?")) {
            text = text + ".";
        }
        String label = labelText(item.getLabel());
        if (text.isEmpty()) {
            return label + ".";
        }
        String extra = item.isExtraDetail() ? " Extra detail was provided." : "";
        return label + ": " + text + extra;
    }

    private static String labelText(String label) {
        if (label == null) {
            return "Unclear";
        }
        return switch (label) {
            case "addressed" -> "Addressed";
            case "partially_addressed" -> "Partially addressed";
            case "missing" -> "Missing";
            case "denied_without_explanation" -> "Denied without explanation";
            case "unclear" -> "Unclear";
            default -> label;
        };
    }
}
