package uk.gov.hmcts.reform.et.syaapi.controllers;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit4.SpringRunner;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import uk.gov.hmcts.ethos.replacement.docmosis.DocmosisApplication;
import uk.gov.hmcts.ethos.replacement.docmosis.service.VerifyTokenService;
import uk.gov.hmcts.reform.ccd.client.model.CaseDetails;
import uk.gov.hmcts.reform.et.syaapi.config.AcasRoleAuthorizationAspect;
import uk.gov.hmcts.reform.et.syaapi.constants.EtSyaConstants;
import uk.gov.hmcts.reform.et.syaapi.models.CaseDocumentAcasResponse;
import uk.gov.hmcts.reform.et.syaapi.service.AcasCaseService;
import uk.gov.hmcts.reform.et.syaapi.service.AdminUserService;
import uk.gov.hmcts.reform.et.syaapi.service.CaseDocumentService;
import uk.gov.hmcts.reform.et.syaapi.service.FeatureToggleService;
import uk.gov.hmcts.reform.et.syaapi.service.RoleValidationService;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@RunWith(SpringRunner.class)
@WebMvcTest({AcasController.class, AcasRoleAuthorizationAspect.class})
@ContextConfiguration(classes = DocmosisApplication.class)
@SuppressWarnings({"PMD.LinguisticNaming", "PMD.TooManyMethods"})
class AcasControllerTest {
    public static final String CASE_ID_PARAM = "caseId";
    private final List<String> caseIds = new ArrayList<>();
    private static final String REQUEST_DATE_TIME_STRING = "2022-09-01T12:34:00";
    private static final String AUTH_TOKEN = "some-token";
    private static final String GET_LAST_MODIFIED_CASE_LIST_URL = "/getLastModifiedCaseList";
    private static final String GET_CASE_DATA_URL = "/getCaseData";
    private static final String GET_ACAS_DOCUMENTS_URL = "/getAcasDocuments";
    private static final String DOWNLOAD_ACAS_DOCUMENTS_URL = "/downloadAcasDocuments";
    private static final String VET_AND_ACCEPT_CASE = "/vetAndAcceptCase";

