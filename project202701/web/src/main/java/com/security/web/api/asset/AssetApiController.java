package com.security.web.api.asset;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.security.common.api.PageResponse;
import com.security.common.code.AssetEnvironment;
import com.security.common.code.Confidence;
import com.security.common.code.Criticality;
import com.security.common.code.EndpointProtocol;
import com.security.common.code.ExposureClaim;
import com.security.common.code.ExposureType;
import com.security.common.code.OsFamily;
import com.security.web.api.validation.ExpectedRevision;
import com.security.web.api.validation.RequestKey;
import com.security.web.asset.AssetModels.AssetDetail;
import com.security.web.asset.AssetModels.AssetFields;
import com.security.web.asset.AssetModels.AssetQuery;
import com.security.web.asset.AssetModels.AssetSummary;
import com.security.web.asset.AssetModels.ExposureInput;
import com.security.web.asset.AssetModels.SaveOutcome;
import com.security.web.asset.AssetService;
import com.security.web.security.ActorContext;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 자산 API(UI-02, UI-03, 설계서 v1.4 §4.3).
 * <ul>
 * <li>GET /api/v1/assets: 목록(필터·정렬·페이지). page는 0부터 시작한다.</li>
 * <li>GET /api/v1/assets/{id}: 상세</li>
 * <li>POST /api/v1/assets: 등록. 새로 만들면 201, 같은 요청 키의 재요청이면 200(D-027)</li>
 * <li>PATCH /api/v1/assets/{id}: 전체 수정(expectedRevision 필수)</li>
 * <li>POST /api/v1/assets/{id}/deactivation: 비활성화(UI-02-A06, UI-03-A05)</li>
 * <li>POST /api/v1/assets/{id}/exposures: 노출 근거 기록(UI-03-F14). 새로 기록하면 201, 재요청이면 200</li>
 * </ul>
 * 권한은 {@link AssetService}의 메서드 보안이 검사한다(조회 VIEWER, 변경 OPERATOR). 본문의 허용되지 않은 필드는
 * Jackson 설정(fail-on-unknown-properties)으로 400이다. 문자열 길이 상한은 요청 크기를 제한하는 1차 검사이며,
 * 업무 형식(정규화 후 길이, 주소 형식 등)은 서비스가 필드 오류로 응답한다.
 * <p>
 * 보류(D-033): 이전 계획(v1.4)의 화면이다. 침해예방 취약점 관리(sub01)가 같은 경로({@code /api/v1/assets})를 쓰므로
 * {@code legacy-assets} 프로필에서만 등록한다(기본 실행에서는 경로가 없어 404). 코드는 보류 계획 재개 시 참고용으로 남긴다.
 * sub01 자산 API를 만든 뒤에는 이 프로필을 켜면 경로가 겹쳐 기동이 실패하므로, 재개할 때 경로를 먼저 바꾼다.
 */
@RestController
@Profile("legacy-assets")
@RequestMapping("/api/v1/assets")
public class AssetApiController {

	private final AssetService assetService;

	public AssetApiController(AssetService assetService) {
		this.assetService = assetService;
	}

	@GetMapping
	public PageResponse<AssetSummary> search(
			@RequestParam(name = "q", required = false) String q,
			@RequestParam(name = "osFamily", required = false) String osFamily,
			@RequestParam(name = "env", required = false) String env,
			@RequestParam(name = "owner", required = false) String owner,
			@RequestParam(name = "criticality", required = false) String criticality,
			@RequestParam(name = "active", required = false) String active,
			@RequestParam(name = "collectionStatus", required = false) String collectionStatus,
			@RequestParam(name = "lastSuccess", required = false) String lastSuccess,
			@RequestParam(name = "sort", required = false) String sort,
			@RequestParam(name = "direction", required = false) String direction,
			@RequestParam(name = "page", required = false) Integer page,
			@RequestParam(name = "size", required = false) Integer size) {
		return assetService.search(new AssetQuery(q, osFamily, env, owner, criticality, active, collectionStatus,
				lastSuccess, sort, direction, page, size));
	}

