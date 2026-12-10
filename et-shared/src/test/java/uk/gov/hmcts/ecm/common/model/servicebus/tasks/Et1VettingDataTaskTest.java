package uk.gov.hmcts.ecm.common.model.servicebus.tasks;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ecm.common.model.servicebus.UpdateCaseMsg;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.DataModelFactory;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.Et1VettingDataModel;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicValueType;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.et.common.model.ccd.items.JurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.VettingJurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.JurCodesType;
import uk.gov.hmcts.et.common.model.ccd.types.VettingJurisdictionCodesType;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

class Et1VettingDataTaskTest {

    private static final String CASE_REF = "6000001/2026";

    @Test
    void factoryReturnsEt1VettingDataTask() {
        Et1VettingDataModel model = Et1VettingDataModel.builder().et1VettingCompletedBy("Case Worker").build();
        DataTaskParent task = DataModelFactory.getDataModelType(model);
        assertThat(task).isInstanceOf(Et1VettingDataTask.class);
    }

    @Test
    void jsonRoundTripPreservesEt1VettingDataModel() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        Et1VettingDataModel model = Et1VettingDataModel.builder()
                .et1VettingCompletedBy("Case Worker")
                .et1VettingEra(YES)
                .build();
        UpdateCaseMsg msg = UpdateCaseMsg.builder()
                .ethosCaseReference(CASE_REF)
                .dataModelParent(model)
                .build();

        String json = mapper.writeValueAsString(msg);
        UpdateCaseMsg deserialized = mapper.readValue(json, UpdateCaseMsg.class);

        assertThat(deserialized.getDataModelParent()).isInstanceOf(Et1VettingDataModel.class);
        Et1VettingDataModel deserializedModel = (Et1VettingDataModel) deserialized.getDataModelParent();
        assertThat(deserializedModel.getEt1VettingCompletedBy()).isEqualTo("Case Worker");
        assertThat(deserializedModel.getEt1VettingEra()).isEqualTo(YES);
    }

    @Test
    void runAppliesVettingFieldsMergesJurCodesIdempotentlyAndSetsEraYes() {
        SubmitEvent submitEvent = buildSubmitEvent(CASE_REF, List.of("ADT"));
        Et1VettingDataModel model = buildFullModel(YES);

        Et1VettingDataTask task = new Et1VettingDataTask(model);
        task.run(submitEvent);
        // Re-running should not duplicate jurisdiction codes
        task.run(submitEvent);

        CaseData caseData = submitEvent.getCaseData();
        assertThat(caseData.getEt1VettingCompletedBy()).isEqualTo("Case Worker");
        assertThat(caseData.getEt1DateCompleted()).isEqualTo("08 December 2026");
        assertThat(caseData.getTrackType()).isEqualTo("Open");
        assertThat(caseData.getSuggestedHearingVenues().getValue().getCode()).isEqualTo("Manchester");
        assertThat(caseData.getAdditionalCaseInfoType().getEra()).isEqualTo(YES);
        assertThat(caseData.getJurCodesCollection()).hasSize(2);
        assertThat(caseData.getJurCodesCollection().stream()
                .map(item -> item.getValue().getJuridictionCodesList())
                .toList()).containsExactlyInAnyOrder("ADT", "DAG");
    }

    @Test
    void runInitializesNullJurCodesCollectionAndSetsEraNo() {
        SubmitEvent submitEvent = buildSubmitEvent(CASE_REF, List.of());
        Et1VettingDataModel model = buildFullModel(NO);

        Et1VettingDataTask task = new Et1VettingDataTask(model);
        task.run(submitEvent);

        CaseData caseData = submitEvent.getCaseData();
        assertThat(caseData.getAdditionalCaseInfoType().getEra()).isEqualTo(NO);
        assertThat(caseData.getJurCodesCollection()).hasSize(2);
    }

    @Test
    void runSetsEraNoWhenNotApplicableAndLeavesEraNullWhenUnset() {
        SubmitEvent notApplicableEvent = buildSubmitEvent(CASE_REF, List.of());
        new Et1VettingDataTask(buildFullModel("Not applicable")).run(notApplicableEvent);
        assertThat(notApplicableEvent.getCaseData().getAdditionalCaseInfoType().getEra()).isEqualTo(NO);

        SubmitEvent nullEraEvent = buildSubmitEvent(CASE_REF, List.of());
        new Et1VettingDataTask(buildFullModel(null)).run(nullEraEvent);
        assertThat(nullEraEvent.getCaseData().getAdditionalCaseInfoType().getEra()).isNull();
    }

    private SubmitEvent buildSubmitEvent(String ethosRef, List<String> existingCodes) {
        CaseData caseData = new CaseData();
        caseData.setEthosCaseReference(ethosRef);
        if (!existingCodes.isEmpty()) {
            List<JurCodesTypeItem> items = new ArrayList<>();
            for (String code : existingCodes) {
                JurCodesType jurType = new JurCodesType();
                jurType.setJuridictionCodesList(code);
                JurCodesTypeItem item = new JurCodesTypeItem();
                item.setId("existing-" + code);
                item.setValue(jurType);
                items.add(item);
            }
            caseData.setJurCodesCollection(items);
        }
        SubmitEvent event = new SubmitEvent();
        event.setCaseData(caseData);
        return event;
    }

    private Et1VettingDataModel buildFullModel(String eraAnswer) {
        DynamicFixedListType venue = DynamicFixedListType.of(DynamicValueType.create("Manchester", "Manchester"));
        return Et1VettingDataModel.builder()
                .et1VettingCompletedBy("Case Worker")
                .et1DateCompleted("08 December 2026")
                .trackType("Open")
                .et1HearingVenues(venue)
                .et1VettingEra(eraAnswer)
                .et1VettingCanServeClaimYesOrNo(YES)
                .vettingJurisdictionCodeCollection(List.of(
                        vettingJurItem("ADT"),
                        vettingJurItem("DAG")))
                .build();
    }

    private VettingJurCodesTypeItem vettingJurItem(String code) {
        VettingJurisdictionCodesType value = new VettingJurisdictionCodesType();
        value.setEt1VettingJurCodeList(code);
        VettingJurCodesTypeItem item = new VettingJurCodesTypeItem();
        item.setValue(value);
        return item;
    }
}
