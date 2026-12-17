package uk.gov.hmcts.reform.et.syaapi.service;

import feign.FeignException;
import feign.Request;
import lombok.EqualsAndHashCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;
import uk.gov.hmcts.ecm.common.model.helper.Constants;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.DocumentTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.DocumentType;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.reform.authorisation.generators.AuthTokenGenerator;
import uk.gov.hmcts.reform.ccd.client.CoreCaseDataApi;
import uk.gov.hmcts.reform.ccd.client.model.CaseDataContent;
import uk.gov.hmcts.reform.ccd.client.model.CaseDetails;
import uk.gov.hmcts.reform.ccd.client.model.SearchResult;
import uk.gov.hmcts.reform.et.syaapi.constants.EtSyaConstants;
import uk.gov.hmcts.reform.et.syaapi.helper.EmployeeObjectMapper;
import uk.gov.hmcts.reform.et.syaapi.model.CaseTestData;
import uk.gov.hmcts.reform.et.syaapi.models.CaseDocument;
import uk.gov.hmcts.reform.et.syaapi.models.CaseDocumentAcasResponse;
import uk.gov.hmcts.reform.et.syaapi.service.utils.TestConstants;
import uk.gov.hmcts.reform.et.syaapi.service.utils.data.TestDataProvider;
import uk.gov.hmcts.reform.idam.client.IdamClient;
import uk.gov.hmcts.reform.idam.client.models.UserInfo;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.EMPLOYMENT;
import static uk.gov.hmcts.ecm.common.model.helper.DocumentConstants.NOTICE_OF_CLAIM;
import static uk.gov.hmcts.ecm.common.model.helper.DocumentConstants.NOTICE_OF_HEARING;
import static uk.gov.hmcts.ecm.common.model.helper.DocumentConstants.RESPONSE_ACCEPTED;
import static uk.gov.hmcts.reform.et.syaapi.constants.EtSyaConstants.NOTICE_OF_CLAIM_DOCUMENTS;
import static uk.gov.hmcts.reform.et.syaapi.constants.EtSyaConstants.NOTICE_OF_HEARING_DOCUMENTS;
import static uk.gov.hmcts.reform.et.syaapi.service.utils.TestConstants.TEST_NAME;
import static uk.gov.hmcts.reform.et.syaapi.service.utils.TestConstants.USER_ID;

@EqualsAndHashCode
@ExtendWith(MockitoExtension.class)
class AcasCaseServiceTest {

    @Mock
    private AuthTokenGenerator authTokenGenerator;
    @Mock
    private CoreCaseDataApi ccdApiClient;
    @Mock
    private IdamClient idamClient;
    @Mock
    private AdminUserService adminUserService;
    @Mock
    private CaseDocumentService caseDocumentService;
    @Mock
    private TaskExecutor taskExecutor;
    @Mock
    private FeatureToggleService featureToggleService;
    @InjectMocks
    private AcasCaseService acasCaseService;
    private final CaseTestData testData;
    private static final String EXAMPLE_CASE_ID = "1646225213651598";
    private static final String CALLER_TOKEN = "Bearer caller-token";
    private static final String ADMIN_TOKEN = TestConstants.TEST_SERVICE_AUTH_TOKEN;
    private static final UUID VISIBLE_DOC = UUID.fromString("402d3272-ac5c-11ed-afa1-0242ac120002");
    private static final UUID HIDDEN_DOC = UUID.fromString("532f826c-ac5c-11ed-afa1-0242ac120002");
    private static final UUID FOREIGN_DOC = UUID.fromString("0b9a4f0e-7d1c-4a39-9f7e-0a1d2b3c4d5e");

    AcasCaseServiceTest() {
        testData = new CaseTestData();
    }

