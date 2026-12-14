package uk.gov.hmcts.ethos.replacement.docmosis.domain.ai;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiJobQueueId implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long caseReference;
    private AiJobType jobType;
}
