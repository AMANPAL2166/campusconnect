package com.campusconnect.profile.repository;

import com.campusconnect.profile.api.PeopleSearchCriteria;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Dynamic filters => native SQL. SAFE: every SQL fragment below is a fixed constant, and every VALUE is a bound
 * parameter. User text never becomes SQL. (A malformed boolean-mode STRING can still raise a MySQL error, which is
 * why the search module sanitizes it first.)
 * The users join is deliberate: suspended, unverified and deleted accounts must not be searchable.
 */
@Repository
public class PeopleSearchRepository {

    private static final String FROM_ACTIVE =
            " FROM profiles p JOIN users u ON u.id = p.user_id AND u.deleted_at IS NULL AND u.status = 'ACTIVE' ";
    private static final String MATCH = "MATCH(p.display_name, p.bio) AGAINST (:q IN BOOLEAN MODE)";

    private final NamedParameterJdbcTemplate jdbc;

    public PeopleSearchRepository(DataSource dataSource, @Value("${app.search.query-timeout-seconds:3}") int timeoutSeconds) {
        JdbcTemplate template = new JdbcTemplate(dataSource);   // joins the caller's transaction (same DataSource)
        template.setQueryTimeout(timeoutSeconds);                // our own template: the shared one keeps no timeout
        this.jdbc = new NamedParameterJdbcTemplate(template);
    }

    /** Filter-only mode. Plan: PRIMARY on profiles backwards, filters applied, stops after `fetch` rows. */
    public List<Long> byFilters(PeopleSearchCriteria c, long before, int fetch) {
        MapSqlParameterSource p = new MapSqlParameterSource("before", before).addValue("lim", fetch);
        String sql = "SELECT p.user_id" + FROM_ACTIVE + "WHERE p.user_id < :before" + filters(c, p)
                + " ORDER BY p.user_id DESC LIMIT :lim";
        return jdbc.query(sql, p, (rs, i) -> rs.getLong(1));
    }

    /** Keyword mode. Plan: ft_profiles. Ties break by user id so the order is deterministic. */
    public List<Long> ranked(PeopleSearchCriteria c, int offset, int fetch) {
        MapSqlParameterSource p = new MapSqlParameterSource("q", c.fulltext()).addValue("off", offset).addValue("lim", fetch);
        String sql = "SELECT p.user_id" + FROM_ACTIVE + "WHERE " + MATCH + filters(c, p)
                + " ORDER BY " + MATCH + " DESC, p.user_id DESC LIMIT :lim OFFSET :off";
        return jdbc.query(sql, p, (rs, i) -> rs.getLong(1));
    }

    private static String filters(PeopleSearchCriteria c, MapSqlParameterSource p) {
        StringBuilder sb = new StringBuilder();
        if (c.department() != null) {
            sb.append(" AND p.department = :dept");                 // idx_profiles_department; ai_ci collation = case-insensitive
            p.addValue("dept", c.department());
        }
        if (c.year() != null) {
            sb.append(" AND p.year_of_study = :year");
            p.addValue("year", c.year());
        }
        Set<Long> skillIds = new LinkedHashSet<>(c.skillIds());
        if (!skillIds.isEmpty()) {
            // AND semantics: a user must own ALL requested skills. Plan: idx_user_skills_skill (skill_id, kind, user_id), covering.
            sb.append(" AND p.user_id IN (SELECT us.user_id FROM user_skills us WHERE us.kind = 'SKILL'"
                    + " AND us.skill_id IN (:skillIds) GROUP BY us.user_id HAVING COUNT(DISTINCT us.skill_id) = :skillCount)");
            p.addValue("skillIds", skillIds).addValue("skillCount", skillIds.size());
        }
        return sb.toString();
    }
}