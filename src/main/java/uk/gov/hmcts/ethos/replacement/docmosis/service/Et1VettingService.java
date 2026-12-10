package uk.gov.hmcts.ethos.replacement.docmosis.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ecm.common.exceptions.DocumentManagementException;
import uk.gov.hmcts.ecm.common.model.helper.TribunalOffice;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicValueType;
import uk.gov.hmcts.et.common.model.ccd.Address;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.DocumentInfo;
import uk.gov.hmcts.et.common.model.ccd.items.DocumentTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.JurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.VettingJurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.AdditionalCaseInfoType;
import uk.gov.hmcts.et.common.model.ccd.types.ClaimantHearingPreference;
import uk.gov.hmcts.et.common.model.ccd.types.JurCodesType;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.et.common.model.ccd.types.VettingJurisdictionCodesType;
import uk.gov.hmcts.et.common.model.generic.BaseCaseData;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.JurisdictionCodeHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.service.referencedata.jpaservice.JpaVenueService;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.IntWrapper;

import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static com.google.common.base.Strings.isNullOrEmpty;
import static org.apache.commons.lang3.StringUtils.SPACE;
import static org.apache.commons.lang3.StringUtils.defaultIfEmpty;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.JurisdictionCodeConstants.JUR_CODE_CONCILIATION_TRACK_OP;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.JurisdictionCodeConstants.JUR_CODE_CONCILIATION_TRACK_SH;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.JurisdictionCodeConstants.JUR_CODE_CONCILIATION_TRACK_ST;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.JurisdictionCodeConstants.TRACK_NO;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.JurisdictionCodeConstants.TRACK_OPEN;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.JurisdictionCodeConstants.TRACK_SHORT;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.JurisdictionCodeConstants.TRACK_STANDARD;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.ClaimantHearingPreferencesValidator.VIDEO_PREFERENCE;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.ACAS_DOC_TYPE;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.BEFORE_LABEL_ACAS;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.BEFORE_LABEL_ACAS_OPEN_TAB;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.BEFORE_LABEL_ADDITIONAL_CLAIMANTS;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.BEFORE_LABEL_ET1;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.BEFORE_LABEL_ET1_ATTACHMENT;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.BEFORE_LABEL_TEMPLATE;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.CLAIMANT_AND_RESPONDENT_ADDRESSES;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.CLAIMANT_AND_RESPONDENT_ADDRESSES_WITHOUT_WORK_ADDRESS;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.CLAIMANT_DETAILS_COMPANY;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.CLAIMANT_DETAILS_PERSON;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.COMPANY;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.DOCGEN_ERROR;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.ERA_ASSESSMENT_HEADER;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.ERROR_EXISTING_JUR_CODE;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.ERROR_SELECTED_JUR_CODE;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.ET1_ATTACHMENT_DOC_TYPE;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.ET1_DOC_TYPE;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.FIVE_ACAS_DOC_TYPE_ITEMS_COUNT;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.JUR_CODE_HTML;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.ONE_RESPONDENT_COUNT;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.RESPONDENT_ACAS_DETAILS;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.RESPONDENT_ACAS_DETAILS_WITH_ERA;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.RESPONDENT_DETAILS;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.TRACK_ALLOCATION_HTML;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.TRIBUNAL_ENGLAND;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.TRIBUNAL_LOCATION_LABEL;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.TRIBUNAL_OFFICE_LOCATION;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.TRIBUNAL_SCOTLAND;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Helper.addressIsEmpty;
import static uk.gov.hmcts.ethos.replacement.docmosis.service.EmploymentRightsActService.NOT_APPLICABLE;

@Slf4j
@Service
@RequiredArgsConstructor
public class Et1VettingService {

    public static final String ADDRESS_NOT_ENTERED = "Address not entered";

    private final TornadoService tornadoService;
    private final JpaVenueService jpaVenueService;
    private final EmploymentRightsActService employmentRightsActService;

    /**
     * Update et1VettingBeforeYouStart.
     * @param caseDetails Get caseId and Update caseData
     */
    public void initialiseEt1Vetting(CaseDetails caseDetails) {
        CaseData caseData = caseDetails.getCaseData();
        caseData.setEt1VettingBeforeYouStart(initialBeforeYouStart(caseDetails, null));
        caseData.setEt1VettingClaimantDetailsMarkUp(getInitialClaimantDetailsMarkUp(caseData));
        caseData.setEt1VettingRespondentDetailsMarkUp(initialRespondentDetailsMarkUp(caseData));
        populateRespondentAcasDetailsMarkUp(caseData, caseData);
        populateEraAssessmentMarkUp(caseData, caseData);
        initialEt1ReasonableAdjustments(caseData, caseData);
    }

    public void initialiseMultipleEt1Vetting(MultipleData multipleData, CaseDetails leadCaseDetails,
                                             String multipleCaseId) {
        CaseData leadCaseData = leadCaseDetails.getCaseData();
        multipleData.setEt1VettingBeforeYouStart(initialBeforeYouStart(leadCaseDetails, multipleCaseId));
        multipleData.setEt1VettingClaimantDetailsMarkUp(getInitialClaimantDetailsMarkUp(leadCaseData));
        multipleData.setEt1VettingRespondentDetailsMarkUp(initialRespondentDetailsMarkUp(leadCaseData));
        populateRespondentAcasDetailsMarkUp(leadCaseData, multipleData);
        populateEraAssessmentMarkUp(leadCaseData, multipleData);
        initialEt1ReasonableAdjustments(leadCaseData, multipleData);
        initialEt1VideoHearing(leadCaseData, multipleData);
        List<JurCodesTypeItem> jurCodesCollection = leadCaseData.getJurCodesCollection();
        if (jurCodesCollection != null) {
            multipleData.setExistingJurisdictionCodes(generateJurisdictionCodesHtml(jurCodesCollection));
        }
    }

