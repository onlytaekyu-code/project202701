package com.security.web.advisory;

/**
 * 업로드 파일이 공지 XLSX 조건을 만족하지 않음. 사유 이름은 API fieldErrors(file)의 code로 나간다.
 * 메시지는 고정 문구이며 파일 내용·시트 이름을 넣지 않는다.
 */
public class WorkbookRejectedException extends Exception {

	private static final long serialVersionUID = 1L;

	/** 거부 사유. 한도 값은 {@link AdvisoryWorkbookInspector}와 같다. */
	public enum Reason {
		NOT_XLSX("XLSX 파일만 올릴 수 있습니다."),
		ENCRYPTED("암호가 걸린 파일은 올릴 수 없습니다. 암호를 해제한 뒤 다시 올려 주세요."),
		MACRO_NOT_ALLOWED("매크로가 포함된 파일은 올릴 수 없습니다."),
		UNREADABLE("파일을 읽을 수 없습니다. 손상되었거나 허용 범위를 넘는 파일입니다."),
		EMPTY("시트가 없거나 내용이 없는 파일입니다."),
		TOO_MANY_SHEETS("시트가 너무 많습니다(최대 20개)."),
		TOO_MANY_ROWS("시트의 행이 너무 많습니다(시트당 최대 5,000행)."),
		TOO_MANY_COLUMNS("시트의 열이 너무 많습니다(최대 100열)."),
		TOO_LARGE("파일이 너무 큽니다(최대 20MB)."),
		EMPTY_FILE("빈 파일입니다.");

		private final String message;

		Reason(String message) {
			this.message = message;
		}

		public String message() {
			return message;
		}
	}

	private final Reason reason;

	public WorkbookRejectedException(Reason reason) {
		super(reason.name());
		this.reason = reason;
	}

	public WorkbookRejectedException(Reason reason, Throwable cause) {
		super(reason.name(), cause);
		this.reason = reason;
	}

	public Reason reason() {
		return reason;
	}

}
