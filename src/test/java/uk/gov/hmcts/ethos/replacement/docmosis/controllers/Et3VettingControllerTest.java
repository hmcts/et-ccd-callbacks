package uk.gov.hmcts.ethos.replacement.docmosis.controllers;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import uk.gov.hmcts.ecm.common.model.helper.TribunalOffice;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.ethos.replacement.docmosis.DocmosisApplication;
import uk.gov.hmcts.ethos.replacement.docmosis.service.CaseManagementForCaseWorkerService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.DocumentManagementService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.Et3VettingService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.TornadoService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageService;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.JsonMapper;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.RespondentBuilder;
import uk.gov.hmcts.ethos.utils.CCDRequestBuilder;
import uk.gov.hmcts.ethos.utils.CaseDataBuilder;

import java.io.IOException;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Et3VettingHelper.NO_CLAIM_SERVED_DATE;

@ExtendWith(SpringExtension.class)
@WebMvcTest({Et3VettingController.class, Et3VettingService.class, JsonMapper.class})
@ContextConfiguration(classes = DocmosisApplication.class)
@TestPropertySource(properties = "et3-coverage.enabled=true")
class Et3VettingControllerTest extends BaseControllerTest {

    private static final String POPULATE_ET3_DATES_URL = "/et3Vetting/midPopulateRespondentEt3Response";
    private static final String INIT_ET3_RESPONDENT_LIST_URL = "/et3Vetting/aboutToStart";
    private static final String CALCULATE_RESPONSE_TIME_URL = "/et3Vetting/midCalculateResponseInTime";
    private static final String INIT_RESPONDENT_DETAILS = "/et3Vetting/midRespondentNameAndAddressTable";
    private static final String ET3_PROCESSING_COMPLETE_URL = "/et3Vetting/processingComplete";
    private static final String CHECK_HEARING_LISTED_URL = "/et3Vetting/midHearingListedTable";
    private static final String TRANSFER_APPLICATION_URL = "/et3Vetting/midTransferApplicationTable";
    private static final String ABOUT_TO_SUBMIT_URL = "/et3Vetting/aboutToSubmit";
    private static final String CHECK_DECISION_NOTE_URL = "/et3Vetting/midCheckDecisionNote";

    @Autowired
    private WebApplicationContext applicationContext;
    @MockitoBean
    private DocumentManagementService documentManagementService;
    @MockitoBean
    private CaseManagementForCaseWorkerService caseManagementForCaseWorkerService;
    @MockitoBean
    private TornadoService tornadoService;
    @MockitoBean
    private Et3CoverageService et3CoverageService;
    private MockMvc mvc;
    private CCDRequest ccdRequest;

    @Autowired
    private JsonMapper jsonMapper;

    @BeforeEach
    @Override
    protected void setUp() throws IOException, URISyntaxException {
        super.setUp();
        mvc = MockMvcBuilders.webAppContextSetup(applicationContext).build();

        CaseDetails caseDetails = CaseDataBuilder.builder()
            .withChooseEt3Respondent("Jack")
            .withRespondent(RespondentBuilder.builder()
                .withName("Jack")
                .withReceived(YES, "2022-03-01")
                .build()
            )
            .withManagingOffice(TribunalOffice.MANCHESTER.getOfficeName())
            .withClaimServedDate("2022-01-01")
            .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);