    private static void initialEt1ReasonableAdjustments(CaseData sourceCaseData, BaseCaseData targetCaseData) {
        ClaimantHearingPreference hearingPreference = sourceCaseData.getClaimantHearingPreference();
        Optional.ofNullable(hearingPreference)
                .map(ClaimantHearingPreference::getReasonableAdjustments)
                .ifPresent(reasonableAdjustment -> {
                    targetCaseData.setEt1ReasonableAdjustmentsQuestion(YES.equals(reasonableAdjustment) ? YES : NO);
                    targetCaseData.setEt1ReasonableAdjustmentsTextArea(
                            hearingPreference.getReasonableAdjustmentsDetail());
                });
    }

    private static void initialEt1VideoHearing(CaseData sourceCaseData, BaseCaseData targetCaseData) {
        ClaimantHearingPreference hearingPreference = sourceCaseData.getClaimantHearingPreference();
        if (hearingPreference == null || CollectionUtils.isEmpty(hearingPreference.getHearingPreferences())) {
            return;
        }
        boolean canAttendVideo = hearingPreference.getHearingPreferences().stream()
                .anyMatch(VIDEO_PREFERENCE::equalsIgnoreCase);
        targetCaseData.setEt1VideoHearingQuestion(canAttendVideo ? YES : NO);
        targetCaseData.setEt1VideoHearingTextArea(canAttendVideo ? null : hearingPreference.getHearingAssistance());
    }

    /**
     * This method populates the hearing venue. The office is determined from the previous screen where the user
     * picks the tribunal office the case should be listed in. If they choose a different office to the current one,
     * they should see the venues for that office
     * @param caseData holds all the casedata
     */
    public void populateHearingVenue(CaseData caseData) {
        populateHearingVenue(caseData, caseData.getSuggestedHearingVenues());
    }

    public void populateHearingVenue(BaseCaseData vettingData, DynamicFixedListType existingSuggestedVenues) {
        if (DynamicFixedListType.getSelectedLabel(vettingData.getRegionalOfficeList()).isPresent()) {
            vettingData.setEt1TribunalRegion(vettingData.getRegionalOfficeList().getSelectedLabel());
        } else {
            vettingData.setEt1TribunalRegion(vettingData.getManagingOffice());
        }
        vettingData.setEt1HearingVenues(getHearingVenuesList(vettingData.getEt1TribunalRegion()));
        if (existingSuggestedVenues != null
                && existingSuggestedVenues.getValue() != null
                && vettingData.getEt1HearingVenues()
                .isValidCodeForList(existingSuggestedVenues.getValue().getCode())) {
            vettingData.getEt1HearingVenues().setValue(existingSuggestedVenues.getValue());
        }
    }

    public void clearEt1FieldsFromCaseData(BaseCaseData caseData) {
        caseData.setEt1VettingBeforeYouStart(null);
        caseData.setEt1VettingRespondentDetailsMarkUp(null);
        caseData.setEt1VettingRespondentAcasDetails1(null);
        caseData.setEt1VettingRespondentAcasDetails2(null);
        caseData.setEt1VettingRespondentAcasDetails3(null);
        caseData.setEt1VettingRespondentAcasDetails4(null);
        caseData.setEt1VettingRespondentAcasDetails5(null);
        caseData.setEt1VettingRespondentAcasDetails6(null);
        caseData.setExistingJurisdictionCodes(null);
        caseData.setEt1VettingClaimantDetailsMarkUp(null);
        caseData.setTrackAllocation(null);
        caseData.setEt1AddressDetails(null);
        if (caseData instanceof CaseData singleCaseData) {
            singleCaseData.setTribunalCorrespondenceAddress(null);
        }
        caseData.setRegionalOffice(null);
        caseData.setEt1VettingEraAssessmentMarkUp(null);
    }

    /**
     * Populates hearing venues for suggestedHearingVenues from the managing office.
     * @param caseData data on the case.
     */
    public void populateSuggestedHearingVenues(CaseData caseData) {
        DynamicFixedListType hearingVenuesList = getHearingVenuesList(caseData.getManagingOffice());
        DynamicFixedListType suggestedHearingVenues = caseData.getSuggestedHearingVenues();
        if (suggestedHearingVenues != null) {
            hearingVenuesList.setValue(suggestedHearingVenues.getValue());
        }
        caseData.setSuggestedHearingVenues(hearingVenuesList);
    }