    @Autowired
    private WebApplicationContext webApplicationContext;
    @MockitoBean
    private VerifyTokenService verifyTokenService;
    @MockitoBean
    private AcasCaseService acasCaseService;
    @MockitoBean
    private FeatureToggleService featureToggleService;
    @MockitoBean
    private CaseDocumentService caseDocumentService;
    @MockitoBean
    private RoleValidationService roleValidationService;
    @MockitoBean
    private AdminUserService adminUserService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        when(acasCaseService.getCaseData(anyString(), any())).thenReturn(new ArrayList<>());
        when(roleValidationService.hasAnyRole(anyString(), anyList())).thenReturn(true);
    }

    @Test
    void getLastModifiedCaseListWhenSuccessNoCasesThenReturnMsg() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mockMvc.perform(get(GET_LAST_MODIFIED_CASE_LIST_URL)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                            .param("datetime", REQUEST_DATE_TIME_STRING))
            .andExpect(status().isOk());
    }

    @Test
    void getLastModifiedCaseListWhenSuccessCasesFoundReturnList() throws Exception {
        when(acasCaseService.getLastModifiedCasesId(
            AUTH_TOKEN, LocalDateTime.parse("2022-09-01T12:34:00", DateTimeFormatter.ISO_LOCAL_DATE_TIME)))
            .thenReturn(List.of(1_646_225_213_651_598L, 1_646_225_213_651_533L, 1_646_225_213_651_512L));
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mockMvc.perform(get(GET_LAST_MODIFIED_CASE_LIST_URL)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                            .param("datetime", REQUEST_DATE_TIME_STRING))
            .andExpect(status().isOk());
    }

    @Test
    void getLastModifiedCaseListWhenNoParameterReturnError() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mockMvc.perform(get(GET_LAST_MODIFIED_CASE_LIST_URL)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN))
            .andExpect(status().isBadRequest());
    }

    /**
     * Covers the citizen API interceptor rejecting a request before it reaches the controller. The callback
     * controllers rely on the same pattern, which AddDocumentControllerTest covers for the other interceptor.
     */
    @Test
    void getLastModifiedCaseListWhenInvalidTokenReturnError() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(false);
        mockMvc.perform(get(GET_LAST_MODIFIED_CASE_LIST_URL)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                            .param("datetime", REQUEST_DATE_TIME_STRING))
            .andExpect(status().isForbidden());
        verifyNoInteractions(acasCaseService);
    }

    @Test
    void getCaseDataSuccessNoCases() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mockMvc.perform(get(GET_CASE_DATA_URL)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                            .param("caseIds", caseIds.toString()))
            .andExpect(status().isOk());
    }

    @Test
    void getCaseDataSuccessCasesFound() throws Exception {
        CaseDetails caseDetails = CaseDetails.builder()
            .caseTypeId(EtSyaConstants.SCOTLAND_CASE_TYPE)
            .id(123_456_789L)
            .build();
        when(acasCaseService.getCaseData(AUTH_TOKEN, caseIds)).thenReturn(List.of(caseDetails));
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mockMvc.perform(get(GET_CASE_DATA_URL)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                            .param("caseIds", caseIds.toString()))
            .andExpect(status().isOk());
    }

    @Test
    void getCaseDataNoParameter() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mockMvc.perform(get(GET_CASE_DATA_URL)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN))
            .andExpect(status().isBadRequest());
    }

    @Test
    void getAcasDocumentsDocumentsFound() throws Exception {
        List<CaseDocumentAcasResponse> acasDocs = new ArrayList<>();
        CaseDocumentAcasResponse caseDocumentAcasResponse = CaseDocumentAcasResponse.builder()
            .documentType("ET1")
            .documentId(UUID.randomUUID().toString())
            .modifiedOn("2023-02-06T12:41:47.000+00:00")
            .build();
        acasDocs.add(caseDocumentAcasResponse);
        when(acasCaseService.retrieveAcasDocuments(anyString(), anyString())).thenReturn(acasDocs);
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);

        mockMvc.perform(get(GET_ACAS_DOCUMENTS_URL)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                            .param(CASE_ID_PARAM, "123"))
            .andExpect(status().isOk());
    }

    @Test
    void getAcasDocumentsNoParameter() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mockMvc.perform(get(GET_ACAS_DOCUMENTS_URL)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN))
            .andExpect(status().isBadRequest());
    }

    @Test
    void downloadAcasDocumentsDocumentsFound() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        UUID documentId = UUID.randomUUID();
        when(acasCaseService.downloadAcasDocument(AUTH_TOKEN, documentId, "1646225213651598"))
            .thenReturn(getDocumentBinaryContent());
        mockMvc.perform(get(DOWNLOAD_ACAS_DOCUMENTS_URL)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                            .param("documentId", documentId.toString())
                            .param(CASE_ID_PARAM, "1646225213651598"))
            .andExpect(status().isOk());
        verifyNoInteractions(caseDocumentService, adminUserService);
    }

    @Test
    void downloadAcasDocumentsForbiddenWhenNotEntitledToCase() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        when(acasCaseService.downloadAcasDocument(anyString(), any(), any()))
            .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Not entitled"));
        mockMvc.perform(get(DOWNLOAD_ACAS_DOCUMENTS_URL)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                            .param("documentId", UUID.randomUUID().toString()))
            .andExpect(status().isForbidden());
    }

    @Test
    void getAcasDocumentsForbiddenWhenNotEntitledToCase() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        when(acasCaseService.retrieveAcasDocuments(anyString(), anyString()))
            .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Not entitled"));
        mockMvc.perform(get(GET_ACAS_DOCUMENTS_URL)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                            .param(CASE_ID_PARAM, "1646225213651598"))
            .andExpect(status().isForbidden());
    }

    @Test
    void downloadAcasDocumentsNoParameter() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        mockMvc.perform(get(DOWNLOAD_ACAS_DOCUMENTS_URL)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN))
            .andExpect(status().isBadRequest());
    }

    @Test
    void vetAndAcceptCaseFeatureToggleDisabled() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        when(featureToggleService.isAcasVetAndAcceptEnabled()).thenReturn(false);
        mockMvc.perform(post(VET_AND_ACCEPT_CASE)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                            .param(CASE_ID_PARAM, "123"))
            .andExpect(status().isForbidden());
    }

    @Test
    void vetAndAcceptCaseInvalidCaseId() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        when(featureToggleService.isAcasVetAndAcceptEnabled()).thenReturn(true);
        mockMvc.perform(post(VET_AND_ACCEPT_CASE)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                            .param(CASE_ID_PARAM, "1234"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void vetAndAcceptCaseValidCaseId() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        when(featureToggleService.isAcasVetAndAcceptEnabled()).thenReturn(true);
        when(acasCaseService.vetAndAcceptCase("1234567890123456"))
            .thenReturn(CaseDetails.builder()
                            .id(1_234_567_890_123_456L)
                            .caseTypeId(EtSyaConstants.SCOTLAND_CASE_TYPE)
                            .build());
        mockMvc.perform(post(VET_AND_ACCEPT_CASE)
                            .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                            .param(CASE_ID_PARAM, "1234567890123456"))
            .andExpect(status().isOk());
    }

    @Test
    void getLastModifiedCaseListWhenUserDoesNotHaveRequiredRole() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        when(roleValidationService.hasAnyRole(anyString(), anyList())).thenReturn(false);
        mockMvc.perform(get(GET_LAST_MODIFIED_CASE_LIST_URL)
                .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                .param("datetime", REQUEST_DATE_TIME_STRING))
            .andExpect(status().isForbidden());
    }

    @Test
    void getCaseDataWhenUserDoesNotHaveRequiredRole() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        when(roleValidationService.hasAnyRole(anyString(), anyList())).thenReturn(false);
        mockMvc.perform(get(GET_CASE_DATA_URL)
                .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                .param("caseIds", caseIds.toString()))
            .andExpect(status().isForbidden());
    }

    @Test
    void getAcasDocumentsWhenUserDoesNotHaveRequiredRole() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        when(roleValidationService.hasAnyRole(anyString(), anyList())).thenReturn(false);
        mockMvc.perform(get(GET_ACAS_DOCUMENTS_URL)
                .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                .param(CASE_ID_PARAM, "123"))
            .andExpect(status().isForbidden());
    }

    @Test
    void downloadAcasDocumentsWhenUserDoesNotHaveRequiredRole() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        when(roleValidationService.hasAnyRole(anyString(), anyList())).thenReturn(false);
        mockMvc.perform(get(DOWNLOAD_ACAS_DOCUMENTS_URL)
                .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                .param("documentId", UUID.randomUUID().toString()))
            .andExpect(status().isForbidden());
    }

    @Test
    void vetAndAcceptCaseWhenUserDoesNotHaveRequiredRole() throws Exception {
        when(verifyTokenService.verifyTokenSignature(AUTH_TOKEN)).thenReturn(true);
        when(roleValidationService.hasAnyRole(anyString(), anyList())).thenReturn(false);
        mockMvc.perform(post(VET_AND_ACCEPT_CASE)
                .header(HttpHeaders.AUTHORIZATION, AUTH_TOKEN)
                .param(CASE_ID_PARAM, "1234567890123456"))
            .andExpect(status().isForbidden());
    }

    private ResponseEntity<ByteArrayResource> getDocumentBinaryContent() {
        HttpHeaders headers = new HttpHeaders();
        headers.add("Content-Type", "application/json; charset=utf-8");
        return new ResponseEntity<>(
            new ByteArrayResource("test document content".getBytes()),
            headers,
            HttpStatus.OK
        );
    }
}
