package uk.gov.hmcts.ethos.replacement.apitest;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.http.Header;
import lombok.extern.slf4j.Slf4j;
import org.apache.http.HttpStatus;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicValueType;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.HearingDetailTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.HearingDetailType;
import uk.gov.hmcts.ethos.utils.CCDRequestBuilder;
import uk.gov.hmcts.ethos.utils.CaseDataBuilder;


import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.HEARING_STATUS_HEARD;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.HEARING_STATUS_LISTED;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.HEARING_TYPE_FINAL_HEARING;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;

@Slf4j
class HearingDetailsControllerFunctionalTest extends BaseFunctionalTest {
    private static final String INITIALISE_HEARINGS_URL = "/hearingdetails/initialiseHearings";
    private static final String HANDLE_LISTING_SELECTED_URL = "/hearingdetails/handleListingSelected";
    private static final String MID_EVENT_VALIDATION_URL = "/hearingdetails/hearingMidEventValidation";
    private static final String ABOUT_TO_SUBMIT_URL = "/hearingdetails/aboutToSubmit";

    private static final String LISTED_DATE = "2024-01-15T10:00:00.000";
    private static final String START_TIME = "2024-01-15T09:00:00.000";
    private static final String FINISH_TIME = "2024-01-15T12:00:00.000";
    private static final String HEARING_NOTES = "Hearing notes";

    @Test
    void initialiseHearingsSuccessResponse() {
        String hearingId = UUID.randomUUID().toString();
        CCDRequest ccdRequest = createCcdRequest(hearingId, START_TIME, FINISH_TIME);

        RestAssured.given()
            .spec(spec)
            .contentType(ContentType.JSON)
            .header(new Header(AUTHORIZATION, userToken))
            .body(ccdRequest)
            .post(INITIALISE_HEARINGS_URL)
            .then()
            .statusCode(HttpStatus.SC_OK)
            .log()
            .all(true)
            .body("data.hearingDetailsHearing.list_items", hasSize(1))
            .body("data.hearingDetailsHearing.list_items[0].code", equalTo(hearingId));
    }

    @Test
    void handleListingSelectedSuccessResponse() {
        String hearingId = UUID.randomUUID().toString();
        CCDRequest ccdRequest = createCcdRequest(hearingId, START_TIME, FINISH_TIME);
        ccdRequest.getCaseDetails().getCaseData().setHearingDetailsCollection(null);

        RestAssured.given()
            .spec(spec)
            .contentType(ContentType.JSON)
            .header(new Header(AUTHORIZATION, userToken))
            .body(ccdRequest)
            .post(HANDLE_LISTING_SELECTED_URL)
            .then()
            .statusCode(HttpStatus.SC_OK)
            .log()
            .all(true)
            .body("data.hearingDetailsCollection", hasSize(1))
            .body("data.hearingDetailsCollection[0].value.hearingDetailsDate", equalTo(LISTED_DATE));
    }

    @Test
    void hearingMidEventValidationSuccessResponse() {
        String hearingId = UUID.randomUUID().toString();
        CCDRequest ccdRequest = createCcdRequest(hearingId, START_TIME, FINISH_TIME);

        RestAssured.given()
            .spec(spec)
            .contentType(ContentType.JSON)
            .header(new Header(AUTHORIZATION, userToken))
            .body(ccdRequest)
            .post(MID_EVENT_VALIDATION_URL)
            .then()
            .statusCode(HttpStatus.SC_OK)
            .log()
            .all(true)
            .body("errors",  nullValue());
    }

    @Test
    void hearingMidEventValidationReturnsErrorWhenFinishBeforeStart() {
        String hearingId = UUID.randomUUID().toString();
        CCDRequest ccdRequest = createCcdRequest(hearingId, FINISH_TIME, START_TIME);

        RestAssured.given()
            .spec(spec)
            .contentType(ContentType.JSON)
            .header(new Header(AUTHORIZATION, userToken))
            .body(ccdRequest)
            .post(MID_EVENT_VALIDATION_URL)
            .then()
            .statusCode(HttpStatus.SC_OK)
            .log()
            .all(true)
            .body("errors", hasSize(1));
    }

    @Test
    void aboutToSubmitSuccessResponse() {
        String hearingId = UUID.randomUUID().toString();
        CCDRequest ccdRequest = createCcdRequest(hearingId, START_TIME, FINISH_TIME);

        RestAssured.given()
            .spec(spec)
            .contentType(ContentType.JSON)
            .header(new Header(AUTHORIZATION, userToken))
            .body(ccdRequest)
            .post(ABOUT_TO_SUBMIT_URL)
            .then()
            .statusCode(HttpStatus.SC_OK)
            .log()
            .all(true)
            .body("data.hearingCollection[0].value.hearingDateCollection[0].value.Hearing_status",
                equalTo(HEARING_STATUS_HEARD))
            .body("data.hearingCollection[0].value.hearingDateCollection[0].value.HearingNotes2",
                equalTo(HEARING_NOTES));
    }

    private CCDRequest createCcdRequest(String hearingId, String timingStart, String timingFinish) {
        CaseData caseData = CaseDataBuilder.builder()
            .withEthosCaseReference("6000001/2023")
            .withHearing("1", HEARING_TYPE_FINAL_HEARING, "Judge", "Leeds",
                List.of("In person"), "1", "Days", "Sit Alone")
            .withHearingSession(0, LISTED_DATE, HEARING_STATUS_LISTED, false)
            .build();

        caseData.getHearingCollection().getFirst().setId(hearingId);

        DynamicValueType selectedHearing = DynamicValueType.create(hearingId, "Hearing 1, 15 January 2024 10:00");
        DynamicFixedListType hearingList = DynamicFixedListType.of(selectedHearing);
        hearingList.setListItems(List.of(selectedHearing));
        caseData.setHearingDetailsHearing(hearingList);

        HearingDetailType hearingDetailType = new HearingDetailType();
        hearingDetailType.setHearingDetailsDate(LISTED_DATE);
        hearingDetailType.setHearingDetailsStatus(HEARING_STATUS_HEARD);
        hearingDetailType.setHearingDetailsCaseDisposed(NO);
        hearingDetailType.setHearingDetailsPartHeard(NO);
        hearingDetailType.setHearingDetailsReservedJudgment(NO);
        hearingDetailType.setHearingDetailsTimingStart(timingStart);
        hearingDetailType.setHearingDetailsTimingFinish(timingFinish);
        hearingDetailType.setHearingDetailsTimingDuration("180");
        hearingDetailType.setHearingDetailsHearingNotes2(HEARING_NOTES);

        HearingDetailTypeItem hearingDetailTypeItem = new HearingDetailTypeItem();
        hearingDetailTypeItem.setId(UUID.randomUUID().toString());
        hearingDetailTypeItem.setValue(hearingDetailType);
        caseData.setHearingDetailsCollection(List.of(hearingDetailTypeItem));

        return CCDRequestBuilder.builder()
            .withCaseData(caseData)
            .withCaseTypeId(ENGLANDWALES_CASE_TYPE_ID)
            .withCaseId("1694206942069420")
            .build();
    }
}