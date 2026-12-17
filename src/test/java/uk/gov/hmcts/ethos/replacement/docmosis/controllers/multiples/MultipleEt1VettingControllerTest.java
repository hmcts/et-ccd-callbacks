package uk.gov.hmcts.ethos.replacement.docmosis.controllers.multiples;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.web.servlet.MockMvc;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.et.common.model.multiples.MultipleDetails;
import uk.gov.hmcts.et.common.model.multiples.MultipleRequest;
import uk.gov.hmcts.ethos.replacement.docmosis.controllers.BaseControllerTest;
import uk.gov.hmcts.ethos.replacement.docmosis.service.multiples.MultipleEt1VettingService;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.JsonMapper;

import java.io.IOException;
import java.net.URISyntaxException;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_BULK_CASE_TYPE_ID;

@ExtendWith(SpringExtension.class)
@WebMvcTest({MultipleEt1VettingController.class, JsonMapper.class})
class MultipleEt1VettingControllerTest extends BaseControllerTest {

    private static final String BASE_URL = "/multiples/et1Vetting";
    private static final String CASE_ID = "1234567890123456";

    @MockitoBean
    private MultipleEt1VettingService multipleEt1VettingService;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JsonMapper jsonMapper;

    private MultipleRequest multipleRequest;

    @BeforeEach
    @Override
    protected void setUp() throws IOException, URISyntaxException {
        super.setUp();
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);

        MultipleData multipleData = new MultipleData();
        multipleData.setManagingOffice("Manchester");
        multipleData.setMultipleReference("6000001");
        MultipleDetails details = new MultipleDetails();
        details.setCaseId(CASE_ID);
        details.setCaseTypeId(ENGLANDWALES_BULK_CASE_TYPE_ID);
        details.setJurisdiction("EMPLOYMENT");
        details.setCaseData(multipleData);

        multipleRequest = new MultipleRequest();
        multipleRequest.setCaseDetails(details);
    }

    @Test
    void aboutToStart_success() throws Exception {
        mockMvc.perform(post(BASE_URL + "/aboutToStart")
                        .contentType(APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                        .content(jsonMapper.toJson(multipleRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
                .andExpect(jsonPath(JsonMapper.ERRORS, empty()));

        verify(multipleEt1VettingService).initialiseEt1Vetting(any(), eq(AUTH_TOKEN), anyList());
    }

    @Test
    void aboutToStart_returnsErrors() throws Exception {
        doAnswer(invocation -> {
            List<String> errors = invocation.getArgument(2);
            errors.add(MultipleEt1VettingService.LEAD_CASE_NOT_FOUND_ERROR);
            return null;
        }).when(multipleEt1VettingService).initialiseEt1Vetting(any(), eq(AUTH_TOKEN), anyList());

        mockMvc.perform(post(BASE_URL + "/aboutToStart")
                        .contentType(APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                        .content(jsonMapper.toJson(multipleRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors[0]", is(MultipleEt1VettingService.LEAD_CASE_NOT_FOUND_ERROR)));
    }

    @Test
    void jurisdictionCodes_success() throws Exception {
        mockMvc.perform(post(BASE_URL + "/jurisdictionCodes")
                        .contentType(APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                        .content(jsonMapper.toJson(multipleRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
                .andExpect(jsonPath(JsonMapper.ERRORS, empty()));

        verify(multipleEt1VettingService).processJurisdictionCodes(any(), eq(AUTH_TOKEN), anyList());
    }

    @Test
    void et1HearingVenue_success() throws Exception {
        mockMvc.perform(post(BASE_URL + "/et1HearingVenue")
                        .contentType(APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                        .content(jsonMapper.toJson(multipleRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
                .andExpect(jsonPath(JsonMapper.ERRORS, empty()));

        verify(multipleEt1VettingService).processHearingVenue(any(), eq(AUTH_TOKEN), anyList());
    }

    @Test
    void aboutToSubmit_success() throws Exception {
        mockMvc.perform(post(BASE_URL + "/aboutToSubmit")
                        .contentType(APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                        .content(jsonMapper.toJson(multipleRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
                .andExpect(jsonPath(JsonMapper.ERRORS, empty()));

        verify(multipleEt1VettingService).aboutToSubmit(any(), eq(AUTH_TOKEN), anyList());
    }

    @Test
    void submitted_returnsMultipleNextSteps() throws Exception {
        when(multipleEt1VettingService.queueSingleCaseVetting(any(), eq(AUTH_TOKEN)))
                .thenReturn(true);

        mockMvc.perform(post(BASE_URL + "/submitted")
                        .contentType(APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                        .content(jsonMapper.toJson(multipleRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(JsonMapper.DATA, notNullValue()))
                .andExpect(jsonPath("$.confirmation_body",
                        containsString("Accept/Reject Multiple")))
                .andExpect(jsonPath("$.confirmation_body",
                        containsString("/cases/case-details/" + CASE_ID + "/trigger/createReferral")))
                .andExpect(jsonPath("$.confirmation_body",
                        containsString("Multiple Note")))
                .andExpect(jsonPath("$.confirmation_body",
                        containsString("or vet the individual cases manually.")));

        verify(multipleEt1VettingService).queueSingleCaseVetting(any(), eq(AUTH_TOKEN));
    }

    @Test
    void submitted_returnsWarningWhenQueueingFails() throws Exception {
        when(multipleEt1VettingService.queueSingleCaseVetting(any(), eq(AUTH_TOKEN)))
                .thenReturn(false);

        mockMvc.perform(post(BASE_URL + "/submitted")
                        .contentType(APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                        .content(jsonMapper.toJson(multipleRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmation_body", containsString("Action required")))
                .andExpect(jsonPath("$.confirmation_body",
                        containsString("/cases/case-details/" + CASE_ID + "/trigger/et1Vetting/et1Vetting1")));
    }
}
