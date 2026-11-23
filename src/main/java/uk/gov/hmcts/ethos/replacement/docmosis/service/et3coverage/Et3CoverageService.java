package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageReport.Item;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageReport.Summary;
import java.util.ArrayList;
import java.util.List;

/**
 * Asks the checker for coverage labels and turns them into caseworker warnings. Case text is not written back.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class Et3CoverageService {

    private static final int WARNING_TEXT_LIMIT = 120;
    private static final String UNAVAILABLE = "The coverage check could not be completed. Review the ET3 yourself.";
    private static final String EMPTY_ET3 = "The ET3 response text is empty, so the coverage check was not run.";

    private final Et3CoverageClient client;

    /**
     * Runs a coverage check for the open case.
     *
     * @param caseData the case open in ExUI
     * @param caseId the case id, used only in the failure log
     * @return warnings for the caseworker
     */
    public List<String> check(CaseData caseData, String caseId) {
        if (Et3CoverageCaseMapper.contestClaimText(caseData).isBlank()) {
            return List.of(EMPTY_ET3);
        }
        try {
            return warningsFor(client.check(Et3CoverageCaseMapper.toRequest(caseData)));
        } catch (Et3CoverageException ex) {
            log.warn("Coverage check failed for case {} ({})", caseId, ex.getClass().getSimpleName());
            return List.of(UNAVAILABLE);
        }
    }

    private static List<String> warningsFor(Et3CoverageReport report) {
        List<String> warnings = new ArrayList<>();
        warnings.add("Advisory coverage check. It does not decide merits or write to the case.");
        if (report.isDegraded()) {
            warnings.add("The model did not return a usable label. Review the ET3 yourself.");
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
                + ", partially addressed "
                + summary.getPartiallyAddressed()
                + ", missing "
                + summary.getMissing()
                + ", unclear "
                + summary.getUnclear()
                + ", denied without explanation "
                + summary.getDeniedWithoutExplanation()
                + ".";
    }

    private static String itemLine(Item item) {
        String text = item.getAllegationText() == null ? "" : item.getAllegationText().replaceAll("\\s+", " ").trim();
        if (text.length() > WARNING_TEXT_LIMIT) {
            text = text.substring(0, WARNING_TEXT_LIMIT - 3) + "...";
        }
        String extra = item.isExtraDetail() ? " Extra detail provided." : "";
        return text + ": " + labelText(item.getLabel()) + "." + extra;
    }

    private static String labelText(String label) {
        if (label == null) {
            return "unclear";
        }
        return switch (label) {
            case "partially_addressed" -> "partially addressed";
            case "denied_without_explanation" -> "denied without explanation";
            default -> label;
        };
    }
}