    /**
     * Prepare wordings to be displayed in et1VettingBeforeYouStart.
     * Check an uploaded document in documentCollection
     *  For ET1 form
     *  - get and display ET1 form
     *  For Acas cert
     *  - get and count the number of Acas certs
     *  - if 0 Acas certs, hide the Acas link
     *  - if 1-5 Acas cert(s), display one or multi Acas link(s)
     *  - if 6 or more Acas certs, display a link to case doc tab
     * @param caseDetails Get caseId and documentCollection
     * @return et1VettingBeforeYouStart
     */
    private String initialBeforeYouStart(CaseDetails caseDetails, String multipleCaseId) {

        String et1Display = "";
        String acasDisplay = "";
        String et1Attachment = "";
        IntWrapper acasCount = new IntWrapper(0);

        List<DocumentTypeItem> documentCollection = caseDetails.getCaseData().getDocumentCollection();
        if (documentCollection != null) {
            et1Display = documentCollection
                    .stream()
                    .filter(d -> defaultIfEmpty(d.getValue().getTypeOfDocument(), "")
                            .equals(ET1_DOC_TYPE))
                    .map(d -> String.format(BEFORE_LABEL_ET1, createDocLinkBinary(d)))
                    .collect(Collectors.joining());
            acasDisplay = documentCollection
                    .stream()
                    .filter(d -> defaultIfEmpty(d.getValue().getTypeOfDocument(), "")
                            .equals(ACAS_DOC_TYPE))
                    .map(d -> String.format(
                             BEFORE_LABEL_ACAS, createDocLinkBinary(d), acasCount.incrementAndReturnValue()))
                    .collect(Collectors.joining());
            et1Attachment = documentCollection
                    .stream()
                    .filter(d -> defaultIfEmpty(d.getValue().getTypeOfDocument(), "")
                            .equals(ET1_ATTACHMENT_DOC_TYPE))
                    .map(d -> String.format(BEFORE_LABEL_ET1_ATTACHMENT,
                            createDocLinkBinary(d), d.getValue().getUploadedDocument().getDocumentFilename()))
                    .collect(Collectors.joining());
        }

        if (acasCount.getValue() > FIVE_ACAS_DOC_TYPE_ITEMS_COUNT) {
            acasDisplay = String.format(BEFORE_LABEL_ACAS_OPEN_TAB, caseDetails.getCaseId());
        }

        String baseMarkup = String.format(BEFORE_LABEL_TEMPLATE, et1Display, acasDisplay, et1Attachment);
        if (!isNullOrEmpty(multipleCaseId)) {
            return baseMarkup + String.format(BEFORE_LABEL_ADDITIONAL_CLAIMANTS, multipleCaseId);
        }
        return baseMarkup;
    }

    private String createDocLinkBinary(DocumentTypeItem documentTypeItem) {
        String documentBinaryUrl = documentTypeItem.getValue().getUploadedDocument().getDocumentBinaryUrl();
        return documentBinaryUrl.substring(documentBinaryUrl.indexOf("/documents/"));
    }

    /**
     * Prepare wordings to be displayed in et1VettingClaimantDetailsMarkUp
     * for the type of current claimant, i.e., Person or Company.
     * @param caseData Get ClaimantIndType and ClaimantType
     * @return et1VettingClaimantDetailsMarkUp
     */
    private String getInitialClaimantDetailsMarkUp(CaseData caseData) {
        if (COMPANY.equals(caseData.getClaimantTypeOfClaimant())) {
            return String.format(CLAIMANT_DETAILS_COMPANY,
                caseData.getClaimantCompany() != null
                    ? caseData.getClaimantCompany()
                    : "Company name not specified.",
                toAddressWithTab(caseData.getClaimantType().getClaimantAddressUK()));
        }

        if (caseData.getClaimantIndType() == null) {
            return String.format(CLAIMANT_DETAILS_PERSON, "Name not specified.",
                toAddressWithTab(caseData.getClaimantType().getClaimantAddressUK()));
        }

        String firstName = defaultIfEmpty(caseData.getClaimantIndType().getClaimantFirstNames(), "");
        String lastName = defaultIfEmpty(caseData.getClaimantIndType().getClaimantLastName(), "");
        String fullName = (firstName + " " + lastName).trim();
        return String.format(CLAIMANT_DETAILS_PERSON,
            fullName.isEmpty() ? "Name not specified." : fullName,
            toAddressWithTab(caseData.getClaimantType().getClaimantAddressUK()));
    }

    /**
     * Prepare wordings to be displayed in et1VettingRespondentDetailsMarkUp.
     * @param caseData Get RespondentCollection
     * @return et1VettingRespondentDetailsMarkUp
     */
    private String initialRespondentDetailsMarkUp(CaseData caseData) {
        if (CollectionUtils.isEmpty(caseData.getRespondentCollection())) {
            return "";
        }
        if (caseData.getRespondentCollection().size() == ONE_RESPONDENT_COUNT) {
            RespondentSumType respondentSumType = caseData.getRespondentCollection().getFirst().getValue();
            return String.format(RESPONDENT_DETAILS, "",
                    respondentSumType.getRespondentName(),
                    toAddressWithTab(respondentSumType.getRespondentAddress()));
        } else {
            IntWrapper count = new IntWrapper(0);
            return caseData.getRespondentCollection()
                    .stream()
                    .map(r -> String.format(RESPONDENT_DETAILS,
                            count.incrementAndReturnValue(),
                            r.getValue().getRespondentName(),
                            toAddressWithTab(r.getValue().getRespondentAddress())))
                    .collect(Collectors.joining());
        }
    }

