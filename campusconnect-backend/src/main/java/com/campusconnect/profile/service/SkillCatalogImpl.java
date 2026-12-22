package com.campusconnect.profile.service;

import com.campusconnect.profile.api.SkillCatalog;
import com.campusconnect.profile.domain.Skill;
import com.campusconnect.profile.repository.SkillRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
class SkillCatalogImpl implements SkillCatalog {

    private final SkillService skillService;
    private final SkillRepository skills;

    SkillCatalogImpl(SkillService skillService, SkillRepository skills) {
        this.skillService = skillService;
        this.skills = skills;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<String, Long> resolveOrCreate(Collection<String> rawNames) {
        // Same race-safe insert-then-select path as PUT /users/me/skills (previous branch).
        return skillService.resolveIds(SkillNames.normalizeAll(new ArrayList<>(rawNames)));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, String> namesByIds(Collection<Long> skillIds) {
        if (skillIds.isEmpty()) return Map.of();
        Map<Long, String> out = new HashMap<>();
        for (Skill s : skills.findAllById(new HashSet<>(skillIds))) out.put(s.getId(), s.getName());
        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<List<Long>> idsIfAllExist(Collection<String> rawNames) {
        List<String> names = SkillNames.normalizeAll(new ArrayList<>(rawNames));
        if (names.isEmpty()) return Optional.of(List.of());
        List<Skill> found = skills.findByNameIn(names);
        if (found.size() != names.size()) return Optional.empty();
        return Optional.of(found.stream().map(Skill::getId).toList());
    }
}