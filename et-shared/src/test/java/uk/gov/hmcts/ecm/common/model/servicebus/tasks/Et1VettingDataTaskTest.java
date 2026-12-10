package uk.gov.hmcts.ecm.common.model.servicebus.tasks;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ecm.common.model.servicebus.UpdateCaseMsg;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.DataModelFactory;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.Et1VettingDataModel;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;

import static org.assertj.core.api.Assertions.assertThat;

class Et1VettingDataTaskTest {

    private static final String CASE_REF = "6000001/2026";
    private static final String MULTIPLE_CASE_ID = "1700000000000001";

    @Test
    void factoryReturnsEt1VettingDataTask() {
        Et1VettingDataModel model = Et1VettingDataModel.builder()
                .multipleCaseId(MULTIPLE_CASE_ID)
                .build();
        DataTaskParent task = DataModelFactory.getDataModelType(model);
        assertThat(task).isInstanceOf(Et1VettingDataTask.class);
    }

    @Test
    void jsonRoundTripPreservesMultipleCaseId() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        Et1VettingDataModel model = Et1VettingDataModel.builder()
                .multipleCaseId(MULTIPLE_CASE_ID)
                .build();
        UpdateCaseMsg msg = UpdateCaseMsg.builder()
                .ethosCaseReference(CASE_REF)
                .dataModelParent(model)
                .build();

        String json = mapper.writeValueAsString(msg);
        UpdateCaseMsg deserialized = mapper.readValue(json, UpdateCaseMsg.class);

        assertThat(deserialized.getDataModelParent()).isInstanceOf(Et1VettingDataModel.class);
        Et1VettingDataModel deserializedModel = (Et1VettingDataModel) deserialized.getDataModelParent();
        assertThat(deserializedModel.getMultipleCaseId()).isEqualTo(MULTIPLE_CASE_ID);
    }

    @Test
    void runIsNoOpLeavingCaseDataUnchanged() {
        CaseData caseData = new CaseData();
        caseData.setEthosCaseReference(CASE_REF);
        SubmitEvent submitEvent = new SubmitEvent();
        submitEvent.setCaseData(caseData);

        Et1VettingDataTask task = new Et1VettingDataTask(
                Et1VettingDataModel.builder().multipleCaseId(MULTIPLE_CASE_ID).build());
        task.run(submitEvent);

        assertThat(submitEvent.getCaseData().getEthosCaseReference()).isEqualTo(CASE_REF);
        assertThat(submitEvent.getCaseData().getEt1VettingCompletedBy()).isNull();
    }
}