    private void populateRespondentAcasDetailsMarkUp(CaseData sourceCaseData, BaseCaseData targetCaseData) {
        List<RespondentSumTypeItem> respondentList = sourceCaseData.getRespondentCollection();
        if (CollectionUtils.isEmpty(respondentList)) {
            return;
        }
        int count = Math.min(respondentList.size(), 6);
        IntStream.range(0, count).forEach(idx -> {
            RespondentSumType respondent = respondentList.get(idx).getValue();
            int respondentNumber = idx + 1;
            String markUp = generateRespondentAndAcasDetails(sourceCaseData, respondent, respondentNumber);
            setRespondentAcasDetailsMarkUp(targetCaseData, respondentNumber, markUp);
        });
    }

    private void setRespondentAcasDetailsMarkUp(BaseCaseData caseData, int respondentNumber, String markUp) {
        switch (respondentNumber) {
            case 1:
                caseData.setEt1VettingRespondentAcasDetails1(markUp);
                break;
            case 2:
                caseData.setEt1VettingRespondentAcasDetails2(markUp);
                break;
            case 3:
                caseData.setEt1VettingRespondentAcasDetails3(markUp);
                break;
            case 4:
                caseData.setEt1VettingRespondentAcasDetails4(markUp);
                break;
            case 5:
                caseData.setEt1VettingRespondentAcasDetails5(markUp);
                break;
            case 6:
                caseData.setEt1VettingRespondentAcasDetails6(markUp);
                break;
            default:
                break;
        }
    }

    private String generateRespondentAndAcasDetails(CaseData caseData, RespondentSumType respondent,
                                                    int respondentNumber) {
        if (caseData == null || respondent == null) {
            return "";
        }

        String acasStatus = respondent.getRespondentAcas() == null
            ? "No certificate provided."
            : String.format("%s", respondent.getRespondentAcas());

        if (!employmentRightsActService.isEraOctober2026(caseData)) {
            log.info("ERA October 2026 feature is not enabled or case is submitted before ERA date.");
            return String.format(RESPONDENT_ACAS_DETAILS, respondentNumber, respondent.getRespondentName(),
                toAddressWithTab(respondent.getRespondentAddress()), acasStatus);
        }
        log.info("ERA October 2026 feature is enabled and case is submitted on or after ERA date.");

        String dateOfLastEvent = getDateOfLastEvent(caseData);
        String acasReceiptDate = respondent.getAcasCertificateReceiptDate();
        String acasIssueDate = respondent.getAcasCertificateIssueDate();
        String receiptDate = caseData.getReceiptDate();
        String limitationDate = calculateLimitationDate(dateOfLastEvent, acasReceiptDate, acasIssueDate);

        String effectiveElapsedTime = calculateEffectiveElapsedTime(receiptDate, dateOfLastEvent,
                acasReceiptDate, acasIssueDate);

        return String.format(RESPONDENT_ACAS_DETAILS_WITH_ERA, respondentNumber, respondent.getRespondentName(),
            toAddressWithTab(respondent.getRespondentAddress()), acasStatus,
            formatDisplayDate(dateOfLastEvent),
            formatDisplayDate(acasReceiptDate),
            formatDisplayDate(acasIssueDate),
            formatDisplayDate(limitationDate),
            formatDisplayDate(receiptDate),
            effectiveElapsedTime != null ? effectiveElapsedTime : "Not calculated");
    }

    private String getDateOfLastEvent(CaseData caseData) {
        if (caseData == null) {
            return null;
        }
        if (caseData.getClaimantOtherType() != null
                && !isNullOrEmpty(caseData.getClaimantOtherType().getDateOfLastEvent())) {
            return caseData.getClaimantOtherType().getDateOfLastEvent();
        }
        return null;
    }

    private static LocalDate calculateOriginalLimitationDate(LocalDate dateOfLastEvent) {
        return dateOfLastEvent.plusMonths(6).minusDays(1);
    }

