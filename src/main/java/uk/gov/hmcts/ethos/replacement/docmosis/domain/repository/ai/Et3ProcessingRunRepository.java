package uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai;

import org.springframework.data.jpa.repository.JpaRepository;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.Et3ProcessingRun;

import java.util.Optional;

public interface Et3ProcessingRunRepository extends JpaRepository<Et3ProcessingRun, String> {

    Optional<Et3ProcessingRun> findFirstByCaseReferenceOrderByRecordedAtDesc(long caseReference);

    long countByCaseReference(long caseReference);
}
