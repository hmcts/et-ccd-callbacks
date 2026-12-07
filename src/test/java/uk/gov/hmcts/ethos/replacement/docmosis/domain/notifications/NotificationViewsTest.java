package uk.gov.hmcts.ethos.replacement.docmosis.domain.notifications;

import org.junit.jupiter.api.Test;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.GenericTseApplicationType;
import uk.gov.hmcts.et.common.model.ccd.items.GenericTseApplicationTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.GenericTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.PseResponseTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.TseRespondTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.PseResponseType;
import uk.gov.hmcts.et.common.model.ccd.types.RespondNotificationType;
import uk.gov.hmcts.et.common.model.ccd.types.SendNotificationType;
import uk.gov.hmcts.et.common.model.ccd.types.SendNotificationTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.TseRespondType;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.GROUP_CLAIMS;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NOT_STARTED_YET;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NOT_VIEWED_YET;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SUBMITTED;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.VIEWED;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ethos.replacement.docmosis.domain.notifications.NotificationViews.CONSIDERING_CLAIMS_TOGETHER;
import static uk.gov.hmcts.ethos.replacement.docmosis.domain.notifications.NotificationViews.RESPONSE_OPTIONAL;

class NotificationViewsTest {

    @Test
    void collectsIdsOfEveryViewedItem() {
        CaseData caseData = caseData(VIEWED, VIEWED, VIEWED, YES);
        caseData.getSendNotificationCollection().add(notification("unviewed", NOT_VIEWED_YET, List.of()));

        assertThat(NotificationViews.viewedItemIds(caseData))
            .containsExactlyInAnyOrder("notification", "tribunalResponse", "partyResponse", "tseResponse");
    }

    @Test
    void collectsNothingFromCaseWithoutNotificationsOrApplications() {
        assertThat(NotificationViews.viewedItemIds(new CaseData())).isEmpty();
    }

    @Test
    void appliesRecordedViewsToUnviewedItems() {
        CaseData caseData = caseData(NOT_VIEWED_YET, NOT_VIEWED_YET, null, null);

        NotificationViews.apply(caseData,
            Set.of("notification", "tribunalResponse", "partyResponse", "tseResponse"));

        SendNotificationType notification = caseData.getSendNotificationCollection().getFirst().getValue();
        assertThat(notification.getNotificationState()).isEqualTo(VIEWED);
        assertThat(notification.getRespondNotificationTypeCollection().getFirst().getValue().getState())
            .isEqualTo(VIEWED);
        assertThat(notification.getRespondCollection().getFirst().getValue().getResponseState()).isEqualTo(VIEWED);
        assertThat(tseResponse(caseData).getViewedByClaimant()).isEqualTo(YES);
    }

    @Test
    void leavesItemsWithoutRecordedViewsUnchanged() {
        CaseData caseData = caseData(NOT_VIEWED_YET, NOT_VIEWED_YET, null, null);

        NotificationViews.apply(caseData, Set.of("somethingElse"));

        SendNotificationType notification = caseData.getSendNotificationCollection().getFirst().getValue();
        assertThat(notification.getNotificationState()).isEqualTo(NOT_VIEWED_YET);
        assertThat(notification.getRespondNotificationTypeCollection().getFirst().getValue().getState())
            .isEqualTo(NOT_VIEWED_YET);
        assertThat(notification.getRespondCollection().getFirst().getValue().getResponseState()).isNull();
        assertThat(tseResponse(caseData).getViewedByClaimant()).isNull();
    }

    @Test
    void tribunalResponseAddedAfterViewingKeepsNotificationUnviewed() {
        CaseData caseData = caseData(NOT_VIEWED_YET, VIEWED, null, null);
        SendNotificationType notification = caseData.getSendNotificationCollection().getFirst().getValue();
        notification.getRespondNotificationTypeCollection().add(tribunalResponse("newResponse", NOT_VIEWED_YET));

        NotificationViews.apply(caseData, Set.of("notification", "tribunalResponse"));

        assertThat(notification.getNotificationState()).isEqualTo(NOT_VIEWED_YET);
        assertThat(notification.getRespondNotificationTypeCollection().get(1).getValue().getState())
            .isEqualTo(NOT_VIEWED_YET);
    }

