package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.security.persistence.advisory.AdvisoryAffectedCandidate;
import com.security.persistence.advisory.AdvisoryCveCandidate;
import com.security.persistence.advisory.AdvisoryDraftMapper;
import com.security.persistence.advisory.AdvisoryExtractionMapper;
import com.security.persistence.advisory.AdvisoryRevisionRow;
import com.security.persistence.advisory.DraftRows.DraftRow;
import com.security.persistence.advisory.ReviewReceiptRow;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.advisory.UploadBatchRow;
import com.security.persistence.audit.AuditService;
import com.security.persistence.type.JsonbValue;
import com.security.web.advisory.AdvisoryReviewModels.BatchExtractResult;
import com.security.web.advisory.DraftModels.DraftContent;
import com.security.web.product.ProductService;
import com.security.web.security.ActorContext;

import tools.jackson.databind.json.JsonMapper;

/**
 * 일괄 추출의 자동 편집본(D-067): 편집본이 없는 1판 초안에 자동 후보로 편집본을 만들고, 이름이 하나로만 맞는 표준 제품만
 * 연결한다. 이미 있는 편집본은 덮어쓰지 않는다. DB 없이 가상 값으로 확인한다.
 */
class AdvisoryReviewAutoDraftTest {

	private static final UUID PRODUCT = UUID.fromString("00000000-0000-7000-8000-000000000021");

	private final AdvisoryExtractionMapper extractionMapper = mock(AdvisoryExtractionMapper.class);
	private final AdvisoryDraftMapper draftMapper = mock(AdvisoryDraftMapper.class);
	private final UploadBatchMapper uploadBatchMapper = mock(UploadBatchMapper.class);
	private final ProductService productService = mock(ProductService.class);
	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private final AdvisoryReviewService service = new AdvisoryReviewService(extractionMapper, draftMapper,
			uploadBatchMapper, productService, mock(AuditService.class), jsonMapper);

