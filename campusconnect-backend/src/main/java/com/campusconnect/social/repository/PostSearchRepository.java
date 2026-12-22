package com.campusconnect.social.repository;

import com.campusconnect.social.api.PostSearchCriteria;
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
 * NATIVE SQL: @SQLRestriction does NOT apply here, so "p.deleted_at IS NULL" is written by hand (Phase E warning).
 * Only fixed SQL constants are concatenated; every value is a bound parameter.
 */
@Repository
public class PostSearchRepository {

    private static final String MATCH = "MATCH(p.content) AGAINST (:q IN BOOLEAN MODE)";

    private final NamedParameterJdbcTemplate jdbc;

    public PostSearchRepository(DataSource dataSource, @Value("${app.search.query-timeout-seconds:3}") int timeoutSeconds) {
        JdbcTemplate template = new JdbcTemplate(dataSource);
        template.setQueryTimeout(timeoutSeconds);
        this.jdbc = new NamedParameterJdbcTemplate(template);
    }

    /** Filter-only mode. Plans: PRIMARY backwards, or idx_posts_collab for open collab posts. */
    public List<Long> byFilters(PostSearchCriteria c, String type, long before, int fetch) {
        MapSqlParameterSource p = new MapSqlParameterSource("before", before).addValue("lim", fetch);
        String sql = "SELECT p.id FROM posts p WHERE p.deleted_at IS NULL AND p.id < :before" + filters(c, type, p)
                + " ORDER BY p.id DESC LIMIT :lim";
        return jdbc.query(sql, p, (rs, i) -> rs.getLong(1));
    }

    /** Keyword mode. Plan: ft_posts_content. */
    public List<Long> ranked(PostSearchCriteria c, String type, int offset, int fetch) {
        MapSqlParameterSource p = new MapSqlParameterSource("q", c.fulltext()).addValue("off", offset).addValue("lim", fetch);
        String sql = "SELECT p.id FROM posts p WHERE p.deleted_at IS NULL AND " + MATCH + filters(c, type, p)
                + " ORDER BY " + MATCH + " DESC, p.id DESC LIMIT :lim OFFSET :off";
        return jdbc.query(sql, p, (rs, i) -> rs.getLong(1));
    }

    private static String filters(PostSearchCriteria c, String type, MapSqlParameterSource p) {
        StringBuilder sb = new StringBuilder();
        if (c.collabOpen()) sb.append(" AND p.collab_status = 'OPEN'");        // idx_posts_collab
        if (type != null) {                                                      // narrowing only: no index (Phase E, E3)
            sb.append(" AND p.type = :type");
            p.addValue("type", type);
        }
        Set<Long> skillIds = new LinkedHashSet<>(c.skillIds());
        if (!skillIds.isEmpty()) {
            // Posts that need ALL these skills. Plan: idx_post_skills_skill (skill_id, post_id), covering.
            sb.append(" AND p.id IN (SELECT ps.post_id FROM post_skills ps WHERE ps.skill_id IN (:skillIds)"
                    + " GROUP BY ps.post_id HAVING COUNT(DISTINCT ps.skill_id) = :skillCount)");
            p.addValue("skillIds", skillIds).addValue("skillCount", skillIds.size());
        }
        return sb.toString();
    }
}