    /**
     * Populates the ERA Limitation Assessment Markdown panel and sets the default response state for et1VettingEra.
     *
     * <p>If the claim is submitted before 1st October 2026 or the ERA feature flag is disabled,
     * {@code et1VettingEra} is set to "Not applicable" and the ERA assessment markdown is set to {@code null}.
     *
     * <p>If the ERA feature is active, each respondent's Effective Elapsed Time is evaluated.
     * A respondent is listed only when their ET1 is outside the pre-ERA three-month limitation period, including a
     * valid Acas extension, and their effective elapsed time exceeds three months. If at least one respondent meets
     * these conditions, the markdown panel is populated listing the triggering respondent(s) and their effective
     * elapsed time.
     * In this case, {@code et1VettingEra} is reset to {@code null} if unselected or previously "Not applicable",
     * requiring mandatory selection by the caseworker.
     *
     * <p>If no respondents fall within the 3 to 6 month window, {@code et1VettingEra} defaults to "Not applicable"
     * and the markdown panel is set to {@code null}.
     *
     * @param sourceCaseData the case data containing claim and respondent details
     * @param targetCaseData the target case or multiple data to populate
     */
    private void populateEraAssessmentMarkUp(CaseData sourceCaseData, BaseCaseData targetCaseData) {
        if (!employmentRightsActService.isEraOctober2026(sourceCaseData)) {
            targetCaseData.setEt1VettingEra(NOT_APPLICABLE);
            targetCaseData.setEt1VettingEraAssessmentMarkUp(null);
            return;
        }

        List<RespondentSumTypeItem> respondentList = sourceCaseData.getRespondentCollection();
        if (CollectionUtils.isEmpty(respondentList)) {
            targetCaseData.setEt1VettingEra(NOT_APPLICABLE);
            targetCaseData.setEt1VettingEraAssessmentMarkUp(null);
            return;
        }

        String dateOfLastEvent = getDateOfLastEvent(sourceCaseData);
        String receiptDate = sourceCaseData.getReceiptDate();
        if (isNullOrEmpty(dateOfLastEvent) || isNullOrEmpty(receiptDate)) {
            targetCaseData.setEt1VettingEra(NOT_APPLICABLE);
            targetCaseData.setEt1VettingEraAssessmentMarkUp(null);
            return;
        }

        int count = Math.min(respondentList.size(), 6);
        StringBuilder triggeringRespondents = new StringBuilder();

        for (int idx = 0; idx < count; idx++) {
            RespondentSumType respondent = respondentList.get(idx).getValue();
            int respondentNumber = idx + 1;
            String acasReceiptDate = respondent.getAcasCertificateReceiptDate();
            String acasIssueDate = respondent.getAcasCertificateIssueDate();

            Period period = calculateEffectiveElapsedPeriod(receiptDate, dateOfLastEvent,
                acasReceiptDate, acasIssueDate);
            if (period != null && isMoreThan3Months(period)
                    && !isWithinPreEraLimitationPeriod(receiptDate, dateOfLastEvent,
                    acasReceiptDate, acasIssueDate)) {
                String elapsedTimeStr = formatPeriod(period.getYears() * 12 + period.getMonths(), period.getDays());
                triggeringRespondents.append(String.format("• Respondent %d - %s%n%n", respondentNumber,
                    elapsedTimeStr));
            }
        }

        if (!triggeringRespondents.isEmpty()) {
            String markUp = ERA_ASSESSMENT_HEADER + triggeringRespondents;
            targetCaseData.setEt1VettingEraAssessmentMarkUp(markUp);
            if (isNullOrEmpty(targetCaseData.getEt1VettingEra())
                    || NOT_APPLICABLE.equals(targetCaseData.getEt1VettingEra())) {
                targetCaseData.setEt1VettingEra(null);
            }
        } else {
            targetCaseData.setEt1VettingEraAssessmentMarkUp(null);
            targetCaseData.setEt1VettingEra(NOT_APPLICABLE);
        }
    }

    private static boolean isMoreThan3Months(Period period) {
        int totalMonths = period.getYears() * 12 + period.getMonths();
        int totalDays = period.getDays();
        return totalMonths > 3 || (totalMonths == 3 && totalDays > 0);
    }

    private static boolean isWithinPreEraLimitationPeriod(String receiptDateStr, String dateOfLastEventStr,
                                                           String acasReceiptDateStr, String acasIssueDateStr) {
        try {
            LocalDate receiptDate = LocalDate.parse(receiptDateStr);
            LocalDate dateOfLastEvent = LocalDate.parse(dateOfLastEventStr);
            LocalDate limitationDate = dateOfLastEvent.plusMonths(3).minusDays(1);

            if (!isNullOrEmpty(acasReceiptDateStr) && !isNullOrEmpty(acasIssueDateStr)) {
                LocalDate acasReceiptDate = LocalDate.parse(acasReceiptDateStr);
                LocalDate acasIssueDate = LocalDate.parse(acasIssueDateStr);
                if (!acasReceiptDate.isAfter(limitationDate) && !acasIssueDate.isBefore(acasReceiptDate)) {
                    limitationDate = limitationDate.isAfter(acasIssueDate.plusMonths(1))
                            ? limitationDate : acasIssueDate.plusMonths(1);
                }
            }
            return !receiptDate.isAfter(limitationDate);
        } catch (Exception e) {
            log.error("Error calculating pre-ERA limitation date", e);
            return false;
        }
    }

    private static String calculateLimitationDate(String dateOfLastEventStr, String acasReceiptDateStr,
                                                   String acasIssueDateStr) {
        if (isNullOrEmpty(dateOfLastEventStr)) {
            return null;
        }
        try {
            LocalDate limitationDate = calculateOriginalLimitationDate(LocalDate.parse(dateOfLastEventStr));
            if (isNullOrEmpty(acasReceiptDateStr) || isNullOrEmpty(acasIssueDateStr)) {
                return limitationDate.toString();
            }

            LocalDate acasReceiptDate = LocalDate.parse(acasReceiptDateStr);
            LocalDate acasIssueDate = LocalDate.parse(acasIssueDateStr);
            if (!acasReceiptDate.isAfter(limitationDate) && !acasIssueDate.isBefore(acasReceiptDate)) {
                LocalDate acasExtensionDate = acasIssueDate.plusMonths(1);
                if (acasExtensionDate.isAfter(limitationDate)) {
                    limitationDate = acasExtensionDate;
                }
            }
            return limitationDate.toString();
        } catch (Exception e) {
            log.error("Error calculating limitation date", e);
            return null;
        }
    }

