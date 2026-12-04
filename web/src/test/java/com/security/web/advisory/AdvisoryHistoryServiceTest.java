package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.persistence.advisory.AdvisoryReceiptDetailRow;
import com.security.persistence.advisory.AdvisoryReceiptMapper;
import com.security.persistence.advisory.ImportMappingMapper;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.advisory.UploadBatchRow;
import com.security.persistence.audit.AuditService;
import com.security.persistence.type.JsonbValue;
import com.security.web.advisory.AdvisoryHistoryModels.ReceiptCell;
import com.security.web.advisory.AdvisoryHistoryModels.ReceiptDetail;
import com.security.web.advisory.AdvisoryHistoryModels.ReceiptField;

import tools.jackson.databind.json.JsonMapper;

/**
 * 업로드 이력의 수신 행 상세(SCR-06, D-065): 표준 필드 전체와 원본 셀 전체(매핑하지 않은 열 포함). 가상 값만 쓴다.
 */
class AdvisoryHistoryServiceTest {

	private final UploadBatchMapper uploadBatchMapper = mock(UploadBatchMapper.class);
	private final AdvisoryReceiptMapper receiptMapper = mock(AdvisoryReceiptMapper.class);
	private final AdvisoryHistoryService service = new AdvisoryHistoryService(uploadBatchMapper, receiptMapper,
			mock(ImportMappingMapper.class), mock(AdvisoryFileStore.class), mock(AuditService.class),
			JsonMapper.builder().build());

	private final UUID batchId = UUID.randomUUID();
	private final UUID receiptId = UUID.randomUUID();

	@Test
	void receiptDetailShowsAllFieldsAndRawCellsWithMappedFieldNames() {
		when(uploadBatchMapper.selectById(batchId)).thenReturn(batch("{\"title\": 2, \"content\": 3, \"registered_at\": 4}"));
		AdvisoryReceiptDetailRow row = new AdvisoryReceiptDetailRow();
		row.setId(receiptId);
		row.setSheetName("공지");
		row.setRowNo(7);
		row.setStatus("RECEIVED");
		row.setWarnings(new JsonbValue("[\"SOURCE_MISSING\"]"));
		row.setTitle("가상 공지");
		row.setContent("가상 본문");
		row.setRegisteredRaw("2026.05.01");
		row.setRegisteredOn(LocalDate.of(2026, 5, 1));
		// 이전 형식(c,v,t,f,m)과 새 형식(r,x,k)이 섞여 있어도 읽는다.
		row.setRawCells(new JsonbValue("[{\"c\":2,\"v\":\"가상 공지\",\"t\":\"STRING\",\"f\":false,\"m\":false},"
				+ "{\"c\":3,\"v\":\"가상 본문\",\"t\":\"STRING\",\"f\":false,\"m\":true},"
				+ "{\"c\":6,\"v\":\"\",\"t\":\"STRING\",\"f\":true,\"m\":false,\"x\":\"A1&B1\",\"k\":false},"
				+ "{\"c\":27,\"v\":\"1,235\",\"t\":\"NUMERIC\",\"f\":false,\"m\":false,\"r\":\"1234.5\"},"
				+ "{\"v\":\"열 번호 없음\"}]"));
		when(receiptMapper.selectReceipt(batchId, receiptId)).thenReturn(row);

		ReceiptDetail detail = service.receipt(batchId, receiptId);

		assertThat(detail.rowNumber()).isEqualTo(7);
		assertThat(detail.warnings()).containsExactly("SOURCE_MISSING");
		assertThat(detail.fields()).hasSize(AdvisoryField.values().length);
		assertThat(detail.fields()).filteredOn(field -> "registered_at".equals(field.field())).singleElement()
				.satisfies(field -> {
					assertThat(field.value()).isEqualTo("2026.05.01");
					assertThat(field.parsed()).isEqualTo("2026-05-01");
				});
		assertThat(detail.fields()).filteredOn(field -> "source".equals(field.field()))
				.extracting(ReceiptField::value).containsExactly((String) null);

		assertThat(detail.cells()).extracting(ReceiptCell::letter).containsExactly("B", "C", "F", "AA");
		assertThat(detail.cells()).extracting(ReceiptCell::field).containsExactly("제목", "내용", null, null);
		ReceiptCell noCache = detail.cells().get(2);
		assertThat(noCache.formula()).isTrue();
		assertThat(noCache.noCachedValue()).isTrue();
		assertThat(noCache.formulaText()).isEqualTo("A1&B1");
		assertThat(detail.cells().get(1).merged()).isTrue();
		assertThat(detail.cells().get(3).raw()).isEqualTo("1234.5");
	}

	@Test
	void receiptOfAnotherBatchIsNotFound() {
		when(uploadBatchMapper.selectById(batchId)).thenReturn(batch(null));

		assertThatThrownBy(() -> service.receipt(batchId, receiptId))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
	}

	private UploadBatchRow batch(String fieldMap) {
		UploadBatchRow row = new UploadBatchRow();
		row.setId(batchId);
		row.setKind("ADVISORY");
		row.setStatus("COMMITTED");
		row.setFieldMap(fieldMap == null ? null : new JsonbValue(fieldMap));
		return row;
	}

}
