package uk.gov.hmcts.ethos.replacement.docmosis.helpers;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import uk.gov.hmcts.ecm.common.exceptions.DocumentManagementException;
import uk.gov.hmcts.ecm.common.model.servicebus.UpdateCaseMsg;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.DataModelParent;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.Et1VettingDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.PreAcceptDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.RejectDataModel;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.MultipleErrors;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.naming.NameNotFoundException;

public final class MultipleFailureNoteHelper {

    public static final String UNPROCESSABLE_MESSAGE = "Unprocessable message";
    private static final int MAX_TRACKING_KEY_LENGTH = 25;
    private static final int MAX_ERROR_DESCRIPTION_LENGTH = 250;
    private static final String VETTING_KEY_SUFFIX = ":VET";
    private static final String ACCEPT_KEY_SUFFIX = ":ACC";
    private static final String REJECT_KEY_SUFFIX = ":REJ";

    private static final String VETTING_NOTE_HEADER = "ET1 Vetting failed for the following case(s):";
    private static final String ACCEPT_REJECT_NOTE_HEADER = "Accept/Reject failed for the following case(s):";

    private MultipleFailureNoteHelper() {
    }

    public static boolean tracksFailureInMultipleNote(DataModelParent dataModel) {
        return dataModel instanceof Et1VettingDataModel
                || dataModel instanceof PreAcceptDataModel
                || dataModel instanceof RejectDataModel;
    }

    public static String resolveTrackingKey(UpdateCaseMsg updateCaseMsg) {
        if (updateCaseMsg == null || StringUtils.isBlank(updateCaseMsg.getMultipleRef())) {
            return null;
        }
        String multipleRef = updateCaseMsg.getMultipleRef();
        String suffix = resolveKeySuffix(updateCaseMsg.getDataModelParent());
        if (suffix.isEmpty()) {
            return multipleRef;
        }
        return appendTrackingKeySuffix(multipleRef, suffix);
    }

    public static List<String> allTrackingKeys(String multipleRef) {
        if (StringUtils.isBlank(multipleRef)) {
            return List.of();
        }
        return List.of(
                multipleRef,
                appendTrackingKeySuffix(multipleRef, VETTING_KEY_SUFFIX),
                appendTrackingKeySuffix(multipleRef, ACCEPT_KEY_SUFFIX),
                appendTrackingKeySuffix(multipleRef, REJECT_KEY_SUFFIX)
        );
    }

    public static String vettingTrackingKey(String multipleRef) {
        if (StringUtils.isBlank(multipleRef)) {
            return null;
        }
        return appendTrackingKeySuffix(multipleRef, VETTING_KEY_SUFFIX);
    }

    private static String appendTrackingKeySuffix(String multipleRef, String suffix) {
        int maxBaseLength = MAX_TRACKING_KEY_LENGTH - suffix.length();
        String truncatedBase = multipleRef.length() > maxBaseLength
                ? multipleRef.substring(0, maxBaseLength)
                : multipleRef;
        return truncatedBase + suffix;
    }

    public static String buildFailureDescription(UpdateCaseMsg updateCaseMsg, Exception exception) {
        if (updateCaseMsg == null || !tracksFailureInMultipleNote(updateCaseMsg.getDataModelParent())) {
            return UNPROCESSABLE_MESSAGE;
        }
        String caseRef = StringUtils.defaultIfBlank(updateCaseMsg.getEthosCaseReference(), "Unknown case");
        String reason = mapFailureReason(exception);
        String description = formatCaseFailureLine(caseRef, updateCaseMsg.getDataModelParent(), reason);
        return description.length() > MAX_ERROR_DESCRIPTION_LENGTH
                ? description.substring(0, MAX_ERROR_DESCRIPTION_LENGTH)
                : description;
    }

    public static String appendFailuresToMultipleNote(String existingNote,
                                                      DataModelParent dataModel,
                                                      List<MultipleErrors> multipleErrorsList) {
        if (CollectionUtils.isEmpty(multipleErrorsList) || !tracksFailureInMultipleNote(dataModel)) {
            return existingNote;
        }

        Set<String> lines = new LinkedHashSet<>();
        for (MultipleErrors error : multipleErrorsList) {
            if (error == null) {
                continue;
            }
            String line = resolveErrorLine(error, dataModel);
            if (StringUtils.isNotBlank(line)) {
                lines.add("- " + line);
            }
        }

        if (lines.isEmpty()) {
            return existingNote;
        }

        String header = dataModel instanceof Et1VettingDataModel
                ? VETTING_NOTE_HEADER
                : ACCEPT_REJECT_NOTE_HEADER;
        String newSection = header + "\n" + String.join("\n", lines);

        if (StringUtils.isBlank(existingNote)) {
            return newSection;
        }
        return existingNote.trim() + "\n\n" + newSection;
    }

    private static String resolveErrorLine(MultipleErrors error, DataModelParent dataModel) {
        String description = error.getDescription();
        if (StringUtils.isNotBlank(description) && !UNPROCESSABLE_MESSAGE.equals(description)) {
            return description.trim();
        }
        String caseRef = StringUtils.defaultIfBlank(error.getEthoscaseref(), "Unknown case");
        return formatCaseFailureLine(caseRef, dataModel, "an unexpected error occurred");
    }

    private static String formatCaseFailureLine(String caseRef, DataModelParent dataModel, String reason) {
        if (dataModel instanceof Et1VettingDataModel) {
            return caseRef + " failed on vetting (" + reason + ") - please vet this case manually.";
        }
        if (dataModel instanceof PreAcceptDataModel) {
            return caseRef + " failed on accept (" + reason + ") - please accept this case manually.";
        }
        if (dataModel instanceof RejectDataModel) {
            return caseRef + " failed on reject (" + reason + ") - please reject this case manually.";
        }
        return UNPROCESSABLE_MESSAGE;
    }

    private static String resolveKeySuffix(DataModelParent dataModel) {
        if (dataModel instanceof Et1VettingDataModel) {
            return VETTING_KEY_SUFFIX;
        }
        if (dataModel instanceof PreAcceptDataModel) {
            return ACCEPT_KEY_SUFFIX;
        }
        if (dataModel instanceof RejectDataModel) {
            return REJECT_KEY_SUFFIX;
        }
        return "";
    }

    static String mapFailureReason(Throwable throwable) {
        Throwable current = throwable;
        int depth = 0;
        while (current != null && depth < 10) {
            String mapped = mapSingleThrowable(current);
            if (mapped != null) {
                return mapped;
            }
            current = current.getCause();
            depth++;
        }
        return "an unexpected error occurred";
    }

    private static String mapSingleThrowable(Throwable throwable) {
        if (throwable instanceof NameNotFoundException) {
            return "case could not be found";
        }
        if (throwable instanceof DocumentManagementException) {
            return "failed to generate or save the ET1 Vetting document";
        }
        if (throwable instanceof HttpClientErrorException httpClientError) {
            return mapHttpClientStatus(httpClientError.getStatusCode().value());
        }
        if (throwable instanceof HttpServerErrorException
                || throwable instanceof ResourceAccessException
                || throwable instanceof IOException) {
            return "a system or document service error occurred";
        }
        return null;
    }

    private static String mapHttpClientStatus(int statusCode) {
        return switch (statusCode) {
            case 422 -> "case is not in a valid state or failed validation";
            case 400 -> "invalid case update request";
            case 401, 403 -> "authorisation failed when updating the case";
            case 404 -> "case could not be found";
            case 409 -> "case was updated by another process at the same time";
            default -> "case update was rejected by the system";
        };
    }
}