    /**
     * Calculates the Effective Elapsed Period between the Date of Last Event and the ET1 Receipt Date,
     * adjusted for an in-time Acas Early Conciliation period.
     */
    public static Period calculateEffectiveElapsedPeriod(String receiptDateStr, String dateOfLastEventStr,
                                                         String acasReceiptDateStr, String acasIssueDateStr) {
        if (isNullOrEmpty(receiptDateStr) || isNullOrEmpty(dateOfLastEventStr)) {
            return null;
        }
        try {
            LocalDate receiptDate = LocalDate.parse(receiptDateStr);
            LocalDate dateOfLastEvent = LocalDate.parse(dateOfLastEventStr);

            long acasDays = 0;
            if (!isNullOrEmpty(acasReceiptDateStr) && !isNullOrEmpty(acasIssueDateStr)) {
                LocalDate acasReceiptDate = LocalDate.parse(acasReceiptDateStr);
                LocalDate acasIssueDate = LocalDate.parse(acasIssueDateStr);
                LocalDate originalLimitationDate = calculateOriginalLimitationDate(dateOfLastEvent);
                if (!acasReceiptDate.isAfter(originalLimitationDate)) {
                    if (acasReceiptDate.equals(acasIssueDate)) {
                        acasDays = 1;
                    } else if (acasIssueDate.isAfter(acasReceiptDate)) {
                        acasDays = ChronoUnit.DAYS.between(acasReceiptDate, acasIssueDate);
                    }
                }
            }

            LocalDate adjustedReceiptDate = receiptDate.minusDays(acasDays);
            if (adjustedReceiptDate.isBefore(dateOfLastEvent)) {
                return Period.ZERO;
            }

            return Period.between(dateOfLastEvent, adjustedReceiptDate).plusDays(1);
        } catch (Exception e) {
            log.error("Error calculating effective elapsed period", e);
            return null;
        }
    }

    /**
     * Calculates the Effective Elapsed Time between the Date of Last Event and the ET1 Receipt Date,
     * adjusted for any Acas Early Conciliation period.
     *
     * <p>The formula applied is:
     * <pre>
     * Effective Elapsed Time = (ET1 Receipt Date - Date of Last Event)
     *                          - (Date Acas Certificate Issued - Date Received by Acas)
     * </pre>
     *
     * <p>Calendar dates are used for period calculations rather than fixed day-to-month conversions.
     * The Acas period is deducted only when both certificate dates are present and the Acas receipt date is on or
     * before the original limitation date, at the end of the six-month period beginning on the Date of Last Event.
     * If the Acas receipt date and
     * issue date are the same, the Acas conciliation period is treated as 1 day.
     *
     * @param receiptDateStr the ET1 receipt date (YYYY-MM-DD format)
     * @param dateOfLastEventStr the date of the last event (YYYY-MM-DD format)
     * @param acasReceiptDateStr the date conciliation request was received by Acas (YYYY-MM-DD format, optional)
     * @param acasIssueDateStr the date Acas certificate was issued (YYYY-MM-DD format, optional)
     * @return a formatted string representing the effective elapsed time (e.g. "4 months", "2 months 20 days",
     *         "15 days", "0 days"), or {@code null} if required dates are missing or invalid
     */
    public static String calculateEffectiveElapsedTime(String receiptDateStr, String dateOfLastEventStr,
                                                       String acasReceiptDateStr, String acasIssueDateStr) {
        Period period = calculateEffectiveElapsedPeriod(receiptDateStr, dateOfLastEventStr,
                acasReceiptDateStr, acasIssueDateStr);
        if (period == null) {
            return null;
        }
        int months = (period.getYears() * 12) + period.getMonths();
        int days = period.getDays();
        return formatPeriod(months, days);
    }

    private static String formatPeriod(int months, int days) {
        if (months == 0 && days == 0) {
            return "0 days";
        }
        StringBuilder sb = new StringBuilder();
        if (months > 0) {
            sb.append(months).append(months == 1 ? " month" : " months");
        }
        if (days > 0) {
            if (months > 0) {
                sb.append(SPACE);
            }
            sb.append(days).append(days == 1 ? " day" : " days");
        }
        return sb.toString();
    }

    private String formatDisplayDate(String dateStr) {
        if (isNullOrEmpty(dateStr)) {
            return "-";
        }
        try {
            LocalDate date = LocalDate.parse(dateStr);
            return date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        } catch (Exception e) {
            return dateStr;
        }
    }

    /**
     * Generate the Existing Jurisdiction Code list in HTML.
     */
    public String generateJurisdictionCodesHtml(List<JurCodesTypeItem> jurisdictionCodes) {
        StringBuilder sb = new StringBuilder();
        for (JurCodesTypeItem codeItem : jurisdictionCodes) {
            JurisdictionCodeHelper.populateCodeNameAndDescriptionHtml(
                    sb, codeItem.getValue().getJuridictionCodesList());
        }
        return String.format(JUR_CODE_HTML, sb);
    }

    /**
     * Validates the jurisdiction codes added by the caseworker in the vettingJurisdictionCodeCollection
     * to ensure that existing codes cannot be re-added and that each code is unique, with no duplicate entries.
     *
     * @return a list of validation errors
     */
    public List<String> validateJurisdictionCodes(CaseData caseData) {
        return validateJurisdictionCodes(caseData, caseData.getJurCodesCollection());
    }

