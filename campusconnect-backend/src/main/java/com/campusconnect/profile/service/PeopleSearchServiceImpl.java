package com.campusconnect.profile.service;

import com.campusconnect.common.pagination.CursorPage;
import com.campusconnect.common.pagination.Cursors;
import com.campusconnect.common.pagination.RankedPaging;
import com.campusconnect.common.storage.ImageUrls;
import com.campusconnect.profile.api.PeopleSearchCriteria;
import com.campusconnect.profile.api.PeopleSearchService;
import com.campusconnect.profile.api.PersonHit;
import com.campusconnect.profile.domain.Profile;
import com.campusconnect.profile.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
class PeopleSearchServiceImpl implements PeopleSearchService {

    private final PeopleSearchRepository search;
    private final ProfileRepository profiles;
    private final UserSkillRepository userSkills;
    private final ImageUrls imageUrls;

    PeopleSearchServiceImpl(PeopleSearchRepository search, ProfileRepository profiles,
                            UserSkillRepository userSkills, ImageUrls imageUrls) {
        this.search = search; this.profiles = profiles; this.userSkills = userSkills; this.imageUrls = imageUrls;
    }

    @Override
    @Transactional(readOnly = true)
    public CursorPage<PersonHit> search(PeopleSearchCriteria c, String cursor, int limit) {
        CursorPage<Long> ids;
        if (c.fulltext() != null) {
            RankedPaging.Window w = RankedPaging.window(cursor, limit);
            ids = RankedPaging.page(search.ranked(c, w.offset(), w.fetchSize()), w);
        } else {
            long before = Cursors.decode(cursor);
            List<Long> fetched = search.byFilters(c, before, limit + 1);
            boolean more = fetched.size() > limit;
            List<Long> page = more ? fetched.subList(0, limit) : fetched;
            ids = new CursorPage<>(page, more ? Cursors.encode(page.get(limit - 1)) : null);
        }
        return new CursorPage<>(hydrate(ids.items()), ids.nextCursor());
    }

    /** 2 batched queries for the whole page (profiles, skills), never one per person. */
    private List<PersonHit> hydrate(List<Long> ids) {
        if (ids.isEmpty()) return List.of();
        Map<Long, Profile> byId = new HashMap<>();
        for (Profile p : profiles.findAllById(ids)) byId.put(p.getUserId(), p);
        Map<Long, List<String>> skills = new HashMap<>();
        for (UserSkillRow r : userSkills.findSkillsOfUsers(ids)) {
            skills.computeIfAbsent(r.userId(), k -> new ArrayList<>()).add(r.name());
        }
        List<PersonHit> out = new ArrayList<>(ids.size());
        for (Long id : ids) {                                        // keep the SEARCH order
            Profile p = byId.get(id);
            if (p == null) continue;
            out.add(new PersonHit(p.getUserId(), p.getDisplayName(), imageUrls.url(p.getAvatarKey()),
                    p.getDepartment(), p.getYearOfStudy(), skills.getOrDefault(id, List.of())));
        }
        return out;
    }
}