    @BeforeEach
    void setUp() {
        lenient().when(authTokenGenerator.generate()).thenReturn(TestConstants.TEST_SERVICE_AUTH_TOKEN);
        lenient().when(adminUserService.getAdminUserToken()).thenReturn(TestConstants.TEST_SERVICE_AUTH_TOKEN);
        lenient().doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(0)).run();
            return null;
        }).when(taskExecutor).execute(any(Runnable.class));
    }

    @Test
    void shouldLastModifiedCasesIdWhenCaseFoundThenCaseId() {
        LocalDateTime requestDateTime =
            LocalDateTime.parse("2022-09-01T12:34:00", DateTimeFormatter.ISO_LOCAL_DATE_TIME);

        SearchResult englandWalesSearchResult = SearchResult.builder()
            .total(1)
            .cases(testData.getRequestCaseDataListEngland())
            .build();
        SearchResult scotlandSearchResult = SearchResult.builder()
            .total(2)
            .cases(testData.getRequestCaseDataListScotland())
            .build();

        when(ccdApiClient.searchCases(
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            EtSyaConstants.ENGLAND_CASE_TYPE,
            generateCaseDataEsQueryWithDate(requestDateTime)
        )).thenReturn(englandWalesSearchResult);
        when(ccdApiClient.searchCases(
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            EtSyaConstants.SCOTLAND_CASE_TYPE,
            generateCaseDataEsQueryWithDate(requestDateTime)
        )).thenReturn(scotlandSearchResult);

        assertThat(acasCaseService.getLastModifiedCasesId(TestConstants.TEST_SERVICE_AUTH_TOKEN, requestDateTime))
            .hasSize(3)
            .isEqualTo(List.of(1_646_225_213_651_598L, 1_646_225_213_651_533L, 1_646_225_213_651_512L));
    }

    @Test
    void shouldLastModifiedCasesIdWhenNoCaseFoundThenEmpty() {
        LocalDateTime requestDateTime =
            LocalDateTime.parse("2022-09-01T12:34:00", DateTimeFormatter.ISO_LOCAL_DATE_TIME);

        SearchResult englandWalesSearchResult = SearchResult.builder()
            .total(0)
            .cases(null)
            .build();
        SearchResult scotlandSearchResult = SearchResult.builder()
            .total(0)
            .cases(null)
            .build();

        when(ccdApiClient.searchCases(
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            EtSyaConstants.ENGLAND_CASE_TYPE,
            generateCaseDataEsQueryWithDate(requestDateTime)
        )).thenReturn(englandWalesSearchResult);
        when(ccdApiClient.searchCases(
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            EtSyaConstants.SCOTLAND_CASE_TYPE,
            generateCaseDataEsQueryWithDate(requestDateTime)
        )).thenReturn(scotlandSearchResult);

        assertThat(acasCaseService.getLastModifiedCasesId(TestConstants.TEST_SERVICE_AUTH_TOKEN, requestDateTime))
            .isEmpty();
    }

    private String generateCaseDataEsQueryWithDate(LocalDateTime requestDateTime) {
        return """
            {
              "size": %d,
              "query": {
                "bool": {
                  "filter": [
                    {
                      "range": {
                        "last_modified": {
                          "gte": "%s"
                        }
                      }
                    },
                    {
                      "range": {
                        "data.receiptDate": {
                          "gte": "2026-05-30"
                        }
                      }
                    }
                  ],
                  "must_not": [
                    {
                      "term": {
                        "data.migratedFromEcm": "Yes"
                      }
                    }
                  ]
                }
              },
              "_source": [
                "reference"
              ]
            }
            """.formatted(Constants.MAX_ES_SIZE, requestDateTime.toString());
    }

    @Test
    void shouldReturnCaseData() {
        List<String> caseIds = List.of(EXAMPLE_CASE_ID, "1646225213651533", "1646225213651512");
        SearchResult englandWalesSearchResult = SearchResult.builder()
            .total(1)
            .cases(testData.getRequestCaseDataListEngland())
            .build();
        SearchResult scotlandSearchResult = SearchResult.builder()
            .total(2)
            .cases(testData.getRequestCaseDataListScotland())
            .build();

        when(ccdApiClient.searchCases(
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            EtSyaConstants.ENGLAND_CASE_TYPE, generateCaseDataEsQuery(caseIds)
        )).thenReturn(englandWalesSearchResult);
        when(ccdApiClient.searchCases(
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            EtSyaConstants.SCOTLAND_CASE_TYPE, generateCaseDataEsQuery(caseIds)
        )).thenReturn(scotlandSearchResult);

        List<CaseDetails> caseDetailsList = acasCaseService.getCaseData(TestConstants.TEST_SERVICE_AUTH_TOKEN, caseIds);
        assertThat(caseDetailsList).hasSize(3).isEqualTo(testData.getExpectedCaseDataListCombined());
    }

    @Test
    void shouldReturnCaseDataNoCasesFound() {
        List<String> caseIds = List.of(EXAMPLE_CASE_ID, "1646225213651533");
        SearchResult englandWalesSearchResult = SearchResult.builder()
            .total(0)
            .cases(null)
            .build();
        SearchResult scotlandSearchResult = SearchResult.builder()
            .total(0)
            .cases(null)
            .build();

        when(ccdApiClient.searchCases(
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            EtSyaConstants.ENGLAND_CASE_TYPE, generateCaseDataEsQuery(caseIds)
        )).thenReturn(englandWalesSearchResult);
        when(ccdApiClient.searchCases(
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            TestConstants.TEST_SERVICE_AUTH_TOKEN,
            EtSyaConstants.SCOTLAND_CASE_TYPE, generateCaseDataEsQuery(caseIds)
        )).thenReturn(scotlandSearchResult);

        List<CaseDetails> caseDetailsList = acasCaseService.getCaseData(TestConstants.TEST_SERVICE_AUTH_TOKEN, caseIds);
        assertThat(caseDetailsList).isEmpty();
    }

    private String generateCaseDataEsQuery(List<String> caseIds) {
        return """
            {
              "size": %d,
              "query": {
                "bool": {
                  "filter": [
                    {
                      "terms": {
                        "reference.keyword": %s,
                        "boost": 1.0
                      }
                    }
                  ],
                  "boost": 1.0
                }
              }
            }
            """.formatted(Constants.MAX_ES_SIZE, caseIds);
    }

    @Test
    void shouldReturnVisibleAcasDocuments() {
        String caseId = EXAMPLE_CASE_ID;
        CaseDetails caseDetails = caseDetailsWithAcasDocuments();
        when(ccdApiClient.getCase(anyString(), anyString(), eq(caseId))).thenReturn(caseDetails);

        doCallRealMethod().when(caseDocumentService).getDocumentUuid(isA(String.class));
        when(caseDocumentService.getDocumentDetails(any(), any()))
            .thenReturn(TestDataProvider.getDocumentDetailsFromCdam());
        List<CaseDocumentAcasResponse> documents =
            acasCaseService.retrieveAcasDocuments(TestConstants.TEST_SERVICE_AUTH_TOKEN, caseId);
        assertNotNull(documents);
        assertThat(documents)
            .extracting(CaseDocumentAcasResponse::getDocumentType)
            .containsExactlyInAnyOrder("ET1", "ET3");
        verify(ccdApiClient, never()).searchCases(any(), any(), any(), any());
    }

    @Test
    void retrieveAcasDocumentsShouldIncludePhase2DocumentsWhenFeatureIsEnabled() {
        CaseDetails caseDetails = caseDetailsWithAcasDocuments();
        CaseData caseData = EmployeeObjectMapper.convertCaseDataMapToCaseDataObject(caseDetails.getData());
        List<DocumentTypeItem> documentCollection = new ArrayList<>(caseData.getDocumentCollection());
        documentCollection.add(document(RESPONSE_ACCEPTED, UUID.randomUUID().toString()));
        caseData.setDocumentCollection(documentCollection);
        caseData.setServingDocumentCollection(List.of(
            document(NOTICE_OF_CLAIM_DOCUMENTS.getFirst(), UUID.randomUUID().toString()),
            document(NOTICE_OF_HEARING_DOCUMENTS.getFirst(), UUID.randomUUID().toString())
        ));
        caseDetails.setData(EmployeeObjectMapper.mapCaseDataToLinkedHashMap(caseData));

        String caseId = EXAMPLE_CASE_ID;
        when(featureToggleService.isAcasDocumentsPhase2Enabled()).thenReturn(true);
        when(ccdApiClient.getCase(anyString(), anyString(), eq(caseId))).thenReturn(caseDetails);
        doCallRealMethod().when(caseDocumentService).getDocumentUuid(isA(String.class));
        when(caseDocumentService.getDocumentDetails(any(), any()))
            .thenReturn(TestDataProvider.getDocumentDetailsFromCdam());

        List<CaseDocumentAcasResponse> documents =
            acasCaseService.retrieveAcasDocuments(TestConstants.TEST_SERVICE_AUTH_TOKEN, caseId);

        assertThat(documents)
            .extracting(CaseDocumentAcasResponse::getDocumentType)
            .containsExactlyInAnyOrder("ET1", "ET3", RESPONSE_ACCEPTED, NOTICE_OF_CLAIM, NOTICE_OF_HEARING);
    }

    private CaseDetails caseWithVisibleAndHiddenDocs() {
        CaseData caseData = new CaseData();
        caseData.setDocumentCollection(List.of(
            document("ET1", VISIBLE_DOC.toString()),
            document("Tribunal case file", HIDDEN_DOC.toString())
        ));
        return CaseDetails.builder()
            .id(Long.valueOf(EXAMPLE_CASE_ID))
            .caseTypeId(EtSyaConstants.ENGLAND_CASE_TYPE)
            .data(EmployeeObjectMapper.mapCaseDataToLinkedHashMap(caseData))
            .build();
    }

    private static Request feignRequest() {
        return Request.create(Request.HttpMethod.GET, "/cases/" + EXAMPLE_CASE_ID, Map.of(), null,
                              StandardCharsets.UTF_8, null);
    }

    private void mockAuthorisedCase() {
        CaseDetails caseDetails = caseWithVisibleAndHiddenDocs();
        lenient().when(ccdApiClient.getCase(eq(CALLER_TOKEN), anyString(), eq(EXAMPLE_CASE_ID)))
            .thenReturn(caseDetails);
        lenient().when(ccdApiClient.getCase(eq(ADMIN_TOKEN), anyString(), eq(EXAMPLE_CASE_ID)))
            .thenReturn(caseDetails);
        lenient().doCallRealMethod().when(caseDocumentService).getDocumentUuid(isA(String.class));
        lenient().doCallRealMethod().when(caseDocumentService).createDocumentTypeItem(
            isA(String.class), isA(UploadedDocumentType.class));
    }

    @Test
    void retrieveAcasDocumentsRejectsMalformedCaseIdWithoutQueryingCcd() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> acasCaseService.retrieveAcasDocuments(CALLER_TOKEN, "1], \"x\": [1"));
        assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(ccdApiClient, never()).searchCases(any(), any(), any(), any());
        verify(adminUserService, never()).getAdminUserToken();
    }

    @Test
    void retrieveAcasDocumentsForbiddenWhenCallerCannotSeeCase() {
        when(ccdApiClient.getCase(eq(CALLER_TOKEN), anyString(), eq(EXAMPLE_CASE_ID)))
            .thenThrow(new FeignException.Forbidden("Forbidden", feignRequest(), null, null));
        assertRetrieveForbiddenWithoutAdminAccess();
    }

    @Test
    void retrieveAcasDocumentsForbiddenWhenCaseNotFoundForCaller() {
        when(ccdApiClient.getCase(eq(CALLER_TOKEN), anyString(), eq(EXAMPLE_CASE_ID)))
            .thenThrow(new FeignException.NotFound("Not found", feignRequest(), null, null));
        assertRetrieveForbiddenWithoutAdminAccess();
    }

    @Test
    void retrieveAcasDocumentsForbiddenWhenCallerGetCaseReturnsNull() {
        when(ccdApiClient.getCase(eq(CALLER_TOKEN), anyString(), eq(EXAMPLE_CASE_ID))).thenReturn(null);
        assertRetrieveForbiddenWithoutAdminAccess();
    }

    @Test
    void retrieveAcasDocumentsForbiddenWhenCaseIsNotEmploymentTribunalCaseType() {
        CaseDetails caseDetails = caseWithVisibleAndHiddenDocs();
        caseDetails.setCaseTypeId("ET_Admin");
        when(ccdApiClient.getCase(eq(CALLER_TOKEN), anyString(), eq(EXAMPLE_CASE_ID))).thenReturn(caseDetails);
        assertRetrieveForbiddenWithoutAdminAccess();
    }

    private void assertRetrieveForbiddenWithoutAdminAccess() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> acasCaseService.retrieveAcasDocuments(CALLER_TOKEN, EXAMPLE_CASE_ID));
        assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(adminUserService, never()).getAdminUserToken();
        verify(ccdApiClient, never()).getCase(eq(ADMIN_TOKEN), any(), any());
        verify(ccdApiClient, never()).searchCases(any(), any(), any(), any());
    }

    @Test
    void retrieveAcasDocumentsReturnsEmptyWhenAdminGetCaseHasNoData() {
        lenient().when(ccdApiClient.getCase(eq(CALLER_TOKEN), anyString(), eq(EXAMPLE_CASE_ID)))
            .thenReturn(caseWithVisibleAndHiddenDocs());
        when(ccdApiClient.getCase(eq(ADMIN_TOKEN), anyString(), eq(EXAMPLE_CASE_ID)))
            .thenReturn(CaseDetails.builder().id(Long.valueOf(EXAMPLE_CASE_ID)).build());

        assertThat(acasCaseService.retrieveAcasDocuments(CALLER_TOKEN, EXAMPLE_CASE_ID)).isEmpty();
    }

    @Test
    void retrieveAcasDocumentsWhenCallerCanSeeCase() {
        mockAuthorisedCase();
        when(caseDocumentService.getDocumentDetails(any(), any()))
            .thenReturn(TestDataProvider.getDocumentDetailsFromCdam());

        assertThat(acasCaseService.retrieveAcasDocuments(CALLER_TOKEN, EXAMPLE_CASE_ID))
            .extracting(CaseDocumentAcasResponse::getDocumentId)
            .containsExactly(VISIBLE_DOC.toString());
        verify(ccdApiClient, never()).searchCases(any(), any(), any(), any());
    }

    @Test
    void downloadAcasDocumentWhenDocumentBelongsToAuthorisedCase() {
        mockAuthorisedCase();
        ResponseEntity<ByteArrayResource> binary = ResponseEntity.ok(new ByteArrayResource(new byte[]{1}));
        when(caseDocumentService.downloadDocument(ADMIN_TOKEN, VISIBLE_DOC)).thenReturn(binary);

        assertThat(acasCaseService.downloadAcasDocument(CALLER_TOKEN, VISIBLE_DOC, EXAMPLE_CASE_ID))
            .isSameAs(binary);
        verify(ccdApiClient, never()).searchCases(any(), any(), any(), any());
    }

    @Test
    void downloadAcasDocumentWhenDocumentBelongsToAuthorisedScotlandCase() {
        mockAuthorisedCase();
        CaseDetails scotlandCase = caseWithVisibleAndHiddenDocs();
        scotlandCase.setCaseTypeId(EtSyaConstants.SCOTLAND_CASE_TYPE);
        when(ccdApiClient.getCase(eq(CALLER_TOKEN), anyString(), eq(EXAMPLE_CASE_ID))).thenReturn(scotlandCase);
        ResponseEntity<ByteArrayResource> binary = ResponseEntity.ok(new ByteArrayResource(new byte[]{1}));
        when(caseDocumentService.downloadDocument(ADMIN_TOKEN, VISIBLE_DOC)).thenReturn(binary);

        assertThat(acasCaseService.downloadAcasDocument(CALLER_TOKEN, VISIBLE_DOC, EXAMPLE_CASE_ID))
            .isSameAs(binary);
    }

    @Test
    void downloadAcasDocumentForbiddenWhenDocumentNotOnCase() {
        mockAuthorisedCase();

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> acasCaseService.downloadAcasDocument(CALLER_TOKEN, FOREIGN_DOC, EXAMPLE_CASE_ID));
        assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(caseDocumentService, never()).downloadDocument(any(), any());
    }

    @Test
    void downloadAcasDocumentForbiddenWhenDocumentTypeHiddenFromAcas() {
        mockAuthorisedCase();

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> acasCaseService.downloadAcasDocument(CALLER_TOKEN, HIDDEN_DOC, EXAMPLE_CASE_ID));
        assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(caseDocumentService, never()).downloadDocument(any(), any());
    }

    @Test
    void downloadAcasDocumentForbiddenWhenCallerCannotSeeCase() {
        when(ccdApiClient.getCase(eq(CALLER_TOKEN), anyString(), eq(EXAMPLE_CASE_ID)))
            .thenThrow(new FeignException.Forbidden("Forbidden", feignRequest(), null, null));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> acasCaseService.downloadAcasDocument(CALLER_TOKEN, VISIBLE_DOC, EXAMPLE_CASE_ID));
        assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(caseDocumentService, never()).downloadDocument(any(), any());
        verify(ccdApiClient, never()).getCase(eq(ADMIN_TOKEN), any(), any());
        verify(ccdApiClient, never()).searchCases(any(), any(), any(), any());
    }

    @Test
    void downloadAcasDocumentForbiddenWhenAdminGetCaseReturnsNull() {
        lenient().when(ccdApiClient.getCase(eq(CALLER_TOKEN), anyString(), eq(EXAMPLE_CASE_ID)))
            .thenReturn(caseWithVisibleAndHiddenDocs());
        when(ccdApiClient.getCase(eq(ADMIN_TOKEN), anyString(), eq(EXAMPLE_CASE_ID))).thenReturn(null);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> acasCaseService.downloadAcasDocument(CALLER_TOKEN, VISIBLE_DOC, EXAMPLE_CASE_ID));
        assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(caseDocumentService, never()).downloadDocument(any(), any());
    }

    @Test
    void downloadAcasDocumentResolvesCaseFromCdamMetadataWhenCaseIdOmitted() {
        mockAuthorisedCase();
        when(caseDocumentService.getDocumentDetails(ADMIN_TOKEN, VISIBLE_DOC))
            .thenReturn(ResponseEntity.ok(CaseDocument.builder()
                .metadata(Map.of(AcasCaseService.CDAM_METADATA_CASE_ID, EXAMPLE_CASE_ID)).build()));
        ResponseEntity<ByteArrayResource> binary = ResponseEntity.ok(new ByteArrayResource(new byte[]{1}));
        when(caseDocumentService.downloadDocument(ADMIN_TOKEN, VISIBLE_DOC)).thenReturn(binary);

        assertThat(acasCaseService.downloadAcasDocument(CALLER_TOKEN, VISIBLE_DOC, null)).isSameAs(binary);
    }

    @Test
    void downloadAcasDocumentForbiddenWhenCaseIdOmittedAndCdamHasNoOwningCase() {
        when(caseDocumentService.getDocumentDetails(ADMIN_TOKEN, FOREIGN_DOC))
            .thenReturn(ResponseEntity.ok(CaseDocument.builder().metadata(Map.of()).build()));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> acasCaseService.downloadAcasDocument(CALLER_TOKEN, FOREIGN_DOC, null));
        assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(caseDocumentService, never()).downloadDocument(any(), any());
    }

    private CaseDetails caseDetailsWithAcasDocuments() {
        CaseData caseData = new CaseData();
        caseData.setDocumentCollection(List.of(
            document("ET1", UUID.randomUUID().toString()),
            document("ET3", UUID.randomUUID().toString())
        ));
        return CaseDetails.builder()
            .id(Long.valueOf(EXAMPLE_CASE_ID))
            .caseTypeId(EtSyaConstants.ENGLAND_CASE_TYPE)
            .data(EmployeeObjectMapper.mapCaseDataToLinkedHashMap(caseData))
            .build();
    }

    private DocumentTypeItem document(String type, String documentId) {
        UploadedDocumentType uploadedDocument = new UploadedDocumentType();
        uploadedDocument.setDocumentUrl("http://document.binary.url/" + documentId);
        uploadedDocument.setDocumentFilename("document.pdf");
        uploadedDocument.setDocumentBinaryUrl("http://document.binary.url/" + documentId + "/binary");

        DocumentType documentType = new DocumentType();
        documentType.setTypeOfDocument(type);
        documentType.setUploadedDocument(uploadedDocument);

        DocumentTypeItem documentTypeItem = new DocumentTypeItem();
        documentTypeItem.setId(documentId);
        documentTypeItem.setValue(documentType);
        return documentTypeItem;
    }

    @Test
    void vetAndAcceptCase() {
        when(idamClient.getUserInfo(TestConstants.TEST_SERVICE_AUTH_TOKEN)).thenReturn(new UserInfo(
            null, USER_ID, TEST_NAME, "ET", "Admin", null));
        when(ccdApiClient.getCase(TestConstants.TEST_SERVICE_AUTH_TOKEN, TestConstants.TEST_SERVICE_AUTH_TOKEN,
                EXAMPLE_CASE_ID))
            .thenReturn(testData.getCaseDetails());
        when(ccdApiClient.startEventForCaseWorker(
            eq(TestConstants.TEST_SERVICE_AUTH_TOKEN), eq(TestConstants.TEST_SERVICE_AUTH_TOKEN), eq(USER_ID),
                eq(EMPLOYMENT), eq(EtSyaConstants.SCOTLAND_CASE_TYPE), eq(EXAMPLE_CASE_ID), anyString()))
            .thenReturn(testData.getStartEventResponse());
        when(ccdApiClient.submitEventForCaseWorker(
            eq(TestConstants.TEST_SERVICE_AUTH_TOKEN), eq(TestConstants.TEST_SERVICE_AUTH_TOKEN), eq(USER_ID),
                eq(EMPLOYMENT), eq(EtSyaConstants.SCOTLAND_CASE_TYPE), eq(EXAMPLE_CASE_ID), eq(true),
                any(CaseDataContent.class)))
            .thenReturn(testData.getCaseDetails());

        acasCaseService.vetAndAcceptCase(EXAMPLE_CASE_ID);
        verify(ccdApiClient, times(1)).getCase(
            TestConstants.TEST_SERVICE_AUTH_TOKEN, TestConstants.TEST_SERVICE_AUTH_TOKEN, EXAMPLE_CASE_ID);
        verify(ccdApiClient, times(1)).startEventForCaseWorker(
            TestConstants.TEST_SERVICE_AUTH_TOKEN, TestConstants.TEST_SERVICE_AUTH_TOKEN, USER_ID, EMPLOYMENT,
                EtSyaConstants.SCOTLAND_CASE_TYPE, EXAMPLE_CASE_ID, "et1Vetting");
        verify(ccdApiClient, times(1)).startEventForCaseWorker(
            TestConstants.TEST_SERVICE_AUTH_TOKEN, TestConstants.TEST_SERVICE_AUTH_TOKEN, USER_ID, EMPLOYMENT,
                EtSyaConstants.SCOTLAND_CASE_TYPE, EXAMPLE_CASE_ID, "preAcceptanceCase");
        ArgumentCaptor<CaseDataContent> argumentCaptor = ArgumentCaptor.forClass(CaseDataContent.class);
        verify(ccdApiClient, times(2)).submitEventForCaseWorker(
            eq(TestConstants.TEST_SERVICE_AUTH_TOKEN), eq(TestConstants.TEST_SERVICE_AUTH_TOKEN), eq(USER_ID),
                eq(EMPLOYMENT), eq(EtSyaConstants.SCOTLAND_CASE_TYPE), eq(EXAMPLE_CASE_ID), eq(true),
                argumentCaptor.capture());

        // Check Vetting Data
        CaseData caseData = (CaseData) argumentCaptor.getAllValues().getFirst().getData();
        assertThat(caseData.getAreTheseCodesCorrect()).isEqualTo(TestConstants.YES);
        assertThat(caseData.getEt1VettingCanServeClaimYesOrNo()).isEqualTo(TestConstants.YES);
        // Check Pre Acceptance Data
        caseData = (CaseData) argumentCaptor.getAllValues().get(1).getData();
        assertThat(caseData.getPreAcceptCase().getCaseAccepted()).isEqualTo(TestConstants.YES);
        assertThat(caseData.getPreAcceptCase().getDateAccepted()).isEqualTo(LocalDate.now().toString());
    }

    @Test
    void vetAndAcceptCaseWhenCaseNotFound() {
        when(ccdApiClient.getCase(TestConstants.TEST_SERVICE_AUTH_TOKEN, TestConstants.TEST_SERVICE_AUTH_TOKEN,
                EXAMPLE_CASE_ID)).thenReturn(null);
        assertThrows(IllegalArgumentException.class, () -> acasCaseService.vetAndAcceptCase(EXAMPLE_CASE_ID));
        verify(ccdApiClient, times(1)).getCase(
            TestConstants.TEST_SERVICE_AUTH_TOKEN, TestConstants.TEST_SERVICE_AUTH_TOKEN, EXAMPLE_CASE_ID);
    }
}
