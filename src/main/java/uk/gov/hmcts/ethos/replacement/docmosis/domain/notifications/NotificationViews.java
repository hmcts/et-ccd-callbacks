package uk.gov.hmcts.ethos.replacement.docmosis.domain.notifications;

import org.apache.commons.collections4.CollectionUtils;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.GenericTseApplicationTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.GenericTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.PseResponseTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.TseRespondTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.RespondNotificationType;
import uk.gov.hmcts.et.common.model.ccd.types.SendNotificationType;
import uk.gov.hmcts.et.common.model.ccd.types.SendNotificationTypeItem;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import static com.google.common.base.Strings.isNullOrEmpty;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.GROUP_CLAIMS;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NEW_DATE_PATTERN;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NOT_STARTED_YET;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NOT_VIEWED_YET;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.VIEWED;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

/**
 * Translates between the claimant's "viewed" markers held in the case data blob and the item ids
 * recorded in the notification_view table.
 */
public final class NotificationViews {

    public static final String CONSIDERING_CLAIMS_TOGETHER = "Considering claims together";
    public static final String RESPONSE_OPTIONAL = "responseOptional";
    private static final long CONSIDERING_CLAIMS_TOGETHER_RESPONSE_DAYS = 7L;
    private static final DateTimeFormatter NOTIFICATION_DATE_FORMATTER = NEW_DATE_PATTERN.withLocale(Locale.ENGLISH);

    private NotificationViews() {
    }

    /**
     * Collects the ids of every item the submitted case shows as viewed by the claimant.
     * Items already viewed in the blob are included; recording them again is harmless.
     */
    public static Set<String> viewedItemIds(CaseData caseData) {
        Set<String> ids = new HashSet<>();
        for (SendNotificationTypeItem item : nonNull(caseData.getSendNotificationCollection())) {
            SendNotificationType notification = item.getValue();
            if (notification == null) {
                continue;
            }
            if (VIEWED.equals(notification.getNotificationState())) {
                addId(ids, item.getId());
            }
            for (GenericTypeItem<RespondNotificationType> response
                : nonNull(notification.getRespondNotificationTypeCollection())) {
                if (response.getValue() != null && VIEWED.equals(response.getValue().getState())) {
                    addId(ids, response.getId());
                }
            }
            for (PseResponseTypeItem response : nonNull(notification.getRespondCollection())) {
                if (response.getValue() != null && VIEWED.equals(response.getValue().getResponseState())) {
                    addId(ids, response.getId());
                }
            }
        }
        for (TseRespondTypeItem response : tseResponses(caseData)) {
            if (response.getValue() != null && YES.equals(response.getValue().getViewedByClaimant())) {
                addId(ids, response.getId());
            }
        }
        return ids;
    }

    /**
     * Applies recorded views to the blob, upgrading viewed items to viewed and projecting expired
     * unviewed {@code responseOptional} "Considering claims together" notifications as {@code notViewedYet}.
     */
    public static void apply(CaseData caseData, Set<String> viewedIds) {
        apply(caseData, viewedIds, LocalDate.now());
    }

    static void apply(CaseData caseData, Set<String> viewedIds, LocalDate today) {
        for (SendNotificationTypeItem item : nonNull(caseData.getSendNotificationCollection())) {
            SendNotificationType notification = item.getValue();
            if (notification == null) {
                continue;
            }
            List<GenericTypeItem<RespondNotificationType>> tribunalResponses =
                nonNull(notification.getRespondNotificationTypeCollection());
            // A tribunal response added after the claimant last looked resets the notification to unviewed
            // in the blob, and its new id will not have been recorded yet. Responses in other states, such as
            // one the claimant has replied to, are never marked viewed so cannot be what reset it.
            if (canMarkAsViewed(notification, today)
                && viewedIds.contains(item.getId())
                && tribunalResponses.stream()
                    .filter(NotificationViews::isUnviewed)
                    .allMatch(response -> viewedIds.contains(response.getId()))) {
                notification.setNotificationState(VIEWED);
            } else if (isExpiredResponseOptional(notification, today)) {
                notification.setNotificationState(NOT_VIEWED_YET);
            }
            if (!viewedIds.isEmpty()) {
                for (GenericTypeItem<RespondNotificationType> response : tribunalResponses) {
                    if (isUnviewed(response) && viewedIds.contains(response.getId())) {
                        response.getValue().setState(VIEWED);
                    }
                }
                for (PseResponseTypeItem response : nonNull(notification.getRespondCollection())) {
                    if (response.getValue() != null && viewedIds.contains(response.getId())) {
                        response.getValue().setResponseState(VIEWED);
                    }
                }
            }
        }
        if (viewedIds.isEmpty()) {
            return;
        }
        for (TseRespondTypeItem response : tseResponses(caseData)) {
            if (response.getValue() != null && viewedIds.contains(response.getId())) {
                response.getValue().setViewedByClaimant(YES);
            }
        }
    }

