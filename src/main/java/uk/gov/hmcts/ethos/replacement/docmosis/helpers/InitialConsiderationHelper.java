package uk.gov.hmcts.ethos.replacement.docmosis.helpers;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.EtICFurtherInfoAnswers;
import uk.gov.hmcts.et.common.model.ccd.EtICHearingListedAnswers;
import uk.gov.hmcts.et.common.model.ccd.EtICListForFinalHearingUpdated;
import uk.gov.hmcts.et.common.model.ccd.EtICListForPreliminaryHearingUpdated;
import uk.gov.hmcts.et.common.model.ccd.EtICSeekComments;
import uk.gov.hmcts.et.common.model.ccd.EtIcudlHearing;
import uk.gov.hmcts.et.common.model.ccd.EtInitialConsiderationRule27;
import uk.gov.hmcts.et.common.model.ccd.EtInitialConsiderationRule28;
import uk.gov.hmcts.et.common.model.ccd.items.DocumentTypeItem;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.documents.InitialConsiderationData;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.documents.InitialConsiderationDocument;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static org.apache.commons.lang3.StringUtils.defaultIfEmpty;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ecm.common.model.helper.DocumentConstants.INITIAL_CONSIDERATION;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.InitialConsiderationConstants.ISSUE_RULE_27_NOTICE_AND_ORDER;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.InitialConsiderationConstants.ISSUE_RULE_27_NOTICE_AND_ORDER_SC;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.InitialConsiderationConstants.ISSUE_RULE_28_NOTICE_AND_ORDER;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.InitialConsiderationConstants.ISSUE_RULE_28_NOTICE_AND_ORDER_SC;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.InitialConsiderationConstants.ISSUE_RULE_29_NOTICE_AND_ORDER;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.MONTH_STRING_DATE_FORMAT;

@Slf4j
public final class InitialConsiderationHelper {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper().registerModule(new JavaTimeModule());
    private static final String IC_OUTPUT_NAME = "Initial Consideration.pdf";
    private static final String DETAILS = "Details: ";
    private static final String FINAL_HEARING = "Final Hearing";
    private static final String IC_SUMMARY_EW_TEMPLATE_NAME = "EM-TRB-EGW-ENG-02203.docx";
    private static final String IC_SUMMARY_SC_TEMPLATE_NAME = "EM-TRB-SCO-ENG-02204.docx";
    private static final String JSA = "JSA";
    private static final String NEWLINE = "\n";
    private static final String NEWLINE_WITH_HYPHEN = "\n- ";
    private static final String OTHER = "Other";
    private static final String PRELIMINARY_HEARING_CM = "Preliminary Hearing(CM)";
    private static final String SPACE_HYPHEN_SPACE = " - ";
    private static final String WITH_MEMBERS = "With members";
    private static final Map<String, String> HEARING_LISTED_OPTION_LABELS = Map.of(
            "proceedToHearing", "Proceed to the hearing already listed",
            "postponeHearing", "Postpone hearing",
            "extendHearingDuration", "Extend duration of hearing",
            "convertFinalToPreliminaryHearing", "Convert final hearing to preliminary hearing",
            "convertToF2FHearing", "Convert to F2F hearing",
            "other", OTHER);

    private InitialConsiderationHelper() {
        OBJECT_MAPPER.setSerializationInclusion(JsonInclude.Include.NON_NULL);
    }

    /**
     * This method generates the data in a JSON format stored in a String which allows Tornado to process the
     * information.
     * @param caseData contains all the case data
     * @param accessKey contains the authentication token
     * @param caseTypeId contains Case Type ID for England Wales or Scotland
     * @return will either return a list which contains an error message if no respondents were found or will return an
     *      empty list showing that there were no errors
     * @throws JsonProcessingException if the JSON cannot be generated correctly, an error would be thrown. This could
     *      be due to an illegal character potentially existing in the data
     */
    public static String getDocumentRequest(CaseData caseData, String accessKey, String caseTypeId)
            throws JsonProcessingException {
        if (caseTypeId.equals(ENGLANDWALES_CASE_TYPE_ID)) {
            return getDocumentRequestEW(caseData, accessKey);
        } else {
            return getDocumentRequestSC(caseData, accessKey);
        }
    }