	private final ActorContext actor = new ActorContext(UUID.randomUUID(), "operator", "127.0.0.1", "trace-1");
	private final UUID batchId = UUID.randomUUID();
	private final UUID receiptId = UUID.randomUUID();
	private final UUID revisionId = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		UploadBatchRow batch = new UploadBatchRow();
		batch.setId(batchId);
		batch.setKind("ADVISORY");
		batch.setStatus("COMMITTED");
		when(uploadBatchMapper.selectById(batchId)).thenReturn(batch);
		when(extractionMapper.selectUnextractedReceiptIds(eq(batchId), anyInt())).thenReturn(List.of());
		when(extractionMapper.selectReceiptIdsWithoutDraft(eq(batchId), anyInt())).thenReturn(List.of(receiptId));
		when(extractionMapper.selectRevisionByReceipt(receiptId)).thenReturn(revision("DRAFT", 4));
		when(extractionMapper.selectCveCandidates(revisionId)).thenReturn(List.of(cveCandidate()));
		when(extractionMapper.selectAffectedCandidates(revisionId)).thenReturn(List.of(candidate()));
		when(draftMapper.touchDraft(eq(revisionId), eq(4), any(), any(), any())).thenReturn(1);
	}

	@Test
	void earlierExtractedDraftGetsAutoDraftWithUniqueProductLinked() {
		when(productService.uniqueActiveMatch("Example", "Sample Server")).thenReturn(PRODUCT);

		BatchExtractResult result = service.extractBatch(batchId, actor);

		assertThat(result.extracted()).isZero();
		assertThat(result.drafts()).isEqualTo(1);
		assertThat(result.productRows()).isEqualTo(1);
		assertThat(result.productLinked()).isEqualTo(1);
		assertThat(result.more()).isFalse();
		DraftContent content = insertedDraft();
		assertThat(content.cves()).extracting(DraftModels.DraftCve::cveId).containsExactly("CVE-2031-0201");
		assertThat(content.products().get(0).productId()).isEqualTo(PRODUCT);
		assertThat(content.products().get(0).cveIds()).containsExactly("CVE-2031-0201");
		verify(draftMapper).touchDraft(revisionId, 4, null, null, actor.userId());
	}

	@Test
	void ambiguousProductNameIsLeftUnlinked() {
		when(productService.uniqueActiveMatch("Example", "Sample Server")).thenReturn(null);

		BatchExtractResult result = service.extractBatch(batchId, actor);

		assertThat(result.drafts()).isEqualTo(1);
		assertThat(result.productLinked()).isZero();
		assertThat(insertedDraft().products().get(0).productId()).isNull();
	}

	@Test
	void existingDraftIsNeverOverwritten() {
		when(draftMapper.selectDraft(revisionId)).thenReturn(new DraftRow());

		BatchExtractResult result = service.extractBatch(batchId, actor);

		assertThat(result.drafts()).isZero();
		verify(draftMapper, never()).insertDraft(any(), any(), any(), any());
		verify(draftMapper, never()).touchDraft(any(), anyInt(), any(), any(), any());
	}

	@Test
	void submittedRevisionGetsNoDraft() {
		when(extractionMapper.selectRevisionByReceipt(receiptId)).thenReturn(revision("REVIEW_REQUIRED", 4));

		assertThat(service.extractBatch(batchId, actor).drafts()).isZero();
		verify(draftMapper, never()).insertDraft(any(), any(), any(), any());
	}

	// ------------------------------------------------------------------ 이전 규칙 초안 다시 추출(D-068)

	@Test
	void outdatedUntouchedDraftIsReextractedAndRebuiltFromNewCandidates() {
		stubOutdated();
		// 이전 규칙은 후보를 찾지 못해 빈 편집본이 그대로 있다. 새 규칙은 제품 1행을 찾는다.
		when(draftMapper.selectDraft(revisionId)).thenReturn(storedDraft("{\"cves\":[],\"products\":[]}"));
		when(extractionMapper.selectCveCandidates(revisionId)).thenReturn(List.of(), List.of(cveCandidate()));
		when(extractionMapper.selectAffectedCandidates(revisionId)).thenReturn(List.of(), List.of(candidate()));
		when(productService.uniqueActiveMatch("Example", "Sample Server")).thenReturn(PRODUCT);

		BatchExtractResult result = service.extractBatch(batchId, actor);

		assertThat(result.reextracted()).isEqualTo(1);
		assertThat(result.skippedEdited()).isZero();
		assertThat(result.productRows()).isEqualTo(1);
		verify(extractionMapper).updateRevisionExtraction(eq(revisionId), eq(4), eq(ExtractionModels.RULES_VERSION),
				anyInt(), anyInt(), anyBoolean(), anyBoolean(), anyBoolean(), eq(actor.userId()));
		ArgumentCaptor<JsonbValue> captor = ArgumentCaptor.forClass(JsonbValue.class);
		verify(draftMapper).updateDraft(eq(revisionId), captor.capture(), eq(actor.userId()));
		DraftContent refreshed = jsonMapper.readValue(captor.getValue().json(), DraftContent.class);
		assertThat(refreshed.products()).extracting(DraftModels.DraftProduct::productId).containsExactly(PRODUCT);
		verify(draftMapper, never()).markCandidateChanged(any());
	}

	@Test
	void outdatedEditedDraftIsSkippedInBatch() {
		stubOutdated();
		// 담당자가 제품 행을 직접 넣었다(자동 후보와 다름).
		when(draftMapper.selectDraft(revisionId)).thenReturn(storedDraft("{\"cves\":[],\"products\":[{\"candidateSeq\":null,"
				+ "\"productId\":null,\"vendorRaw\":\"Example\",\"productRaw\":\"Manual Product\",\"cveIds\":[],"
				+ "\"qualifiers\":null,\"configCheckRequired\":true,\"fixedVersion\":null,\"fixedRaw\":null,"
				+ "\"evidenceLine\":3,\"evidenceText\":null,\"conditions\":[]}]}"));
		when(extractionMapper.selectCveCandidates(revisionId)).thenReturn(List.of());
		when(extractionMapper.selectAffectedCandidates(revisionId)).thenReturn(List.of());

		BatchExtractResult result = service.extractBatch(batchId, actor);

		assertThat(result.reextracted()).isZero();
		assertThat(result.skippedEdited()).isEqualTo(1);
		verify(extractionMapper, never()).updateRevisionExtraction(any(), anyInt(), any(), anyInt(), anyInt(),
				anyBoolean(), anyBoolean(), anyBoolean(), any());
		verify(draftMapper, never()).updateDraft(any(), any(), any());
	}

	private void stubOutdated() {
		when(extractionMapper.selectReceiptIdsWithoutDraft(eq(batchId), anyInt())).thenReturn(List.of());
		when(extractionMapper.selectOutdatedDraftReceiptIds(eq(batchId), eq(ExtractionModels.RULES_VERSION), anyInt()))
				.thenReturn(List.of(receiptId));
		ReviewReceiptRow receipt = new ReviewReceiptRow();
		receipt.setBatchKind("ADVISORY");
		receipt.setBatchStatus("COMMITTED");
		receipt.setStatus("RECEIVED");
		receipt.setContent("□ 영향받는 제품\n제품명 : Sample Server\n영향받는 버전 : 2.4.0 ~ 2.4.61\nCVE-2031-0201");
		when(extractionMapper.selectReceipt(receiptId)).thenReturn(receipt);
		when(extractionMapper.updateRevisionExtraction(eq(revisionId), eq(4), any(), anyInt(), anyInt(), anyBoolean(),
				anyBoolean(), anyBoolean(), any())).thenReturn(1);
		when(extractionMapper.insertCveCandidates(eq(revisionId), any()))
				.thenAnswer(invocation -> ((List<?>) invocation.getArgument(1)).size());
		when(extractionMapper.insertAffectedCandidates(eq(revisionId), any()))
				.thenAnswer(invocation -> ((List<?>) invocation.getArgument(1)).size());
	}

	private static DraftRow storedDraft(String json) {
		DraftRow row = new DraftRow();
		row.content = new JsonbValue(json);
		return row;
	}

	// ------------------------------------------------------------------ 가상 값

	private DraftContent insertedDraft() {
		ArgumentCaptor<JsonbValue> captor = ArgumentCaptor.forClass(JsonbValue.class);
		verify(draftMapper).insertDraft(eq(revisionId), captor.capture(), eq("virtual-rules"), eq(actor.userId()));
		return jsonMapper.readValue(captor.getValue().json(), DraftContent.class);
	}

	private AdvisoryRevisionRow revision(String status, int rowVersion) {
		AdvisoryRevisionRow row = new AdvisoryRevisionRow();
		row.setId(revisionId);
		row.setAdvisoryId(UUID.randomUUID());
		row.setRevNo(1);
		row.setReceiptId(receiptId);
		row.setStatus(status);
		row.setRulesVersion("virtual-rules");
		row.setRowVersion(rowVersion);
		return row;
	}

	private static AdvisoryCveCandidate cveCandidate() {
		AdvisoryCveCandidate row = new AdvisoryCveCandidate();
		row.setCveId("CVE-2031-0201");
		row.setSeq(1);
		row.setOccurrences(1);
		row.setFirstLine(2);
		return row;
	}

	private static AdvisoryAffectedCandidate candidate() {
		AdvisoryAffectedCandidate row = new AdvisoryAffectedCandidate();
		row.setSeq(1);
		row.setVendorRaw("Example");
		row.setProductRaw("Sample Server");
		row.setAffectedRaw("2.4.0 ~ 2.4.61");
		row.setFixedVersion("2.4.62");
		row.setForm("TABLE");
		row.setLineNo(5);
		row.setEvidence("Sample Server 2.4.0 ~ 2.4.61");
		row.setConditions(new JsonbValue("[{\"kind\":\"RANGE\",\"lower\":\"2.4.0\",\"lowerInclusive\":true,"
				+ "\"upper\":\"2.4.61\",\"upperInclusive\":true,\"flags\":[]}]"));
		return row;
	}

}
