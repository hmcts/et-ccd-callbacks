package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.Et3ProcessingRun;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.Et3ProcessingRunRepository;

import java.util.List;
import java.util.Optional;

/**
 * Append-only history of ET3 processing runs. A repeated run id does not add a second row.
 */
@Service
@RequiredArgsConstructor
public class Et3ProcessingRunStore {

    private final Et3ProcessingRunRepository repository;

    /**
     * Stores a run unless that id is already present.
     *
     * @param run the completed coverage stage
     * @return true when a new row was stored
     */
    public boolean append(Et3ProcessingRun run) {
        if (repository.existsById(run.getRunId())) {
            return false;
        }
        repository.save(run);
        return true;
    }

    /**
     * The newest run for a case, when one has been recorded.
     *
     * @param caseReference numeric CCD case reference
     * @return the latest run
     */
    public Optional<Et3ProcessingRun> latest(long caseReference) {
        return repository.findFirstByCaseReferenceOrderByRecordedAtDesc(caseReference);
    }

    /**
     * Runs for a case, newest first.
     *
     * @param caseReference numeric CCD case reference
     * @return the stored runs
     */
    public List<Et3ProcessingRun> history(long caseReference) {
        return repository.findByCaseReferenceOrderByRecordedAtDesc(caseReference);
    }
}
