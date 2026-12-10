package uk.gov.hmcts.ecm.common.model.servicebus.tasks;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.DataModelParent;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;

@EqualsAndHashCode(callSuper = true)
@Data
@NoArgsConstructor
@SuperBuilder
@JsonIgnoreProperties(ignoreUnknown = true)
public class Et1VettingDataTask extends DataTaskParent {

    public Et1VettingDataTask(DataModelParent dataModelParent) {
        super(dataModelParent);
    }

    /**
     * No-op: ET1 vetting fields are loaded from the multiple shell and applied by
     * {@code SingleUpdateService} in the service layer, not via the runTask pattern.
     */
    @Override
    public void run(SubmitEvent submitEvent) {
        // intentionally empty
    }
}
