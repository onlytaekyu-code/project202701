package com.security.persistence.advisory;

/**
 * advisory_cve_candidate 행(등록·조회 공용).
 */
public class AdvisoryCveCandidate {

	private String cveId;
	private int seq;
	private int occurrences;
	private int firstLine;

	public String getCveId() {
		return cveId;
	}

	public void setCveId(String cveId) {
		this.cveId = cveId;
	}

	public int getSeq() {
		return seq;
	}

	public void setSeq(int seq) {
		this.seq = seq;
	}

	public int getOccurrences() {
		return occurrences;
	}

	public void setOccurrences(int occurrences) {
		this.occurrences = occurrences;
	}

	public int getFirstLine() {
		return firstLine;
	}

	public void setFirstLine(int firstLine) {
		this.firstLine = firstLine;
	}

}
