package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import lombok.Data;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageReport.Item;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageReport.Summary;

import java.util.ArrayList;
import java.util.List;

/**
 * Read-only coverage result. Nothing in this object is written back to the case.
 */
@Data
public class Et3CoverageView {
    public static final String SHOWN = "shown";
    public static final String EMPTY = "empty";
    public static final String UNAVAILABLE = "unavailable";
    public static final String DISABLED = "disabled";

    private String status;
    private boolean degraded;
    private Summary summary = new Summary();
    private List<Item> items = new ArrayList<>();

    /**
     * A result that has no claims to show.
     *
     * @param status one of the status constants on this class
     * @return the view
     */
    public static Et3CoverageView statusOnly(String status) {
        Et3CoverageView view = new Et3CoverageView();
        view.setStatus(status);
        return view;
    }

    /**
     * A result taken from a checker report.
     *
     * @param report the checker report
     * @return labels for the citizen page, or unavailable when the report is missing
     */
    public static Et3CoverageView fromReport(Et3CoverageReport report) {
        Et3CoverageView view = new Et3CoverageView();
        if (report == null) {
            view.setStatus(UNAVAILABLE);
            return view;
        }
        view.setStatus(SHOWN);
        view.setDegraded(report.isDegraded());
        if (report.getSummary() != null) {
            view.setSummary(report.getSummary());
        }
        if (report.getItems() != null) {
            view.setItems(report.getItems());
        }
        return view;
    }
}
