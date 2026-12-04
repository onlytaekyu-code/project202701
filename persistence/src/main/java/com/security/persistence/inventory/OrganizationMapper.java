package com.security.persistence.inventory;

import java.util.List;
import java.util.UUID;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.security.persistence.inventory.InventoryRows.CompanyRow;
import com.security.persistence.inventory.InventoryRows.HistoryRow;
import com.security.persistence.inventory.InventoryRows.NameRow;
import com.security.persistence.inventory.InventoryRows.SystemRow;
import com.security.persistence.inventory.InventoryRows.TeamRow;
import com.security.persistence.inventory.InventoryWrites.SystemWrite;
import com.security.persistence.type.JsonbValue;

/**
 * 회사·팀·시스템과 조직 변경 이력(sub01 DEV-03-01, SCR-07, V011).
 * 검색 패턴은 서비스가 LikePatterns로 escape한 값이고, 정렬 키는 서비스가 허용 목록에서 고른 고정 값이다(§8.1).
 */
@Mapper
public interface OrganizationMapper {

	// ------------------------------------------------------------------ 회사

	List<CompanyRow> selectCompanies();

	CompanyRow selectCompany(@Param("id") UUID id);

	CompanyRow selectCompanyForUpdate(@Param("id") UUID id);

	List<NameRow> selectCompanyNames();

	UUID insertCompany(@Param("name") String name, @Param("nameNorm") String nameNorm, @Param("note") String note,
			@Param("actorId") UUID actorId);

	int updateCompany(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("name") String name, @Param("nameNorm") String nameNorm, @Param("note") String note,
			@Param("actorId") UUID actorId);

	int updateCompanyStatus(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("status") String status, @Param("actorId") UUID actorId);

	int deleteCompany(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion);

	long countTeamsOfCompany(@Param("companyId") UUID companyId);

	// ------------------------------------------------------------------ 팀

	List<TeamRow> selectTeams();

	TeamRow selectTeam(@Param("id") UUID id);

	TeamRow selectTeamForUpdate(@Param("id") UUID id);

	List<NameRow> selectTeamNames(@Param("companyId") UUID companyId);

	UUID insertTeam(@Param("companyId") UUID companyId, @Param("name") String name, @Param("nameNorm") String nameNorm,
			@Param("note") String note, @Param("actorId") UUID actorId);

	int updateTeam(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("name") String name, @Param("nameNorm") String nameNorm, @Param("note") String note,
			@Param("actorId") UUID actorId);

	int updateTeamStatus(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("status") String status, @Param("actorId") UUID actorId);

	int deleteTeam(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion);

	long countSystemsOfTeam(@Param("teamId") UUID teamId);

	// ------------------------------------------------------------------ 시스템

	/**
	 * @param namePattern 시스템명·코드 ILIKE 패턴(escape 완료). null이면 전체
	 * @param includeRetired false이고 status가 없으면 폐기 시스템을 뺀다(트리 "미사용·폐기 포함"과 같은 기준, D-066)
	 */
	long countSystems(@Param("companyId") UUID companyId, @Param("teamId") UUID teamId,
			@Param("namePattern") String namePattern, @Param("environment") String environment,
			@Param("status") String status, @Param("includeRetired") boolean includeRetired);

	/**
	 * @param sortKey 허용 정렬 키(systemCode, name, environment, status, updatedAt). XML의 choose로만 SQL에 들어간다
	 */
	List<SystemRow> selectSystems(@Param("companyId") UUID companyId, @Param("teamId") UUID teamId,
			@Param("namePattern") String namePattern, @Param("environment") String environment,
			@Param("status") String status, @Param("includeRetired") boolean includeRetired,
			@Param("sortKey") String sortKey, @Param("desc") boolean desc,
			@Param("limit") int limit, @Param("offset") long offset);

	/** 트리 표시용 전체 시스템(이름·코드·상태만). */
	List<SystemRow> selectSystemTree();

	SystemRow selectSystem(@Param("id") UUID id);

	SystemRow selectSystemForUpdate(@Param("id") UUID id);

	List<NameRow> selectSystemNames(@Param("teamId") UUID teamId);

	UUID insertSystem(@Param("w") SystemWrite write, @Param("actorId") UUID actorId);

	int updateSystem(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("w") SystemWrite write, @Param("actorId") UUID actorId);

	int updateSystemStatus(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("status") String status, @Param("reason") String reason, @Param("actorId") UUID actorId);

	int deleteSystem(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion);

	long countAssetsOfSystem(@Param("systemId") UUID systemId);

	long countSoftwareOfSystem(@Param("systemId") UUID systemId);

	// ------------------------------------------------------------------ 이력

	/**
	 * @param objectType COMPANY, TEAM, SYSTEM
	 * @param changeType CREATE, UPDATE, MOVE, STATUS, DELETE
	 */
	int insertHistory(@Param("objectType") String objectType, @Param("objectId") UUID objectId,
			@Param("changeType") String changeType, @Param("beforeValue") JsonbValue beforeValue,
			@Param("afterValue") JsonbValue afterValue, @Param("reason") String reason, @Param("actorId") UUID actorId);

	List<HistoryRow> selectHistory(@Param("objectType") String objectType, @Param("objectId") UUID objectId,
			@Param("limit") int limit);

}