    public List<String> validateJurisdictionCodes(BaseCaseData vettingData,
                                                  List<JurCodesTypeItem> existingJurCodes) {
        List<String> errors = new ArrayList<>();
        List<VettingJurCodesTypeItem> jurisdictionCodesList = vettingData.getVettingJurisdictionCodeCollection();

        if (CollectionUtils.isNotEmpty(jurisdictionCodesList)) {
            if (CollectionUtils.isNotEmpty(existingJurCodes)) {
                List<String> existingCodes = existingJurCodes.stream()
                        .map(existingCode -> existingCode.getValue().getJuridictionCodesList())
                        .toList();

                jurisdictionCodesList.stream()
                        .filter(codesTypeItem -> existingCodes.contains(
                                codesTypeItem.getValue().getEt1VettingJurCodeList()))
                        .forEach(item -> errors.add(String.format(ERROR_EXISTING_JUR_CODE,
                                item.getValue().getEt1VettingJurCodeList())));
            }

            List<String> et1VettingCodeList = jurisdictionCodesList.stream()
                    .map(item -> item.getValue().getEt1VettingJurCodeList())
                    .toList();
            et1VettingCodeList.stream()
                    .filter(code -> Collections.frequency(et1VettingCodeList, code) > 1)
                    .collect(Collectors.toSet())
                    .forEach(code -> errors.add(String.format(ERROR_SELECTED_JUR_CODE, code)));
        }

        return errors;
    }

    /**
     * Add the jurisdiction codes that have been added by the caseworker to jurCodesCollection.
     * Set the Track Allocation field which default the longest track for a claim based on the jurisdiction codes
     */
    public String populateEt1TrackAllocationHtml(CaseData caseData) {
        if (CollectionUtils.isNotEmpty(caseData.getVettingJurisdictionCodeCollection())) {
            caseData.getVettingJurisdictionCodeCollection()
                    .forEach(codeItem -> addJurCodeToExistingCollection(caseData, codeItem.getValue()));
        }

        return computeTrackAllocationHtml(caseData, caseData.getJurCodesCollection().stream()
                .map(item -> item.getValue().getJuridictionCodesList())
                .toList());
    }

    public String populateEt1TrackAllocationHtml(BaseCaseData vettingData,
                                                 List<JurCodesTypeItem> existingJurCodes) {
        List<String> combinedCodes = new ArrayList<>();
        if (CollectionUtils.isNotEmpty(existingJurCodes)) {
            existingJurCodes.stream()
                    .map(item -> item.getValue().getJuridictionCodesList())
                    .forEach(combinedCodes::add);
        }
        if (CollectionUtils.isNotEmpty(vettingData.getVettingJurisdictionCodeCollection())) {
            vettingData.getVettingJurisdictionCodeCollection().stream()
                    .map(item -> item.getValue().getEt1VettingJurCodeList())
                    .forEach(combinedCodes::add);
        }
        return computeTrackAllocationHtml(vettingData, combinedCodes);
    }

    private String computeTrackAllocationHtml(BaseCaseData vettingData, List<String> codes) {
        if (codes.stream().anyMatch(JUR_CODE_CONCILIATION_TRACK_OP::contains)) {
            vettingData.setTrackType(TRACK_OPEN);
            return String.format(TRACK_ALLOCATION_HTML, TRACK_OPEN);
        } else if (codes.stream().anyMatch(JUR_CODE_CONCILIATION_TRACK_ST::contains)) {
            vettingData.setTrackType(TRACK_STANDARD);
            return String.format(TRACK_ALLOCATION_HTML, TRACK_STANDARD);
        } else if (codes.stream().anyMatch(JUR_CODE_CONCILIATION_TRACK_SH::contains)) {
            vettingData.setTrackType(TRACK_SHORT);
            return String.format(TRACK_ALLOCATION_HTML, TRACK_SHORT);
        } else {
            vettingData.setTrackType(TRACK_NO);
            return String.format(TRACK_ALLOCATION_HTML, TRACK_NO);
        }
    }

    /**
     * Populates tribunal office location and regional office label/list based on managing office location.
     */
    public void populateTribunalOfficeFields(BaseCaseData caseData) {
        String managingOffice = caseData.getManagingOffice();
        String tribunalLocation = TribunalOffice.isScotlandOffice(managingOffice)
            ? TRIBUNAL_SCOTLAND : TRIBUNAL_ENGLAND;
        caseData.setTribunalAndOfficeLocation(String
            .format(TRIBUNAL_OFFICE_LOCATION, tribunalLocation, managingOffice));
        caseData.setRegionalOffice(String.format(TRIBUNAL_LOCATION_LABEL, tribunalLocation));
        caseData.setRegionalOfficeList(populateRegionalOfficeList(tribunalLocation, managingOffice));
    }

    private DynamicFixedListType populateRegionalOfficeList(String tribunalLocation, String managingOffice) {
        List<TribunalOffice> tribunalOffices = tribunalLocation.equals(TRIBUNAL_ENGLAND)
            ? TribunalOffice.ENGLANDWALES_OFFICES : TribunalOffice.SCOTLAND_OFFICES;

        return DynamicFixedListType.from(tribunalOffices.stream()
            .filter(tribunalOffice -> !tribunalOffice.getOfficeName().equals(managingOffice))
            .map(tribunalOffice ->
                DynamicValueType.create(tribunalOffice.getOfficeName(), tribunalOffice.getOfficeName()))
            .toList());
    }