    @Test
    void repliedToTribunalResponseDoesNotKeepNotificationUnviewed() {
        CaseData caseData = caseData(NOT_VIEWED_YET, SUBMITTED, null, null);
        SendNotificationType notification = caseData.getSendNotificationCollection().getFirst().getValue();
        notification.getRespondNotificationTypeCollection().add(tribunalResponse("newResponse", NOT_VIEWED_YET));

        NotificationViews.apply(caseData, Set.of("notification", "newResponse"));

        assertThat(notification.getNotificationState()).isEqualTo(VIEWED);
        assertThat(notification.getRespondNotificationTypeCollection().getFirst().getValue().getState())
            .isEqualTo(SUBMITTED);
        assertThat(notification.getRespondNotificationTypeCollection().get(1).getValue().getState())
            .isEqualTo(VIEWED);
    }

    @Test
    void outstandingReplyDoesNotKeepNotificationUnviewed() {
        CaseData caseData = caseData(NOT_VIEWED_YET, NOT_STARTED_YET, null, null);
        SendNotificationType notification = caseData.getSendNotificationCollection().getFirst().getValue();
        notification.getRespondNotificationTypeCollection().add(tribunalResponse("newResponse", NOT_VIEWED_YET));

        NotificationViews.apply(caseData, Set.of("notification", "newResponse"));

        assertThat(notification.getNotificationState()).isEqualTo(VIEWED);
        assertThat(notification.getRespondNotificationTypeCollection().getFirst().getValue().getState())
            .isEqualTo(NOT_STARTED_YET);
    }

    @Test
    void neverOverridesWorkflowStatesOtherThanUnviewed() {
        CaseData caseData = caseData(NOT_STARTED_YET, NOT_STARTED_YET, null, null);

        NotificationViews.apply(caseData, Set.of("notification", "tribunalResponse"));

        SendNotificationType notification = caseData.getSendNotificationCollection().getFirst().getValue();
        assertThat(notification.getNotificationState()).isEqualTo(NOT_STARTED_YET);
        assertThat(notification.getRespondNotificationTypeCollection().getFirst().getValue().getState())
            .isEqualTo(NOT_STARTED_YET);
    }

    @Test
    void treatsMissingTribunalResponseStateAsUnviewed() {
        CaseData caseData = caseData(NOT_VIEWED_YET, null, null, null);

        NotificationViews.apply(caseData, Set.of("notification", "tribunalResponse"));

        SendNotificationType notification = caseData.getSendNotificationCollection().getFirst().getValue();
        assertThat(notification.getNotificationState()).isEqualTo(VIEWED);
        assertThat(notification.getRespondNotificationTypeCollection().getFirst().getValue().getState())
            .isEqualTo(VIEWED);
    }

    @Test
    void treatsBlankTribunalResponseStateAsUnviewed() {
        CaseData caseData = caseData(NOT_VIEWED_YET, "", null, null);

        NotificationViews.apply(caseData, Set.of("notification", "tribunalResponse"));

        SendNotificationType notification = caseData.getSendNotificationCollection().getFirst().getValue();
        assertThat(notification.getNotificationState()).isEqualTo(VIEWED);
        assertThat(notification.getRespondNotificationTypeCollection().getFirst().getValue().getState())
            .isEqualTo(VIEWED);
    }

    @Test
    void blankTribunalResponseStateStillNeedsARecordedView() {
        CaseData caseData = caseData(NOT_VIEWED_YET, "", null, null);

        NotificationViews.apply(caseData, Set.of("notification"));

        SendNotificationType notification = caseData.getSendNotificationCollection().getFirst().getValue();
        assertThat(notification.getNotificationState()).isEqualTo(NOT_VIEWED_YET);
        assertThat(notification.getRespondNotificationTypeCollection().getFirst().getValue().getState()).isEmpty();
    }

    @Test
    void marksExpiredResponseOptionalConsideringClaimsTogetherNotificationAsViewed() {
        CaseData caseData = consideringClaimsTogetherCaseData(RESPONSE_OPTIONAL, "27 August 2026");

        NotificationViews.apply(caseData, Set.of("notification"), LocalDate.of(2026, 9, 4));

        assertThat(caseData.getSendNotificationCollection().getFirst().getValue().getNotificationState())
            .isEqualTo(VIEWED);
    }

    @Test
    void keepsResponseOptionalConsideringClaimsTogetherNotificationOnSeventhDay() {
        CaseData caseData = consideringClaimsTogetherCaseData(RESPONSE_OPTIONAL, "27 August 2026");

        NotificationViews.apply(caseData, Set.of("notification"), LocalDate.of(2026, 9, 3));

        assertThat(caseData.getSendNotificationCollection().getFirst().getValue().getNotificationState())
            .isEqualTo(RESPONSE_OPTIONAL);
    }

