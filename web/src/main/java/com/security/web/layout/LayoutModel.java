package com.security.web.layout;

import java.util.List;

/**
 * 공통 레이아웃(JSP 헤더·메뉴)에 넘기는 값. JSP EL에서 읽도록 getter를 둔다.
 * 사용자 정보는 표시 이름, 로그인 ID, 역할 이름만 담는다.
 */
public final class LayoutModel {

	private final String environmentLabel;
	private final String dataModeCode;
	private final String dataModeLabel;
	private final String userDisplayName;
	private final String userLoginId;
	private final String userRoleLabels;
	private final List<NavGroup> navGroups;

	LayoutModel(String environmentLabel, String dataModeCode, String dataModeLabel, String userDisplayName,
			String userLoginId, String userRoleLabels, List<NavGroup> navGroups) {
		this.environmentLabel = environmentLabel;
		this.dataModeCode = dataModeCode;
		this.dataModeLabel = dataModeLabel;
		this.userDisplayName = userDisplayName;
		this.userLoginId = userLoginId;
		this.userRoleLabels = userRoleLabels;
		this.navGroups = List.copyOf(navGroups);
	}

	public String getEnvironmentLabel() {
		return environmentLabel;
	}

	/** MOCK, REAL, UNSET. CSS 상태 표시용 고정 값이다. */
	public String getDataModeCode() {
		return dataModeCode;
	}

	public String getDataModeLabel() {
		return dataModeLabel;
	}

	public boolean isAuthenticated() {
		return userLoginId != null;
	}

	public String getUserDisplayName() {
		return userDisplayName;
	}

	public String getUserLoginId() {
		return userLoginId;
	}

	public String getUserRoleLabels() {
		return userRoleLabels;
	}

	public List<NavGroup> getNavGroups() {
		return navGroups;
	}

	/** 메뉴 묶음. 단독 항목은 label이 null인 묶음 하나에 항목 하나다. */
	public static final class NavGroup {

		private final String label;
		private final List<NavLink> links;

		NavGroup(String label, List<NavLink> links) {
			this.label = label;
			this.links = List.copyOf(links);
		}

		public String getLabel() {
			return label;
		}

		public List<NavLink> getLinks() {
			return links;
		}

	}

	/** 메뉴 항목. available이 false면 링크 없이 "준비 중"으로 표시한다. */
	public static final class NavLink {

		private final String label;
		private final String path;
		private final boolean available;
		private final boolean active;

		NavLink(String label, String path, boolean available, boolean active) {
			this.label = label;
			this.path = path;
			this.available = available;
			this.active = active;
		}

		public String getLabel() {
			return label;
		}

		public String getPath() {
			return path;
		}

		public boolean isAvailable() {
			return available;
		}

		public boolean isActive() {
			return active;
		}

	}

}