    public String toAddressWithTab(Address address) {
        if (addressIsEmpty(address)) {
            return ADDRESS_NOT_ENTERED;
        }
        StringBuilder claimantAddressStr = new StringBuilder();
        claimantAddressStr.append(defaultIfEmpty(address.getAddressLine1(), ""));
        if (!isNullOrEmpty(address.getAddressLine2())) {
            claimantAddressStr.append("<br>").append(address.getAddressLine2());
        }
        if (!isNullOrEmpty(address.getAddressLine3())) {
            claimantAddressStr.append("<br>").append(address.getAddressLine3());
        }
        if (!isNullOrEmpty(address.getPostTown())) {
            claimantAddressStr.append("<br>").append(address.getPostTown());
        }
        if (!isNullOrEmpty(address.getPostCode())) {
            claimantAddressStr.append("<br>").append(address.getPostCode());
        }
        return claimantAddressStr.toString();
    }

    private void addJurCodeToExistingCollection(CaseData caseData, VettingJurisdictionCodesType code) {
        JurCodesType newCode = new JurCodesType();
        newCode.setJuridictionCodesList(code.getEt1VettingJurCodeList());
        JurCodesTypeItem codesTypeItem = new JurCodesTypeItem();
        codesTypeItem.setValue(newCode);
        codesTypeItem.setId(UUID.randomUUID().toString());
        caseData.getJurCodesCollection().add(codesTypeItem);
    }

    public DynamicFixedListType getHearingVenuesList(String office) {
        List<DynamicValueType> venueList = jpaVenueService.getVenues(TribunalOffice.valueOfOfficeName(office));
        return DynamicFixedListType.from(venueList);
    }

    public String getAddressesHtml(CaseData caseData) {
        String claimantName = buildClaimantFullName(caseData);
        String respondentName = caseData.getRespondentCollection().getFirst().getValue().getRespondentName();
        if (caseData.getClaimantWorkAddressQuestion() != null
                && caseData.getClaimantWorkAddress() != null
                && NO.equals(caseData.getClaimantWorkAddressQuestion())) {
            return String.format(CLAIMANT_AND_RESPONDENT_ADDRESSES,
                    claimantName,
                    toAddressWithTab(caseData.getClaimantType().getClaimantAddressUK()),
                    toAddressWithTab(ObjectUtils.isEmpty(caseData.getClaimantWorkAddress().getClaimantWorkAddress())
                            ? new Address()
                            : caseData.getClaimantWorkAddress().getClaimantWorkAddress()),
                    respondentName,
                    toAddressWithTab(caseData.getRespondentCollection().getFirst().getValue().getRespondentAddress()));
        } else {
            return String.format(CLAIMANT_AND_RESPONDENT_ADDRESSES_WITHOUT_WORK_ADDRESS,
                    claimantName,
                    toAddressWithTab(caseData.getClaimantType().getClaimantAddressUK()),
                    respondentName,
                    toAddressWithTab(caseData.getRespondentCollection().getFirst().getValue().getRespondentAddress())
            );
        }
    }

    private String buildClaimantFullName(CaseData caseData) {
        if (COMPANY.equals(caseData.getClaimantTypeOfClaimant())) {
            return defaultIfEmpty(caseData.getClaimantCompany(), "");
        }
        if (caseData.getClaimantIndType() == null) {
            return "";
        }
        String firstName = defaultIfEmpty(caseData.getClaimantIndType().getClaimantFirstNames(), "");
        String lastName = defaultIfEmpty(caseData.getClaimantIndType().getClaimantLastName(), "");
        return (firstName + " " + lastName).trim();
    }

    /**
     * This calls the Tornado service to generate the PDF for the ET1 Vetting journey.
     * @param caseData gets the casedata
     * @param userToken user authentication token
     * @param caseTypeId reference which casetype the document will be uploaded to
     * @return DocumentInfo, which contains the url and markup for the uploaded document
     */
    public DocumentInfo generateEt1VettingDocument(CaseData caseData, String userToken, String caseTypeId) {
        try {
            return tornadoService.generateEventDocument(caseData, userToken,
                    caseTypeId, "ET1 Vetting.pdf");
        } catch (Exception e) {
            throw new DocumentManagementException(String.format(DOCGEN_ERROR, caseData.getEthosCaseReference()), e);
        }
    }

    public void setEraFields(CaseData caseData) {
        if (!employmentRightsActService.isEraOctober2026(caseData)) {
            caseData.setEt1VettingEra(NOT_APPLICABLE);
        }
        caseData.setEt1VettingEraAssessmentMarkUp(null);
        if (ObjectUtils.isEmpty(caseData.getAdditionalCaseInfoType())) {
            caseData.setAdditionalCaseInfoType(new AdditionalCaseInfoType());
        }

        if (YES.equals(caseData.getEt1VettingEra())) {
            caseData.getAdditionalCaseInfoType().setEra(YES);
        } else if (NO.equals(caseData.getEt1VettingEra()) || NOT_APPLICABLE.equals(caseData.getEt1VettingEra())) {
            caseData.getAdditionalCaseInfoType().setEra(NO);
        }
    }

    public void setEraFieldsForMultiple(MultipleData multipleData, CaseData leadCaseData) {
        if (!employmentRightsActService.isEraOctober2026(leadCaseData)) {
            multipleData.setEt1VettingEra(NOT_APPLICABLE);
        }
        multipleData.setEt1VettingEraAssessmentMarkUp(null);
    }
}
