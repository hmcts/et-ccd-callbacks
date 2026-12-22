package uk.gov.hmcts.ethos.replacement.docmosis.domain.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * One advisory ET3 processing run. A later run is a new row. The caseworker decision stays empty
 * until the vetting event records it.
 */
@Entity
@Table(name = "ai_et3_processing_run")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Et3ProcessingRun {

    @Id
    @Column(name = "run_id")
    private String runId;

    @Column(name = "case_reference", nullable = false)
    private Long caseReference;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    @Column(name = "prompt_version", nullable = false)
    private String promptVersion;

    @Column(name = "provider", nullable = false)
    private String provider;

    @Column(name = "model")
    private String model;

    @Column(name = "report_json", nullable = false, columnDefinition = "TEXT")
    private String reportJson;

    @Column(name = "decision_json", columnDefinition = "TEXT")
    private String decisionJson;

    public static Et3ProcessingRun create(String runId, long caseReference, Instant recordedAt,
                                          String promptVersion, String provider, String model,
                                          String reportJson) {
        return new Et3ProcessingRun(runId, caseReference, recordedAt, promptVersion, provider, model,
                reportJson, null);
    }

    /**
     * A caseworker's saved answers for one advisory run. The same id does not add a second row.
     *
     * @param runId stable id for these answers
     * @param caseReference numeric CCD case reference
     * @param recordedAt when the caseworker saved
     * @param promptVersion prompt version of the assessment they reviewed
     * @param reportJson the assessment they were shown
     * @param decisionJson their saved processing answers
     * @return the run
     */
    public static Et3ProcessingRun decided(String runId, long caseReference, Instant recordedAt,
                                           String promptVersion, String reportJson, String decisionJson) {
        return new Et3ProcessingRun(runId, caseReference, recordedAt, promptVersion, "caseworker", null,
                reportJson, decisionJson);
    }
}
