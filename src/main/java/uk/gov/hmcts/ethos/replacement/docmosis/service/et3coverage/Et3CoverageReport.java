package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import lombok.Data;
import java.util.ArrayList;
import java.util.List;

/**
 * The parts of a coverage report this callback shows to a caseworker.
 */
@Data
public class Et3CoverageReport {
    private boolean degraded;
    private Summary summary = new Summary();
    private List<Item> items = new ArrayList<>();

    /**
     * Counts for each coverage label.
     */
    @Data
    public static class Summary {
        private int addressed;
        private int partiallyAddressed;
        private int missing;
        private int unclear;
        private int deniedWithoutExplanation;
    }

    /**
     * One suggested label for one allegation.
     */
    @Data
    public static class Item {
        private String allegationText;
        private String label;
        private boolean extraDetail;
    }
}
