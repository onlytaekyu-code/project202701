package com.security.web.advisory;

import java.util.List;
import java.util.Set;

/**
 * 공지 편집본의 판정 표시(sub01 SCR-04, D-067). {@link DraftRules#computeFlags}가 한 곳에서 계산하고
 * 목록 칩, 편집 화면의 "확인할 것" 목록, 검토 완료 저장·일괄 저장·승인 검사가 모두 같은 결과를 쓴다.
 * <ul>
 * <li>BLOCKER(승인 불가, 화면 표시 "입력 필요"): 고치기 전에는 검토 완료 저장·승인을 할 수 없다.</li>
 * <li>WARNING(확인 권장, 화면 표시 "확인 필요"): 담당자가 확인해야 저장할 수 있다. 조건의 계열 추정·확인 필요는 조건의 [확인],
 * 그 밖의 경고는 [확인함]({@link #ACK_CODES}, 편집본 acks)이다.</li>
 * <li>INFO(참고): 저장을 막지 않는다.</li>
 * </ul>
 * 서버는 화면이 보낸 판정을 믿지 않고 저장·승인 때마다 다시 계산한다.
 */
public final class DraftFlags {

	/** 첨부 파일만 가리키는 공지(영향 제품 절이 첨부만 언급). */
	public static final String ATTACHMENT_ONLY = "ATTACHMENT_ONLY";
	/** CVE·후보 상한을 넘어 일부만 추출함. */
	public static final String TRUNCATED = "TRUNCATED";
	/**
	 * 영향 제품 행이 하나도 없음. CVE·영향 제품 절이 없는 공지(안내 추정)에서만 [확인함]으로 넘어갈 수 있다
	 * (D-052-5를 D-068로 좁힘).
	 */
	public static final String NO_PRODUCTS = "NO_PRODUCTS";
	/** CVE 또는 영향 제품 절이 있는 공지인데 영향 제품 행이 없음(D-068). [확인함]으로 넘어갈 수 없다. */
	public static final String PRODUCTS_REQUIRED = "PRODUCTS_REQUIRED";

	/** [확인함]으로 확인하는 경고 코드. 편집본 acks에는 이 코드만 남긴다. */
	public static final Set<String> ACK_CODES = Set.of(ATTACHMENT_ONLY, TRUNCATED, NO_PRODUCTS);

	private DraftFlags() {
	}

	public enum Severity {
		BLOCKER, WARNING, INFO
	}

	/**
	 * 판정 표시 하나.
	 *
	 * @param code         표시 코드(검사 오류 코드 또는 {@link #ACK_CODES} 등)
	 * @param severity     등급
	 * @param path         관련 입력 위치(예: products[2].conditions[0].upper). 화면이 해당 칸으로 이동하는 데 쓴다.
	 * @param message      사용자에게 보일 문장
	 * @param ackable      [확인함]으로 확인하는 경고인지
	 * @param acknowledged 확인함 표시가 되어 있는지(확인한 경고는 저장을 막지 않는다)
	 */
	public record DraftFlag(String code, Severity severity, String path, String message, boolean ackable,
			boolean acknowledged) {

		/** 검토 완료 저장·승인을 막는지. */
		public boolean blocking() {
			return severity == Severity.BLOCKER || (severity == Severity.WARNING && !acknowledged);
		}
	}

	/**
	 * 편집본 밖의 판정 입력.
	 *
	 * @param candidateChanged 다시 추출로 자동 후보가 바뀐 뒤 편집본을 다시 저장하지 않음
	 * @param attachmentOnly   영향 제품 절이 첨부 파일만 가리킴(1판만)
	 * @param truncated        상한 초과로 일부만 추출(1판만)
	 * @param affectedSection  본문에서 영향 제품 절을 찾음
	 * @param conflicts        다른 공지 승인 규칙과 상충하는 (CVE, 제품) 수(관리자가 승인 때 확인)
	 */
	public record ReviewSignals(boolean candidateChanged, boolean attachmentOnly, boolean truncated,
			boolean affectedSection, int conflicts) {

		public static final ReviewSignals NONE = new ReviewSignals(false, false, false, false, 0);
	}

	/**
	 * 목록·일괄 처리용 요약.
	 *
	 * @param blockers 승인 불가 수
	 * @param warnings 확인하지 않은 확인 권장 수
	 * @param infos    참고 수
	 */
	public record FlagSummary(int blockers, int warnings, int infos) {

		public boolean clear() {
			return blockers == 0 && warnings == 0;
		}
	}

	public static FlagSummary summarize(List<DraftFlag> flags) {
		int blockers = 0;
		int warnings = 0;
		int infos = 0;
		for (DraftFlag flag : flags) {
			switch (flag.severity()) {
				case BLOCKER -> blockers++;
				case WARNING -> warnings += flag.acknowledged() ? 0 : 1;
				case INFO -> infos++;
			}
		}
		return new FlagSummary(blockers, warnings, infos);
	}

}