    private static String getDocumentRequestSC(CaseData caseData, String accessKey) throws JsonProcessingException {
        String formattedNow = LocalDate.now().format(DateTimeFormatter.ofPattern(MONTH_STRING_DATE_FORMAT));

        InitialConsiderationData data = InitialConsiderationData.builder()
                .caseNumber(defaultIfEmpty(caseData.getEthosCaseReference(), null))

                // New values
                .issuesJurisdiction(defaultIfEmpty(caseData.getEtICJuridictionCodesInvalid(), null))
                .issuesJurCodesGiveDetails(defaultIfEmpty(caseData.getEtICInvalidDetails(), null))

                .hearingWithJudgeOrMembers(Optional.ofNullable(caseData.getEtICHearingListedAnswers())
                        .map(EtICHearingListedAnswers::getEtICIsHearingWithJudgeOrMembers).orElse(null))
                .hearingWithJudgeOrMembersReason(List.of(updateHearingWithJudgeOrMembersDetails(caseData)))
                .hearingWithJudgeOrMembersFurtherDetails(Optional.ofNullable(caseData.getEtICHearingListedAnswers())
                        .map(EtICHearingListedAnswers::getEtICIsHearingWithJudgeOrMembersFurtherDetails)
                        .orElse(null))

                .icCanProceed(defaultIfEmpty(caseData.getEtICCanProceed(), null))
                .udlEra(defaultIfEmpty(caseData.getEtICUnfairDismissalEra(), null))
                .hearingAlreadyListed(defaultIfEmpty(caseData.getEtICHearingAlreadyListed(), null))

                // Hearing Listed
                .hearingListed(hearingListedForDocument(caseData))
                .hearingPostpone(hearingListedDetail(caseData,
                        EtICHearingListedAnswers::getEtICPostponeGiveDetails,
                        caseData.getEtICPostponeGiveDetails()))
                .hearingExtend(Optional.ofNullable(caseData.getEtICHearingListedAnswers())
                        .map(EtICHearingListedAnswers::getEtICExtendDurationGiveDetails).orElse(null))
                .hearingConvertFinal(hearingListedDetail(caseData,
                        EtICHearingListedAnswers::getEtICConvertPreliminaryGiveDetails,
                        caseData.getEtICConvertPreliminaryGiveDetails()))
                .hearingConvertF2f(hearingListedDetail(caseData,
                        EtICHearingListedAnswers::getEtICConvertF2fGiveDetails,
                        caseData.getEtICConvertF2fGiveDetails()))

                .hearingOther(Optional.ofNullable(caseData.getEtICHearingListedAnswers())
                        .map(EtICHearingListedAnswers::getEtICOtherGiveDetails).orElse(null))
                .otherDirections(Optional.ofNullable(caseData.getEtICHearingListedAnswers())
                        .map(EtICHearingListedAnswers::getEtICHearingAnyOtherDirections).orElse(null))
                // refer VP - hearing listed
                .hearingListedReferVP(defaultIfEmpty(caseData.getEtICHearingListedReferVP(), null))
                .hearingListedReferVPDetails(defaultIfEmpty(caseData.getEtICHearingListedReferVPFurtherDetails(), null))

                .hearingNotListed(Optional.ofNullable(caseData.getEtICHearingNotListedListUpdated())
                        .orElse(null))
                //cvp
                .cvpHearingType(Optional.ofNullable(caseData.getEtICHearingNotListedSeekComments())
                        .map(EtICSeekComments::getEtICTypeOfCvpHearing).orElse(null))
                .cvpFinalDetails(Optional.ofNullable(caseData.getEtICHearingNotListedSeekComments())
                        .map(EtICSeekComments::getEtICFinalHearingDetails).orElse(null))
                .cvpPreliminaryDetails(Optional.ofNullable(caseData.getEtICHearingNotListedSeekComments())
                        .map(EtICSeekComments::getEtICPrelimHearingDetails).orElse(null))
                .cvpPreliminaryYesNo(Optional.ofNullable(caseData.getEtICHearingNotListedSeekComments())
                        .map(EtICSeekComments::getEtICPrelimHearingYesNo).orElse(null))

                //preliminary
                .preliminaryHearingType(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                        .map(EtICListForPreliminaryHearingUpdated::getEtICTypeOfPreliminaryHearing).orElse(null))
                .preliminaryHearingPurpose(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                        .map(EtICListForPreliminaryHearingUpdated::getEtICPurposeOfPreliminaryHearing)
                                .orElse(null))
                .preliminaryHearingNotice(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                        .map(EtICListForPreliminaryHearingUpdated::getEtICGiveDetailsOfHearingNotice)
                                .orElse(null))
                .preliminaryHearingLength(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                        .map(EtICListForPreliminaryHearingUpdated::getEtICLengthOfPrelimHearing).orElse(null))
                .preliminaryHearingLengthType(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                                .map(EtICListForPreliminaryHearingUpdated::getPrelimHearingLengthNumType)
                                .orElse(null))
                .preliminaryHearingWithMembers(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                                .map(EtICListForPreliminaryHearingUpdated::getEtICIsPreliminaryHearingWithMembers)
                                .orElse(null))
                .preliminaryHearingWithMembersYes(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                            .map(reasons -> getSortedEJSitAloneReasons(
                                caseData.getEtICHearingNotListedListForPrelimHearingUpdated()
                                    .getEtICIsPreliminaryHearingWithMembersYes()))
                            .orElse(null))
                .preliminaryHearingWithMembersYesOther(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                            .map(EtICListForPreliminaryHearingUpdated::getEtICIsPreliminaryHearingWithMembersYesOther)
                            .orElse(null))

                //final
                .etICFinalHearingType(Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                        .map(EtICListForFinalHearingUpdated::getEtICTypeOfFinalHearing).orElse(null))
                .etICTypeOfVideoHearingOrder(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                        .map(EtICListForFinalHearingUpdated::getEtICTypeOfVideoHearingOrder).orElse(null))
                .etICTypeOfF2fHearingOrder(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                        .map(EtICListForFinalHearingUpdated::getEtICTypeOfF2fHearingOrder).orElse(null))
                .etICHearingOrderBUCompliance(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                        .map(EtICListForFinalHearingUpdated::getEtICHearingOrderBUCompliance).orElse(null))
                .etICFinalHearingLength(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                        .map(EtICListForFinalHearingUpdated::getEtICLengthOfFinalHearing).orElse(null))
                .etICFinalHearingLengthType(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                        .map(EtICListForFinalHearingUpdated::getFinalHearingLengthNumType).orElse(null))
                .etICFinalHearingIsEJSitAlone(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICFinalHearingIsEJSitAlone)
                                .orElse(null))
                .etICFinalHearingIsEJSitAloneReasonYes(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(reasons -> getSortedEJSitAloneReasons(
                                        caseData.getEtICHearingNotListedListForFinalHearingUpdated()
                                                .getEtICFinalHearingIsEJSitAloneReasonYes()))
                                .orElse(null))
                .etICFinalHearingIsEJSitAloneReasonYesOther(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICFinalHearingIsEJSitAloneReasonYesOther)
                                .orElse(null))
                .etICFinalHearingIsEJSitAloneReasonNo(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(reasons -> getSortedEJSitAloneReasons(
                                        caseData.getEtICHearingNotListedListForFinalHearingUpdated()
                                                .getEtICFinalHearingIsEJSitAloneReasonNo()))
                                .orElse(null))
                .etICFinalHearingIsEJSitAloneReasonNoOther(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICFinalHearingIsEJSitAloneReasonNoOther)
                                .orElse(null))
                .etICFinalHearingIsEJSitAloneFurtherDetails(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICFinalHearingIsEJSitAloneFurtherDetails)
                                .orElse(null))

                .etICNoLFinalHearingIsEJSitAloneReasonsJsa(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICNoLFinalHearingIsEJSitAloneReasonsJsa)
                                .orElse(null))
                .etICNoLFinalHearingIsEJSitAloneReasonsJsaOther(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICNoLFinalHearingIsEJSitAloneReasonsJsaOther)
                                .orElse(null))
                .etICNoLFinalHearingIsEJSitAloneReasonsMembers(
                        Collections.singletonList(Optional.ofNullable(
                                caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICFinalHearingIsEJSitAloneReason)
                                .orElse(null)))
                .etICNoLFinalHearingIsEJSitAloneReasonsMembersOther(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated
                                        ::getEtICNoLFinalHearingIsEJSitAloneReasonsMembersOther)
                                .orElse(null))

                //do not list
                // hearingNotListedDoNotListAnyOtherDirections
                .hearingNotListedListAnyOtherDirections(defaultIfEmpty(
                        caseData.getEtICHearingNotListedAnyOtherDirections(), null))
                // refer VP - hearing not listed
                .hearingNotListedReferVP(defaultIfEmpty(caseData.getEtICHearingNotListedReferVP(), null))
                .hearingNotListedReferVPDetails(
                    defaultIfEmpty(caseData.getEtICHearingNotListedReferVPFurtherDetails(), null))

                //udl
                .udlSitAlone(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcejSitAlone).orElse(null))
                .udlReasons(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlGiveReasons).orElse(null))
                .udlDisputeOnFacts(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlDisputeOnFacts).orElse(null))
                .udlLittleOrNoAgreement(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlLittleOrNoAgreement).orElse(null))
                .udlIssueOfLawArising(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlIssueOfLawArising).orElse(null))
                .udlViewsOfParties(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlViewsOfParties).orElse(null))
                .udlNoViewsExpressedByParties(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlNoViewsExpressedByParties).orElse(null))
                .udlConcurrentProceedings(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlConcurrentProceedings).orElse(null))
                .udlOther(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlOther).orElse(null))
                .udlHearingFormat(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlHearFormat).orElse(null))
                .udlCVPIssue(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlCvpIssue).orElse(null))
                .udlFinalF2FIssue(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlFinalF2FIssue).orElse(null))
                .udlCheckComplianceOrders(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcbuCheckComplianceOrders).orElse(null))
                .hearingNotListedOtherDirections(
                        defaultIfEmpty(caseData.getEtICHearingNotListedAnyOtherDirections(), null))
                //further information
                .furtherInformation(getFurtherInformation(caseData.getEtICFurtherInformation()))

                .furtherInfoGiveDetails(defaultIfEmpty(caseData.getEtICFurtherInformationGiveDetails(), null))
                .furtherInfoTimeToComply(defaultIfEmpty(
                        caseData.getEtICFurtherInformationTimeToComply(), null))

                .r27ClaimToBe(Optional.ofNullable(caseData.getEtInitialConsiderationRule27())
                        .map(EtInitialConsiderationRule27::getEtICRule27ClaimToBe).orElse(null))
                .r27WhichPart(Optional.ofNullable(caseData.getEtInitialConsiderationRule27())
                        .map(EtInitialConsiderationRule27::getEtICRule27WhichPart).orElse(null))
                .r27Direction(Optional.ofNullable(caseData.getEtInitialConsiderationRule27())
                        .map(EtInitialConsiderationRule27::getEtICRule27Direction).orElse(null))
                .r27NoJurisdictionReason(Optional.ofNullable(caseData.getEtInitialConsiderationRule27())
                        .map(EtInitialConsiderationRule27::getEtICRule27NoJurisdictionReason).orElse(null))
                .r27DirectionReason(Optional.ofNullable(caseData.getEtInitialConsiderationRule27())
                        .map(EtInitialConsiderationRule27::getEtICRule27DirectionReason).orElse(null))
                .r27NumberOfDays(Optional.ofNullable(caseData.getEtInitialConsiderationRule27())
                        .map(EtInitialConsiderationRule27::getEtICRule27NumberOfDays).orElse(null))

                .r28ClaimToBe(Optional.ofNullable(caseData.getEtInitialConsiderationRule28())
                        .map(EtInitialConsiderationRule28::getEtICRule28ClaimToBe).orElse(null))
                .r28WhichPart(Optional.ofNullable(caseData.getEtInitialConsiderationRule28())
                        .map(EtInitialConsiderationRule28::getEtICRule28WhichPart).orElse(null))
                .r28DirectionReason(Optional.ofNullable(caseData.getEtInitialConsiderationRule28())
                        .map(EtInitialConsiderationRule28::getEtICRule28DirectionReason).orElse(null))
                .r28NumberOfDays(Optional.ofNullable(caseData.getEtInitialConsiderationRule28())
                        .map(EtInitialConsiderationRule28::getEtICRule28NumberOfDays).orElse(null))

                .furtherInfoAnyOtherDirections(
                        defaultIfEmpty(caseData.getEtICFurtherInformationHearingAnyOtherDirections(), null))
                // Common
                .icDateCompleted(defaultIfEmpty(caseData.getIcDateCompleted(), formattedNow))
                .icCompletedBy(defaultIfEmpty(caseData.getIcCompletedBy(), null))
                .build();
        retainActiveHearingBranch(caseData, data);

        InitialConsiderationDocument document = InitialConsiderationDocument.builder()
                .accessKey(accessKey)
                .outputName(IC_OUTPUT_NAME)
                .templateName(IC_SUMMARY_SC_TEMPLATE_NAME)
                .data(data).build();

        return OBJECT_MAPPER.writeValueAsString(document);
    }

    public static List<String> getSortedEJSitAloneReasons(List<String> ejSitAloneYesReasons) {
        if (CollectionUtils.isEmpty(ejSitAloneYesReasons)) {
            return new ArrayList<>();
        }

        List<String> sortedReasons = new ArrayList<>(ejSitAloneYesReasons);
        sortedReasons.sort((a, b) -> {
            if (a.equalsIgnoreCase(OTHER)) {
                return 1;   // "Other" goes last
            }
            if (b.equalsIgnoreCase(OTHER)) {
                return -1;  // "Other" goes last
            }
            return a.compareToIgnoreCase(b);  // otherwise normal alphabetical
        });
        return sortedReasons;
    }

    private static String getDocumentRequestEW(CaseData caseData, String accessKey) throws JsonProcessingException {
        String formattedNow = LocalDate.now().format(DateTimeFormatter.ofPattern(MONTH_STRING_DATE_FORMAT));

        InitialConsiderationData data = InitialConsiderationData.builder()
                .caseNumber(defaultIfEmpty(caseData.getEthosCaseReference(), null))

                // New values
                .issuesJurisdiction(defaultIfEmpty(caseData.getEtICJuridictionCodesInvalid(), null))
                .issuesJurCodesGiveDetails(defaultIfEmpty(caseData.getEtICInvalidDetails(), null))

                .hearingWithJudgeOrMembers(Optional.ofNullable(caseData.getEtICHearingListedAnswers())
                        .map(EtICHearingListedAnswers::getEtICIsHearingWithJudgeOrMembers).orElse(null))
                .hearingWithJudgeOrMembersReason(List.of(updateHearingWithJudgeOrMembersDetails(caseData)))
                .hearingWithJudgeOrMembersFurtherDetails(Optional.ofNullable(caseData.getEtICHearingListedAnswers())
                        .map(EtICHearingListedAnswers::getEtICIsHearingWithJudgeOrMembersFurtherDetails)
                        .orElse(null))

                .icCanProceed(defaultIfEmpty(caseData.getEtICCanProceed(), null))
                .udlEra(defaultIfEmpty(caseData.getEtICUnfairDismissalEra(), null))
                .hearingAlreadyListed(defaultIfEmpty(caseData.getEtICHearingAlreadyListed(), null))

                // Hearing Listed
                .hearingPostpone(hearingListedDetail(caseData,
                        EtICHearingListedAnswers::getEtICPostponeGiveDetails,
                        caseData.getEtICPostponeGiveDetails()))
                .hearingConvertF2f(hearingListedDetail(caseData,
                        EtICHearingListedAnswers::getEtICConvertF2fGiveDetails,
                        caseData.getEtICConvertF2fGiveDetails()))
                .hearingConvertFinal(hearingListedDetail(caseData,
                        EtICHearingListedAnswers::getEtICConvertPreliminaryGiveDetails,
                        caseData.getEtICConvertPreliminaryGiveDetails()))
                .hearingListed(hearingListedForDocument(caseData))
                .hearingExtend(Optional.ofNullable(caseData.getEtICHearingListedAnswers())
                        .map(EtICHearingListedAnswers::getEtICExtendDurationGiveDetails).orElse(null))
                .hearingOther(Optional.ofNullable(caseData.getEtICHearingListedAnswers())
                        .map(EtICHearingListedAnswers::getEtICOtherGiveDetails).orElse(null))
                .otherDirections(Optional.ofNullable(caseData.getEtICHearingListedAnswers())
                        .map(EtICHearingListedAnswers::getEtICHearingAnyOtherDirections).orElse(null))

                // Hearing NOT Listed
                .hearingNotListed(Optional.ofNullable(caseData.getEtICHearingNotListedListUpdated()).orElse(null))

                //video hearing
                .cvpHearingType(Optional.ofNullable(caseData.getEtICHearingNotListedSeekComments())
                        .map(EtICSeekComments::getEtICTypeOfCvpHearing).orElse(null))
                .cvpFinalDetails(Optional.ofNullable(caseData.getEtICHearingNotListedSeekComments())
                        .map(EtICSeekComments::getEtICFinalHearingDetails).orElse(null))
                .cvpPreliminaryDetails(Optional.ofNullable(caseData.getEtICHearingNotListedSeekComments())
                        .map(EtICSeekComments::getEtICPrelimHearingDetails).orElse(null))
                .cvpPreliminaryYesNo(Optional.ofNullable(caseData.getEtICHearingNotListedSeekComments())
                        .map(EtICSeekComments::getEtICPrelimHearingYesNo).orElse(null))

                //preliminary
                .preliminaryHearingType(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                        .map(EtICListForPreliminaryHearingUpdated::getEtICTypeOfPreliminaryHearing).orElse(null))
                .preliminaryHearingPurpose(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                .map(EtICListForPreliminaryHearingUpdated::getEtICPurposeOfPreliminaryHearing).orElse(null))
                .preliminaryHearingNotice(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                        .map(EtICListForPreliminaryHearingUpdated::getEtICGiveDetailsOfHearingNotice)
                                .orElse(null))
                .preliminaryHearingLength(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                        .map(EtICListForPreliminaryHearingUpdated::getEtICLengthOfPrelimHearing).orElse(null))
                .preliminaryHearingLengthType(Optional.ofNullable(
                                caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                        .map(EtICListForPreliminaryHearingUpdated::getPrelimHearingLengthNumType).orElse(null))
                .preliminaryHearingWithMembers(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                                .map(EtICListForPreliminaryHearingUpdated::getEtICIsPreliminaryHearingWithMembers)
                                .orElse(null))
                .preliminaryHearingWithMembersReason(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForPrelimHearingUpdated())
                                .map(EtICListForPreliminaryHearingUpdated::getEtICIsPreliminaryHearingWithMembersReason)
                                .orElse(null))
                //final
                .etICFinalHearingType(Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                        .map(EtICListForFinalHearingUpdated::getEtICTypeOfFinalHearing).orElse(null))
                .etICFinalHearingLength(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICLengthOfFinalHearing).orElse(null))
                .etICFinalHearingLengthType(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getFinalHearingLengthNumType).orElse(null))
                .etICFinalHearingIsEJSitAlone(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICFinalHearingIsEJSitAlone)
                                .orElse(null))

                .etICFinalHearingIsEJSitAloneReasonYes(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(reasons -> getSortedEJSitAloneReasons(
                                        caseData.getEtICHearingNotListedListForFinalHearingUpdated()
                                                .getEtICFinalHearingIsEJSitAloneReasonYes()))
                                .orElse(null))
                .etICFinalHearingIsEJSitAloneReasonYesOther(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICFinalHearingIsEJSitAloneReasonYesOther)
                                .orElse(null))

                .etICFinalHearingIsEJSitAloneReasonNo(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(reasons -> getSortedEJSitAloneReasons(
                                        caseData.getEtICHearingNotListedListForFinalHearingUpdated()
                                                .getEtICFinalHearingIsEJSitAloneReasonNo()))
                                .orElse(null))
                .etICFinalHearingIsEJSitAloneReasonNoOther(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICFinalHearingIsEJSitAloneReasonNoOther)
                                .orElse(null))

                .etICFinalHearingIsEJSitAloneFurtherDetails(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICFinalHearingIsEJSitAloneFurtherDetails)
                                .orElse(null))

                .etICNoLFinalHearingIsEJSitAloneReasonsJsa(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICNoLFinalHearingIsEJSitAloneReasonsJsa)
                                .orElse(null))
                .etICNoLFinalHearingIsEJSitAloneReasonsJsaOther(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICNoLFinalHearingIsEJSitAloneReasonsJsaOther)
                                .orElse(null))
                .etICNoLFinalHearingIsEJSitAloneReasonsMembers(
                        Collections.singletonList(Optional.ofNullable(
                                caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated::getEtICFinalHearingIsEJSitAloneReason)
                                .orElse(null)))
                .etICNoLFinalHearingIsEJSitAloneReasonsMembersOther(
                        Optional.ofNullable(caseData.getEtICHearingNotListedListForFinalHearingUpdated())
                                .map(EtICListForFinalHearingUpdated
                                        ::getEtICNoLFinalHearingIsEJSitAloneReasonsMembersOther)
                                .orElse(null))
                  .hearingNotListedOtherDirections(
                        defaultIfEmpty(caseData.getEtICHearingNotListedOtherDirections(), null))

                //udl
                .udlSitAlone(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcejSitAlone).orElse(null))
                .udlReasons(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlGiveReasons).orElse(null))
                .udlDisputeOnFacts(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlDisputeOnFacts).orElse(null))
                .udlLittleOrNoAgreement(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlLittleOrNoAgreement).orElse(null))
                .udlIssueOfLawArising(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlIssueOfLawArising).orElse(null))
                .udlViewsOfParties(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlViewsOfParties).orElse(null))
                .udlNoViewsExpressedByParties(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlNoViewsExpressedByParties).orElse(null))
                .udlConcurrentProceedings(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlConcurrentProceedings).orElse(null))
                .udlOther(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlOther).orElse(null))
                .udlHearingFormat(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlHearFormat).orElse(null))
                .udlCVPIssue(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlCvpIssue).orElse(null))
                .udlFinalF2FIssue(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcudlFinalF2FIssue).orElse(null))
                .udlCheckComplianceOrders(Optional.ofNullable(caseData.getEtICHearingNotListedUDLHearing())
                        .map(EtIcudlHearing::getEtIcbuCheckComplianceOrders).orElse(null))

                .hearingNotListedOtherDirections(
                        defaultIfEmpty(caseData.getEtICHearingNotListedAnyOtherDirections(), null))

                // Further Information
                .furtherInformation(getFurtherInformation(caseData.getEtICFurtherInformation()))

                .furtherInfoGiveDetails(Optional.ofNullable(caseData.getEtICFurtherInfoAnswers())
                        .map(EtICFurtherInfoAnswers::getEtICFurtherInformationGiveDetails).orElse(null))
                .furtherInfoTimeToComply(Optional.ofNullable(caseData.getEtICFurtherInfoAnswers())
                        .map(EtICFurtherInfoAnswers::getEtICFurtherInformationTimeToComply).orElse(null))

                .r27ClaimToBe(Optional.ofNullable(caseData.getEtInitialConsiderationRule27())
                        .map(EtInitialConsiderationRule27::getEtICRule27ClaimToBe).orElse(null))
                .r27WhichPart(Optional.ofNullable(caseData.getEtInitialConsiderationRule27())
                        .map(EtInitialConsiderationRule27::getEtICRule27WhichPart).orElse(null))
                .r27Direction(Optional.ofNullable(caseData.getEtInitialConsiderationRule27())
                        .map(EtInitialConsiderationRule27::getEtICRule27Direction).orElse(null))
                .r27DirectionReason(Optional.ofNullable(caseData.getEtInitialConsiderationRule27())
                        .map(EtInitialConsiderationRule27::getEtICRule27DirectionReason).orElse(null))
                .r27NumberOfDays(Optional.ofNullable(caseData.getEtInitialConsiderationRule27())
                        .map(EtInitialConsiderationRule27::getEtICRule27NumberOfDays).orElse(null))

                .r28ClaimToBe(Optional.ofNullable(caseData.getEtInitialConsiderationRule28())
                        .map(EtInitialConsiderationRule28::getEtICRule28ClaimToBe).orElse(null))
                .r28WhichPart(Optional.ofNullable(caseData.getEtInitialConsiderationRule28())
                        .map(EtInitialConsiderationRule28::getEtICRule28WhichPart).orElse(null))
                .r28DirectionReason(Optional.ofNullable(caseData.getEtInitialConsiderationRule28())
                        .map(EtInitialConsiderationRule28::getEtICRule28DirectionReason).orElse(null))
                .r28NumberOfDays(Optional.ofNullable(caseData.getEtInitialConsiderationRule28())
                        .map(EtInitialConsiderationRule28::getEtICRule28NumberOfDays).orElse(null))

                .furtherInfoAnyOtherDirections(
                        defaultIfEmpty(caseData.getEtICFurtherInformationHearingAnyOtherDirections(), null))

                // Backward Compatibility values
                .icReceiptET3FormIssues(defaultIfEmpty(caseData.getIcReceiptET3FormIssues(), null))
                .icRespondentsNameIdentityIssues(defaultIfEmpty(caseData.getIcRespondentsNameIdentityIssues(), null))
                .icJurisdictionCodeIssues(defaultIfEmpty(caseData.getIcJurisdictionCodeIssues(), null))
                .icApplicationIssues(defaultIfEmpty(caseData.getIcApplicationIssues(), null))
                .icEmployersContractClaimIssues(defaultIfEmpty(caseData.getIcEmployersContractClaimIssues(), null))
                .icClaimProspectIssues(defaultIfEmpty(caseData.getIcClaimProspectIssues(), null))
                .icListingIssues(defaultIfEmpty(caseData.getIcListingIssues(), null))
                .icDdaDisabilityIssues(defaultIfEmpty(caseData.getIcDdaDisabilityIssues(), null))
                .icOrderForFurtherInformation(defaultIfEmpty(caseData.getIcOrderForFurtherInformation(), null))
                .icOtherIssuesOrFinalOrders(defaultIfEmpty(caseData.getIcOtherIssuesOrFinalOrders(), null))
                // Common
                .icDateCompleted(defaultIfEmpty(caseData.getIcDateCompleted(), formattedNow))
                .icCompletedBy(defaultIfEmpty(caseData.getIcCompletedBy(), null))
                .build();
        retainActiveHearingBranch(caseData, data);

        InitialConsiderationDocument document = InitialConsiderationDocument.builder()
                .accessKey(accessKey)
                .outputName(IC_OUTPUT_NAME)
                .templateName(IC_SUMMARY_EW_TEMPLATE_NAME)
                .data(data).build();

        return OBJECT_MAPPER.writeValueAsString(document);
    }

    /**
     * The document shows either the listed-hearing section or the not-listed section.
     * Fields from the other section are left out so a previous Initial Consideration cannot be appended.
     */
    private static void retainActiveHearingBranch(CaseData caseData, InitialConsiderationData data) {
        if (YES.equals(caseData.getEtICHearingAlreadyListed())) {
            clearNotListedDocumentFields(data);
        } else {
            clearListedDocumentFields(data);
        }
    }

    private static void clearListedDocumentFields(InitialConsiderationData data) {
        data.setHearingPostpone(null);
        data.setHearingExtend(null);
        data.setHearingConvertFinal(null);
        data.setHearingConvertF2f(null);
        data.setHearingOther(null);
        data.setHearingListed(null);
        data.setHearingWithJudgeOrMembers(null);
        data.setHearingWithJudgeOrMembersReason(null);
        data.setHearingWithJsa(null);
        data.setHearingWithMembersLabel(null);
        data.setHearingWithMembers(null);
        data.setHearingWithJudgeOrMembersFurtherDetails(null);
        data.setOtherDirections(null);
    }

    private static void clearNotListedDocumentFields(InitialConsiderationData data) {
        data.setHearingNotListed(null);
        data.setCvpHearingType(null);
        data.setCvpFinalDetails(null);
        data.setCvpPreliminaryDetails(null);
        data.setCvpPreliminaryYesNo(null);
        data.setPreliminaryHearingType(null);
        data.setPreliminaryHearingPurpose(null);
        data.setPreliminaryHearingNotice(null);
        data.setPreliminaryHearingLength(null);
        data.setPreliminaryHearingLengthType(null);
        data.setPreliminaryHearingWithMembers(null);
        data.setPreliminaryHearingWithMembersReason(null);
        data.setHearingNotListedListAnyOtherDirections(null);
        data.setEtICFinalHearingType(null);
        data.setEtICTypeOfVideoHearingOrder(null);
        data.setEtICTypeOfF2fHearingOrder(null);
        data.setEtICHearingOrderBUCompliance(null);
        data.setEtICFinalHearingLength(null);
        data.setEtICFinalHearingLengthType(null);
        data.setEtICFinalHearingIsEJSitAlone(null);
        data.setEtICFinalHearingIsEJSitAloneReasonYes(null);
        data.setEtICFinalHearingIsEJSitAloneReasonYesOther(null);
        data.setEtICFinalHearingIsEJSitAloneReasonNo(null);
        data.setEtICFinalHearingIsEJSitAloneReasonNoOther(null);
        data.setEtICNoLFinalHearingIsEJSitAloneReasonsJsa(null);
        data.setEtICNoLFinalHearingIsEJSitAloneReasonsJsaOther(null);
        data.setEtICNoLFinalHearingIsEJSitAloneReasonsMembers(null);
        data.setEtICNoLFinalHearingIsEJSitAloneReasonsMembersOther(null);
        data.setEtICFinalHearingIsEJSitAloneFurtherDetails(null);
        data.setUdlSitAlone(null);
        data.setUdlReasons(null);
        data.setUdlDisputeOnFacts(null);
        data.setUdlLittleOrNoAgreement(null);
        data.setUdlIssueOfLawArising(null);
        data.setUdlViewsOfParties(null);
        data.setUdlNoViewsExpressedByParties(null);
        data.setUdlConcurrentProceedings(null);
        data.setUdlOther(null);
        data.setUdlHearingFormat(null);
        data.setUdlCVPIssue(null);
        data.setUdlFinalF2FIssue(null);
        data.setUdlCheckComplianceOrders(null);
        data.setHearingNotListedOtherDirections(null);
    }

    /**
     * Hearing-listed free text is stored on {@code etICHearingListedAnswers}. Older cases still have the same
     * text on the top-level case fields. Prefer the answers captured by the current event.
     */
    private static String hearingListedDetail(CaseData caseData,
                                              Function<EtICHearingListedAnswers, String> fromAnswers,
                                              String caseLevelValue) {
        String listedAnswer = Optional.ofNullable(caseData.getEtICHearingListedAnswers())
                .map(fromAnswers)
                .orElse(null);
        String preferred = defaultIfEmpty(listedAnswer, null);
        if (preferred != null) {
            return preferred;
        }
        return defaultIfEmpty(caseLevelValue, null);
    }

    /**
     * Scotland stores hearing-listed options as codes. England and Wales stores the display labels.
     * The document templates branch on the labels.
     */
    private static List<String> hearingListedForDocument(CaseData caseData) {
        List<String> selected = Optional.ofNullable(caseData.getEtICHearingListedAnswers())
                .map(EtICHearingListedAnswers::getEtICHearingListed)
                .orElseGet(Collections::emptyList);
        return selected.stream()
                .map(option -> option == null
                        ? null
                        : HEARING_LISTED_OPTION_LABELS.getOrDefault(option, option))
                .toList();
    }

    public static void addToDocumentCollection(CaseData caseData) {
        if (caseData.getEtInitialConsiderationDocument() == null) {
            return;
        }

        if (CollectionUtils.isEmpty(caseData.getDocumentCollection())) {
            caseData.setDocumentCollection(new ArrayList<>());
        }

        DocumentTypeItem documentTypeItem =
                DocumentHelper.createDocumentTypeItemFromTopLevel(caseData.getEtInitialConsiderationDocument(),
                        INITIAL_CONSIDERATION, INITIAL_CONSIDERATION, null);
        caseData.getDocumentCollection().add(documentTypeItem);
    }

    public static String updateHearingWithJudgeOrMembersDetails(CaseData caseData) {
        EtICHearingListedAnswers answers = caseData.getEtICHearingListedAnswers();
        if (answers == null || answers.getEtInitialConsiderationListedHearingType() == null) {
            return "";
        }

        String hearingType = answers.getEtInitialConsiderationListedHearingType();
        StringBuilder sb = new StringBuilder();

        if (PRELIMINARY_HEARING_CM.equals(hearingType)) {
            appendPreliminaryHearingDetails(sb, answers);
        } else {
            appendFinalOrOtherHearingDetails(sb, answers, FINAL_HEARING.equals(hearingType));
        }

        return sb.toString();
    }

    private static void appendPreliminaryHearingDetails(StringBuilder sb, EtICHearingListedAnswers answers) {
        if (JSA.equals(answers.getEtICIsHearingWithJudgeOrMembers())) {
            sb.append(JSA).append(SPACE_HYPHEN_SPACE)
                    .append(OTHER.equals(answers.getEtICIsHearingWithJsa())
                            ? answers.getEtICJsaCmPreliminaryHearingReasonOther()
                            : answers.getEtICIsHearingWithJsa());
        } else {
            sb.append(WITH_MEMBERS).append(SPACE_HYPHEN_SPACE)
                    .append(answers.getEtICIsHearingWithMembers());
        }
    }

    private static void appendFinalOrOtherHearingDetails(StringBuilder sb, EtICHearingListedAnswers answers,
                                                         boolean isFinalHearing) {
        addHearingJsaOrMembersReasonDetails(sb,
                getReasonDetails(answers),
                getOtherReason(answers, isFinalHearing));
    }

    private static void addHearingJsaOrMembersReasonDetails(StringBuilder sb,
                                                                 List<String> selectedReasons, String otherDetail) {
        if (selectedReasons == null || selectedReasons.isEmpty()) {
            return;
        }
        selectedReasons.forEach(r -> {
            if (OTHER.equals(r)) {
                sb.append(NEWLINE_WITH_HYPHEN);
                sb.append(OTHER);
                sb.append(NEWLINE);
                sb.append(DETAILS);
                sb.append(otherDetail);
                sb.append(NEWLINE);
            } else {
                sb.append(NEWLINE_WITH_HYPHEN);
                sb.append(r);
                sb.append(NEWLINE);
            }
        });
    }

    private static List<String> getReasonDetails(EtICHearingListedAnswers answers) {
        if (JSA.equals(answers.getEtICIsHearingWithJudgeOrMembers())) {
            return answers.getEtICIsFinalHearingWithJudgeOrMembersJsaReason();
        } else {
            return answers.getEtICIsFinalHearingWithJudgeOrMembersReason();
        }
    }

    private static String getOtherReason(EtICHearingListedAnswers answers, boolean isFinalHearing) {
        if (isFinalHearing) {
            if (JSA.equals(answers.getEtICIsHearingWithJudgeOrMembers())) {
                return answers.getEtICJsaFinalHearingReasonOther();
            } else {
                return answers.getEtICMembersFinalHearingReasonOther();
            }
        } else {
            if (JSA.equals(answers.getEtICIsHearingWithJudgeOrMembers())) {
                return answers.getEtICIsHearingWithJsaReasonOther();
            } else {
                return answers.getEtICIsHearingWithJudgeOrMembersReasonOther();
            }
        }
    }

    private static List<String> getFurtherInformation(List<String> icInformation) {
        List<String> furtherInformation = new ArrayList<>(Optional.ofNullable(icInformation)
                .orElse(Collections.emptyList()));
        if (furtherInformation.isEmpty()) {
            return Collections.emptyList();
        }

        if (furtherInformation.remove(ISSUE_RULE_28_NOTICE_AND_ORDER)
                || furtherInformation.remove(ISSUE_RULE_28_NOTICE_AND_ORDER_SC)) {
            furtherInformation.add(ISSUE_RULE_29_NOTICE_AND_ORDER);
        }
        if (furtherInformation.remove(ISSUE_RULE_27_NOTICE_AND_ORDER)
                || furtherInformation.remove(ISSUE_RULE_27_NOTICE_AND_ORDER_SC)) {
            furtherInformation.add(ISSUE_RULE_28_NOTICE_AND_ORDER);
        }

        return furtherInformation;
    }
}