	@GetMapping("/{id}")
	public AssetDetail get(@PathVariable("id") UUID id) {
		return assetService.get(id);
	}

	@PostMapping
	public ResponseEntity<AssetDetail> create(@Valid @RequestBody AssetCreateRequest body, HttpServletRequest request) {
		SaveOutcome outcome = assetService.create(body.fields(), body.active(), body.deactivationReason(),
				body.requestKey(), ActorContext.from(request));
		return ResponseEntity.status(outcome.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(outcome.asset());
	}

	@PatchMapping("/{id}")
	public AssetDetail update(@PathVariable("id") UUID id, @Valid @RequestBody AssetUpdateRequest body,
			HttpServletRequest request) {
		return assetService.update(id, body.expectedRevision(), body.fields(), body.active(), body.deactivationReason(),
				body.requestKey(), ActorContext.from(request));
	}

	@PostMapping("/{id}/deactivation")
	public AssetDetail deactivate(@PathVariable("id") UUID id, @Valid @RequestBody AssetDeactivateRequest body,
			HttpServletRequest request) {
		return assetService.deactivate(id, body.expectedRevision(), body.reason(), body.requestKey(),
				ActorContext.from(request));
	}

	@PostMapping("/{id}/exposures")
	public ResponseEntity<AssetDetail> recordExposure(@PathVariable("id") UUID id,
			@Valid @RequestBody ExposureCreateRequest body, HttpServletRequest request) {
		SaveOutcome outcome = assetService.recordExposure(id,
				new ExposureInput(body.exposureType(), body.claim(), body.confidence(), body.checkedOn(), body.note()),
				body.requestKey(), ActorContext.from(request));
		return ResponseEntity.status(outcome.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(outcome.asset());
	}

	/** 등록 요청(UI-03 F01~F09, F06 활성 여부). active가 false면 deactivationReason이 필요하다(서비스 검사). */
	public record AssetCreateRequest(
			@RequestKey String requestKey,
			@Size(max = 200) String name,
			@Size(max = 300) String address,
			OsFamily osFamily,
			AssetEnvironment env,
			EndpointProtocol protocol,
			Integer port,
			@Size(max = 64) String networkZone,
			@Size(max = 200) String ownerName,
			Criticality criticality,
			@Size(max = 2000) String description,
			@NotNull(message = "필수 값입니다.") Boolean active,
			@Size(max = 1000) String deactivationReason) {

		AssetFields fields() {
			return new AssetFields(name, address, osFamily, env, protocol, port, networkZone, ownerName, criticality,
					description);
		}
	}

	/** 전체 수정 요청. active가 false면 deactivationReason이 필요하다(서비스 검사). */
	public record AssetUpdateRequest(
			@RequestKey String requestKey,
			@ExpectedRevision Long expectedRevision,
			@Size(max = 200) String name,
			@Size(max = 300) String address,
			OsFamily osFamily,
			AssetEnvironment env,
			EndpointProtocol protocol,
			Integer port,
			@Size(max = 64) String networkZone,
			@Size(max = 200) String ownerName,
			Criticality criticality,
			@Size(max = 2000) String description,
			@NotNull(message = "필수 값입니다.") Boolean active,
			@Size(max = 1000) String deactivationReason) {

		AssetFields fields() {
			return new AssetFields(name, address, osFamily, env, protocol, port, networkZone, ownerName, criticality,
					description);
		}
	}

	/** 비활성화 요청. */
	public record AssetDeactivateRequest(
			@RequestKey String requestKey,
			@ExpectedRevision Long expectedRevision,
			@Size(max = 1000) String reason) {
	}

	/** 노출 근거 기록 요청. checkedOn은 yyyy-MM-dd(Asia/Seoul 날짜). */
	public record ExposureCreateRequest(
			@RequestKey String requestKey,
			ExposureType exposureType,
			ExposureClaim claim,
			Confidence confidence,
			LocalDate checkedOn,
			@Size(max = 2000) String note) {
	}

}