    /**
     * Returns whether a notification's state can be updated to viewed when opened by the claimant.
     * Standard unviewed notifications always qualify; a "Considering claims together" notification in
     * {@code responseOptional} (or legacy {@code notStartedYet}) qualifies only once the 7-day response
     * window has lapsed and no follow-up tribunal response requires a claimant reply.
     */
    public static boolean canMarkAsViewed(SendNotificationType notification) {
        return canMarkAsViewed(notification, LocalDate.now());
    }

    static boolean canMarkAsViewed(SendNotificationType notification, LocalDate today) {
        if (notification == null) {
            return false;
        }
        String state = notification.getNotificationState();
        if (NOT_VIEWED_YET.equals(state)) {
            return true;
        }
        return (RESPONSE_OPTIONAL.equals(state) || NOT_STARTED_YET.equals(state))
            && isExpiredConsideringClaimsTogether(notification, today)
            && !hasOutstandingClaimantTribunalResponse(notification);
    }

    public static boolean isConsideringClaimsTogether(List<String> subject, String groupClaimsType) {
        return CollectionUtils.isNotEmpty(subject)
            && subject.contains(GROUP_CLAIMS)
            && CONSIDERING_CLAIMS_TOGETHER.equals(groupClaimsType);
    }

    private static boolean isExpiredResponseOptional(SendNotificationType notification, LocalDate today) {
        return RESPONSE_OPTIONAL.equals(notification.getNotificationState())
            && isExpiredConsideringClaimsTogether(notification, today)
            && !hasOutstandingClaimantTribunalResponse(notification);
    }

    private static boolean isExpiredConsideringClaimsTogether(SendNotificationType notification, LocalDate today) {
        if (!isConsideringClaimsTogether(
            notification.getSendNotificationSubject(), notification.getSendNotificationGroupClaims())
            || isNullOrEmpty(notification.getDate())) {
            return false;
        }
        try {
            LocalDate sentDate = LocalDate.parse(notification.getDate(), NOTIFICATION_DATE_FORMATTER);
            return today.isAfter(sentDate.plusDays(CONSIDERING_CLAIMS_TOGETHER_RESPONSE_DAYS));
        } catch (DateTimeParseException ex) {
            return false;
        }
    }

    private static boolean hasOutstandingClaimantTribunalResponse(SendNotificationType notification) {
        return nonNull(notification.getRespondNotificationTypeCollection()).stream()
            .map(GenericTypeItem::getValue)
            .filter(Objects::nonNull)
            .anyMatch(response -> YES.equals(response.getIsClaimantResponseDue()));
    }

    private static boolean isUnviewed(GenericTypeItem<RespondNotificationType> response) {
        RespondNotificationType value = response.getValue();
        // Matches the claimant notification service, which treats a blank state as unviewed.
        return value != null && (isNullOrEmpty(value.getState()) || NOT_VIEWED_YET.equals(value.getState()));
    }

    private static List<TseRespondTypeItem> tseResponses(CaseData caseData) {
        return nonNull(caseData.getGenericTseApplicationCollection()).stream()
            .map(GenericTseApplicationTypeItem::getValue)
            .filter(Objects::nonNull)
            .flatMap(application -> nonNull(application.getRespondCollection()).stream())
            .toList();
    }

    private static <T> List<T> nonNull(List<T> items) {
        return items == null ? List.of() : items.stream().filter(Objects::nonNull).toList();
    }

    private static void addId(Set<String> ids, String id) {
        if (id != null) {
            ids.add(id);
        }
    }
}