    @Test
    void projectsExpiredResponseOptionalConsideringClaimsTogetherNotificationAsNotViewedUntilViewed() {
        CaseData caseDataWithNoViews = consideringClaimsTogetherCaseData(RESPONSE_OPTIONAL, "27 August 2026");
        CaseData caseDataWithOtherView = consideringClaimsTogetherCaseData(RESPONSE_OPTIONAL, "27 August 2026");

        NotificationViews.apply(caseDataWithNoViews, Set.of(), LocalDate.of(2026, 9, 4));
        NotificationViews.apply(caseDataWithOtherView, Set.of("other"), LocalDate.of(2026, 9, 4));

        assertThat(caseDataWithNoViews.getSendNotificationCollection().getFirst().getValue().getNotificationState())
            .isEqualTo(NOT_VIEWED_YET);
        assertThat(caseDataWithOtherView.getSendNotificationCollection().getFirst().getValue().getNotificationState())
            .isEqualTo(NOT_VIEWED_YET);
    }

    @Test
    void keepsExpiredResponseOptionalNotificationUnchangedWhenTribunalResponseRequiresReply() {
        CaseData caseData = consideringClaimsTogetherCaseData(RESPONSE_OPTIONAL, "27 August 2026");
        SendNotificationType notification = caseData.getSendNotificationCollection().getFirst().getValue();
        notification.setRespondNotificationTypeCollection(List.of(GenericTypeItem.<RespondNotificationType>builder()
            .id("tribunalResponse")
            .value(RespondNotificationType.builder().state(NOT_STARTED_YET).isClaimantResponseDue(YES).build())
            .build()));

        NotificationViews.apply(caseData, Set.of(), LocalDate.of(2026, 9, 4));

        assertThat(notification.getNotificationState()).isEqualTo(RESPONSE_OPTIONAL);
    }

    @Test
    void marksExpiredConsideringClaimsTogetherNotificationAsViewed() {
        CaseData caseData = consideringClaimsTogetherCaseData(NOT_STARTED_YET, "27 August 2026");

        NotificationViews.apply(caseData, Set.of("notification"), LocalDate.of(2026, 9, 4));

        assertThat(caseData.getSendNotificationCollection().getFirst().getValue().getNotificationState())
            .isEqualTo(VIEWED);
    }

    @Test
    void keepsConsideringClaimsTogetherNotificationNotStartedOnSeventhDay() {
        CaseData caseData = consideringClaimsTogetherCaseData(NOT_STARTED_YET, "27 August 2026");

        NotificationViews.apply(caseData, Set.of("notification"), LocalDate.of(2026, 9, 3));

        assertThat(caseData.getSendNotificationCollection().getFirst().getValue().getNotificationState())
            .isEqualTo(NOT_STARTED_YET);
    }

    @Test
    void keepsExpiredConsideringClaimsTogetherNotificationNotStartedUntilViewed() {
        CaseData caseData = consideringClaimsTogetherCaseData(NOT_STARTED_YET, "27 August 2026");

        NotificationViews.apply(caseData, Set.of("other"), LocalDate.of(2026, 9, 4));

        assertThat(caseData.getSendNotificationCollection().getFirst().getValue().getNotificationState())
            .isEqualTo(NOT_STARTED_YET);
    }

    @Test
    void keepsSubmittedConsideringClaimsTogetherNotificationSubmittedAfterSevenDays() {
        CaseData caseData = consideringClaimsTogetherCaseData(SUBMITTED, "27 August 2026");

        NotificationViews.apply(caseData, Set.of("notification"), LocalDate.of(2026, 9, 4));

        assertThat(caseData.getSendNotificationCollection().getFirst().getValue().getNotificationState())
            .isEqualTo(SUBMITTED);
    }

    @Test
    void keepsExpiredConsideringClaimsTogetherNotificationNotStartedWhenTribunalResponseRequiresReply() {
        CaseData caseData = consideringClaimsTogetherCaseData(NOT_STARTED_YET, "27 August 2026");
        SendNotificationType notification = caseData.getSendNotificationCollection().getFirst().getValue();
        notification.setRespondNotificationTypeCollection(List.of(GenericTypeItem.<RespondNotificationType>builder()
            .id("tribunalResponse")
            .value(RespondNotificationType.builder().state(NOT_STARTED_YET).isClaimantResponseDue(YES).build())
            .build()));

        NotificationViews.apply(caseData, Set.of("notification"), LocalDate.of(2026, 9, 4));

        assertThat(notification.getNotificationState()).isEqualTo(NOT_STARTED_YET);
    }

