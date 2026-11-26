package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageReport.Item;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageReport.Summary;

import java.util.ArrayList;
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
    private static final String UNAVAILABLE = "The coverage check could not be completed. Review the ET3 yourself.";
    private static final String EMPTY_ET3 = "The ET3 response text is empty, so the coverage check was not run.";
    private static final String ADVISORY = "Advisory only. It does not decide the case.";
    private static final String DEGRADED = "The model did not return a usable label. Review the ET3 yourself.";

    private final Et3CoverageClient client;
    private final Map<String, List<String>> warningsSeen = new ConcurrentHashMap<>();

    /**
     * Removes the coverage table from the display field so a saved case does not keep it.
     *
     * @param caseData the case being saved
     */
    public static void clearCoverageMarkdown(CaseData caseData) {
        if (caseData == null || caseData.getEt3Date() == null) {
            return;
        }
        String shown = caseData.getEt3Date();
        if (shown.startsWith(COVERAGE_MARKDOWN_MARK)) {
            caseData.setEt3Date(null);
            return;
        }
        int mark = shown.indexOf("\r\n\r\n" + COVERAGE_MARKDOWN_MARK);
        if (mark >= 0) {
            caseData.setEt3Date(shown.substring(0, mark));
        }
    }

    /**
     * Runs a coverage check for the open case.
     *
     * @param caseData the case open in ExUI
     * @param caseId the case id, used only in the failure log
     * @return warnings for the caseworker
     */
    public List<String> check(CaseData caseData, String caseId) {
        if (caseId != null) {
            List<String> seen = warningsSeen.remove(caseId);
            if (seen != null) {
                return seen;
            }
        }
        return prepare(caseData, caseId).warnings();
    }

    /**
     * Markdown table for the ET3 Processing dates page. ExUI renders a Label, not the warning list.
     *
     * @param caseData the case open in ExUI
     * @param caseId the case id, used only in the failure log
     * @return markdown for the coverage table
     */
    public String markdown(CaseData caseData, String caseId) {
        Prepared prepared = prepare(caseData, caseId);
        if (caseId != null) {
            warningsSeen.put(caseId, prepared.warnings());
        }
        return prepared.markdown();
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
        try {
            return Et3CoverageView.fromReport(client.check(Et3CoverageCaseMapper.toRequest(caseData)));
        } catch (Et3CoverageException ex) {
            log.warn("Coverage check failed for case {} ({})", caseId, ex.getClass().getSimpleName());
            return Et3CoverageView.statusOnly(Et3CoverageView.UNAVAILABLE);
        }
    }

    private Prepared prepare(CaseData caseData, String caseId) {
        if (Et3CoverageCaseMapper.contestClaimText(caseData).isBlank()) {
            return new Prepared(List.of(EMPTY_ET3), plainMarkdown(EMPTY_ET3));
        }
        try {
            Et3CoverageReport report = client.check(Et3CoverageCaseMapper.toRequest(caseData));
            return new Prepared(warningsFor(report), markdownFor(report));
        } catch (Et3CoverageException ex) {
            log.warn("Coverage check failed for case {} ({})", caseId, ex.getClass().getSimpleName());
            return new Prepared(List.of(UNAVAILABLE), plainMarkdown(UNAVAILABLE));
        }
    }

    private static String plainMarkdown(String message) {
        return COVERAGE_MARKDOWN_MARK + "\r\n" + TABLE_STRING + "| " + message + "| |\r\n";
    }

    private static String markdownFor(Et3CoverageReport report) {
        final Summary summary = report.getSummary() == null ? new Summary() : report.getSummary();
        StringBuilder markdown = new StringBuilder();
        markdown.append(COVERAGE_MARKDOWN_MARK).append("\r\n").append(TABLE_STRING);
        markdown.append("| ").append(ADVISORY).append("| |\r\n");
        if (report.isDegraded()) {
            markdown.append("| ").append(DEGRADED).append("| |\r\n");
        }
        markdown.append("|Addressed| ").append(summary.getAddressed()).append("|\r\n");
        markdown.append("|Partially addressed| ").append(summary.getPartiallyAddressed()).append("|\r\n");
        markdown.append("|Missing| ").append(summary.getMissing()).append("|\r\n");
        markdown.append("|Unclear| ").append(summary.getUnclear()).append("|\r\n");
        markdown.append("|Denied without explanation| ")
                .append(summary.getDeniedWithoutExplanation())
                .append("|\r\n");
        markdown.append("\r\n| <h2>Claims</h2>| |\r\n").append(TABLE_STRING);
        List<Item> items = report.getItems() == null ? List.of() : report.getItems();
        if (items.isEmpty()) {
            markdown.append("|No claims were returned.| |\r\n");
            return markdown.toString();
        }
        for (Item item : items) {
            markdown.append('|').append(cell(claimText(item))).append("| ")
                    .append(cell(resultText(item))).append("|\r\n");
        }
        return markdown.toString();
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

    private static List<String> warningsFor(Et3CoverageReport report) {
        List<String> warnings = new ArrayList<>();
        warnings.add("Advisory coverage check. It does not decide merits or write to the case.");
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