        ccdRequest = CCDRequestBuilder.builder()
            .withCaseData(caseDetails.getCaseData())
            .build();
        lenient().when(et3CoverageService.check(any(CaseData.class), nullable(String.class), nullable(String.class)))
            .thenReturn(List.of());
        lenient().when(et3CoverageService.markdown(any(CaseData.class), nullable(String.class), nullable(String.class)))
            .thenReturn("");
        lenient().when(et3CoverageService.processingMarkdown(any(CaseData.class), nullable(String.class)))
            .thenReturn("");
    }

    @Test
    void populateEt3Dates_tokenOk_Et3Response() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mvc.perform(post(POPULATE_ET3_DATES_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
            .andExpect(jsonPath(JsonMapper.ERRORS, nullValue()))
            .andExpect(jsonPath(JsonMapper.WARNINGS, nullValue()));
    }

    @Test
    void populateEt3Dates_appendsCoverageMarkdown() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        when(et3CoverageService.processingMarkdown(any(CaseData.class), nullable(String.class)))
            .thenReturn("| <h2>ET3 processing</h2>| |");
        when(et3CoverageService.markdown(any(CaseData.class), nullable(String.class), nullable(String.class)))
            .thenReturn("| <h2>Coverage check</h2>| |");
        mvc.perform(post(POPULATE_ET3_DATES_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.et3Date", containsString("ET3 processing")))
            .andExpect(jsonPath("$.data.et3Date", containsString("Coverage check")))
            .andExpect(jsonPath("$.data.et3ProcessingOutcomeShown", is(YES)));
        verify(et3CoverageService).applySuggestions(any(CaseData.class), nullable(String.class));
    }

    @Test
    void populateEt3Dates_tokenOk_NoEt3Response() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        ccdRequest.getCaseDetails().getCaseData().getRespondentCollection().get(0).getValue().setResponseReceived(NO);
        when(et3CoverageService.markdown(any(CaseData.class), nullable(String.class), nullable(String.class)))
            .thenReturn("| <h2>Coverage check</h2>| |");
        mvc.perform(post(POPULATE_ET3_DATES_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
            .andExpect(jsonPath("$.data.et3Date", not(containsString("Coverage check"))))
            .andExpect(jsonPath("$.data.et3Date", not(containsString("ET3 processing"))))
            .andExpect(jsonPath("$.data.et3ProcessingOutcomeShown", is(NO)))
            .andExpect(jsonPath(JsonMapper.ERRORS, nullValue()))
            .andExpect(jsonPath(JsonMapper.WARNINGS, nullValue()));
        verify(et3CoverageService, never())
            .markdown(any(CaseData.class), nullable(String.class), nullable(String.class));
        verify(et3CoverageService, never()).processingMarkdown(any(CaseData.class), nullable(String.class));
    }

    @Test
    void populateEt3Dates_noClaimServedDate_returnsError() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        ccdRequest.getCaseDetails().getCaseData().setClaimServedDate(null);
        mvc.perform(post(POPULATE_ET3_DATES_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors[0]", is(NO_CLAIM_SERVED_DATE)))
            .andExpect(jsonPath("$.data.et3ProcessingOutcomeShown", is(NO)));
        verify(et3CoverageService, never()).applySuggestions(any(CaseData.class), nullable(String.class));
        verify(et3CoverageService, never()).processingMarkdown(any(CaseData.class), nullable(String.class));
        verify(et3CoverageService, never())
            .markdown(any(CaseData.class), nullable(String.class), nullable(String.class));
    }

    @Test
    void populateEt3Dates_noClaimServedDateAndNoEt3_doesNotReturnServedDateError() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        ccdRequest.getCaseDetails().getCaseData().setClaimServedDate(null);
        ccdRequest.getCaseDetails().getCaseData().getRespondentCollection().get(0).getValue().setResponseReceived(NO);
        mvc.perform(post(POPULATE_ET3_DATES_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath(JsonMapper.ERRORS, nullValue()))
            .andExpect(jsonPath("$.data.et3ProcessingOutcomeShown", is(NO)));
    }

    @Test
    void populateEt3Dates_badRequest() throws Exception {
        mvc.perform(post(POPULATE_ET3_DATES_URL)
            .content("garbage content")
            .header("Authorization", AUTH_TOKEN)
            .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest());
    }

    @Test
    void initEt3RespondentList_tokenOkWithRespondentCollection() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mvc.perform(post(INIT_ET3_RESPONDENT_LIST_URL)
            .content(jsonMapper.toJson(ccdRequest))
            .header("Authorization", AUTH_TOKEN)
            .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
            .andExpect(jsonPath(JsonMapper.ERRORS, hasSize(0)))
            .andExpect(jsonPath(JsonMapper.WARNINGS, nullValue()));
    }

    @Test
    void initEt3RespondentList_tokenOkWithoutRespondentCollection() throws Exception {
        ccdRequest.getCaseDetails().getCaseData().setRespondentCollection(null);
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mvc.perform(post(INIT_ET3_RESPONDENT_LIST_URL)
            .content(jsonMapper.toJson(ccdRequest))
            .header("Authorization", AUTH_TOKEN)
            .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
            .andExpect(jsonPath(JsonMapper.ERRORS, hasSize(1)))
            .andExpect(jsonPath(JsonMapper.WARNINGS, nullValue()));
    }

    @Test
    void initEt3RespondentList_badRequest() throws Exception {
        mvc.perform(post(INIT_ET3_RESPONDENT_LIST_URL)
            .content("garbage content")
            .header("Authorization", AUTH_TOKEN)
            .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest());
    }

    @Test
    void calculateResponseInTime_tokenOk() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mvc.perform(post(CALCULATE_RESPONSE_TIME_URL)
            .content(jsonMapper.toJson(ccdRequest))
            .header("Authorization", AUTH_TOKEN)
            .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
            .andExpect(jsonPath(JsonMapper.ERRORS, hasSize(0)))
            .andExpect(jsonPath(JsonMapper.WARNINGS, nullValue()));
    }

    @Test
    void calculateResponseInTime_tablesShownWithoutServedDate_returnsError() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        ccdRequest.getCaseDetails().getCaseData().setClaimServedDate(null);
        ccdRequest.getCaseDetails().getCaseData().setEt3ProcessingOutcomeShown(YES);
        mvc.perform(post(CALCULATE_RESPONSE_TIME_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors[0]", is(NO_CLAIM_SERVED_DATE)));
    }

    @Test
    void calculateResponseInTime_badRequest() throws Exception {
        mvc.perform(post(CALCULATE_RESPONSE_TIME_URL)
            .content("garbage content")
            .header("Authorization", AUTH_TOKEN)
            .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest());
    }

    @Test
    void initRespondentDetails_tokenOk() throws Exception {
        ccdRequest.getCaseDetails().getCaseData().setRespondentCollection(new ArrayList<>());
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mvc.perform(post(INIT_RESPONDENT_DETAILS)
            .content(jsonMapper.toJson(ccdRequest))
            .header("Authorization", AUTH_TOKEN)
            .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
            .andExpect(jsonPath(JsonMapper.ERRORS, nullValue()))
            .andExpect(jsonPath(JsonMapper.WARNINGS, nullValue()));
    }

    @Test
    void initRespondentDetails_badRequest() throws Exception {
        mvc.perform(post(INIT_RESPONDENT_DETAILS)
            .content("garbage content")
            .header("Authorization", AUTH_TOKEN)
            .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest());
    }

    @Test
    void et3ProcessingComplete_tokenOk() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mvc.perform(post(ET3_PROCESSING_COMPLETE_URL)
            .content(jsonMapper.toJson(ccdRequest))
            .header("Authorization", AUTH_TOKEN)
            .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.confirmation_header", notNullValue()))
            .andExpect(jsonPath("$.confirmation_body", notNullValue()))
            .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
            .andExpect(jsonPath(JsonMapper.ERRORS, nullValue()))
            .andExpect(jsonPath(JsonMapper.WARNINGS, nullValue()));
    }

    @Test
    void et3ProcessingComplete_badRequest() throws Exception {
        mvc.perform(post(ET3_PROCESSING_COMPLETE_URL)
            .content("garbage content")
            .header("Authorization", AUTH_TOKEN)
            .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest());
    }

    @Test
    void checkHearingListed_tokenOk() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mvc.perform(post(CHECK_HEARING_LISTED_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
            .andExpect(jsonPath(JsonMapper.ERRORS, nullValue()))
            .andExpect(jsonPath(JsonMapper.WARNINGS, nullValue()));
    }

    @Test
    void checkHearingListed_badRequest() throws Exception {
        mvc.perform(post(CHECK_HEARING_LISTED_URL)
                .content("garbage content")
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest());
    }

    @Test
    void transferApplication_tokenOk() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mvc.perform(post(TRANSFER_APPLICATION_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
            .andExpect(jsonPath(JsonMapper.ERRORS, nullValue()))
            .andExpect(jsonPath(JsonMapper.WARNINGS, nullValue()));
    }

    @Test
    void transferApplication_badRequest() throws Exception {
        mvc.perform(post(TRANSFER_APPLICATION_URL)
                .content("garbage content")
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest());
    }

    @Test
    void aboutToSubmit_tokenOk() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mvc.perform(post(ABOUT_TO_SUBMIT_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
            .andExpect(jsonPath(JsonMapper.ERRORS, nullValue()))
            .andExpect(jsonPath(JsonMapper.WARNINGS, nullValue()));
        verify(et3CoverageService).recordCaseworkerDecision(any(CaseData.class), nullable(String.class));
    }

    @Test
    void aboutToSubmit_stripsCoverageMarkdownWithoutAWarning() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        ccdRequest.getCaseDetails().getCaseData().setEt3Date(
            "dates\r\n\r\n| <h2>ET3 processing</h2>| |\r\n\r\n| <h2>Coverage check</h2>| |");
        mvc.perform(post(ABOUT_TO_SUBMIT_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
            .andExpect(jsonPath(JsonMapper.ERRORS, nullValue()))
            .andExpect(jsonPath(JsonMapper.WARNINGS, nullValue()))
            .andExpect(jsonPath("$.data.et3Date", not(containsString("ET3 processing"))))
            .andExpect(jsonPath("$.data.et3Date", not(containsString("Coverage check"))));
    }

    @Test
    void aboutToSubmit_requestMoreInformationWithoutANote_returnsError() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        ccdRequest.getCaseDetails().getCaseData().setEt3ProcessingDecision("Request more information");
        mvc.perform(post(ABOUT_TO_SUBMIT_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors[0]", is("Enter a decision note saying what more information is needed.")));
        verify(et3CoverageService, never()).recordCaseworkerDecision(any(CaseData.class), nullable(String.class));
    }

    @Test
    void aboutToSubmit_requestMoreInformationWithAWhitespaceNote_returnsError() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        ccdRequest.getCaseDetails().getCaseData().setEt3ProcessingDecision("Request more information");
        ccdRequest.getCaseDetails().getCaseData().setEt3ProcessingDecisionNote("   ");
        mvc.perform(post(ABOUT_TO_SUBMIT_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors[0]", is("Enter a decision note saying what more information is needed.")));
        verify(et3CoverageService, never()).recordCaseworkerDecision(any(CaseData.class), nullable(String.class));
    }

    @Test
    void aboutToSubmit_requestMoreInformationWithANote_succeeds() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        ccdRequest.getCaseDetails().getCaseData().setEt3ProcessingDecision("Request more information");
        ccdRequest.getCaseDetails().getCaseData().setEt3ProcessingDecisionNote("Ask for the missing dates.");
        mvc.perform(post(ABOUT_TO_SUBMIT_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath(JsonMapper.ERRORS, nullValue()));
        verify(et3CoverageService).recordCaseworkerDecision(any(CaseData.class), nullable(String.class));
    }

    @Test
    void checkDecisionNote_requestMoreInformationWithoutANote_returnsError() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        ccdRequest.getCaseDetails().getCaseData().setEt3ProcessingDecision("Request more information");
        mvc.perform(post(CHECK_DECISION_NOTE_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors[0]", is("Enter a decision note saying what more information is needed.")));
    }

    @Test
    void checkDecisionNote_acceptWithoutANote_succeeds() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        ccdRequest.getCaseDetails().getCaseData().setEt3ProcessingDecision("Accept");
        mvc.perform(post(CHECK_DECISION_NOTE_URL)
                .content(jsonMapper.toJson(ccdRequest))
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath(JsonMapper.ERRORS, hasSize(0)));
    }

    @Test
    void aboutToSubmit_badRequest() throws Exception {
        mvc.perform(post(ABOUT_TO_SUBMIT_URL)
                .content("garbage content")
                .header("Authorization", AUTH_TOKEN)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest());
    }
}