    @Test
    void keepsConsideringClaimsTogetherNotificationNotStartedWhenDateIsUnparseableOrMissing() {
        CaseData invalidDateCase = consideringClaimsTogetherCaseData(NOT_STARTED_YET, "invalid-date");
        CaseData missingDateCase = consideringClaimsTogetherCaseData(NOT_STARTED_YET, null);

        NotificationViews.apply(invalidDateCase, Set.of("notification"), LocalDate.of(2026, 9, 4));
        NotificationViews.apply(missingDateCase, Set.of("notification"), LocalDate.of(2026, 9, 4));

        assertThat(invalidDateCase.getSendNotificationCollection().getFirst().getValue().getNotificationState())
            .isEqualTo(NOT_STARTED_YET);
        assertThat(missingDateCase.getSendNotificationCollection().getFirst().getValue().getNotificationState())
            .isEqualTo(NOT_STARTED_YET);
    }

    @Test
    void keepsOtherGroupClaimsNotificationTypeNotStartedWhenNotStartedYet() {
        CaseData caseData = consideringClaimsTogetherCaseData(NOT_STARTED_YET, "27 August 2026");
        caseData.getSendNotificationCollection().getFirst().getValue()
            .setSendNotificationGroupClaims("You're now part of a group claim");

        NotificationViews.apply(caseData, Set.of("notification"), LocalDate.of(2026, 9, 4));

        assertThat(caseData.getSendNotificationCollection().getFirst().getValue().getNotificationState())
            .isEqualTo(NOT_STARTED_YET);
    }

    @Test
    void canMarkAsViewedReturnsFalseForNullNotification() {
        assertThat(NotificationViews.canMarkAsViewed(null)).isFalse();
    }

    private static CaseData consideringClaimsTogetherCaseData(String state, String date) {
        CaseData caseData = new CaseData();
        caseData.setSendNotificationCollection(new ArrayList<>(List.of(SendNotificationTypeItem.builder()
            .id("notification")
            .value(SendNotificationType.builder()
                .date(date)
                .notificationState(state)
                .sendNotificationSubject(List.of(GROUP_CLAIMS))
                .sendNotificationGroupClaims(CONSIDERING_CLAIMS_TOGETHER)
                .build())
            .build())));
        return caseData;
    }

    static CaseData caseData(String notificationState, String tribunalResponseState,
                             String partyResponseState, String viewedByClaimant) {
        SendNotificationTypeItem notification = notification("notification", notificationState,
            new ArrayList<>(List.of(tribunalResponse("tribunalResponse", tribunalResponseState))));
        notification.getValue().setRespondCollection(List.of(PseResponseTypeItem.builder()
            .id("partyResponse")
            .value(PseResponseType.builder().responseState(partyResponseState).build())
            .build()));

        CaseData caseData = new CaseData();
        caseData.setSendNotificationCollection(new ArrayList<>(List.of(notification)));
        caseData.setGenericTseApplicationCollection(List.of(GenericTseApplicationTypeItem.builder()
            .id("application")
            .value(GenericTseApplicationType.builder()
                .respondCollection(List.of(TseRespondTypeItem.builder()
                    .id("tseResponse")
                    .value(TseRespondType.builder().viewedByClaimant(viewedByClaimant).build())
                    .build()))
                .build())
            .build()));
        return caseData;
    }

    private static SendNotificationTypeItem notification(String id, String state,
                                                         List<GenericTypeItem<RespondNotificationType>> responses) {
        return SendNotificationTypeItem.builder()
            .id(id)
            .value(SendNotificationType.builder()
                .notificationState(state)
                .respondNotificationTypeCollection(responses)
                .build())
            .build();
    }

    private static GenericTypeItem<RespondNotificationType> tribunalResponse(String id, String state) {
        return GenericTypeItem.<RespondNotificationType>builder()
            .id(id)
            .value(RespondNotificationType.builder().state(state).build())
            .build();
    }

    private static TseRespondType tseResponse(CaseData caseData) {
        return caseData.getGenericTseApplicationCollection().getFirst().getValue()
            .getRespondCollection().getFirst().getValue();
    }
}
