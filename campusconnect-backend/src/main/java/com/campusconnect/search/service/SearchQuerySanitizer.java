package com.campusconnect.search.service;

import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * User text -> a SAFE MySQL boolean-mode string like "+react* +spring*".
 *
 * Why: in BOOLEAN MODE the characters + - ( ) * " @ ~ < > are OPERATORS. Raw user text can throw syntax errors
 * or change the meaning of the query. This is NOT SQL injection (values are bound parameters), it is query-SYNTAX
 * injection, and the fix is to never forward raw text: we keep only letter/digit "words" and add the operators ourselves.
 *
 * Also drops: words shorter than 2 (below innodb_ft_min_token_size), words longer than 30, and InnoDB's
 * default stopwords. A stopword marked required (+the*) makes InnoDB return NOTHING, so one "how" would empty the result.
 */
@Component
public class SearchQuerySanitizer {

    static final int MAX_TOKENS = 8, MIN_TOKEN_LEN = 2, MAX_TOKEN_LEN = 30;

    /** InnoDB's built-in list (INNODB_FT_DEFAULT_STOPWORD). Verify against your MySQL version, see "Run aur verify". */
    static final Set<String> STOPWORDS = Set.of("a", "about", "an", "are", "as", "at", "be", "by", "com", "de", "en",
            "for", "from", "how", "i", "in", "is", "it", "la", "of", "on", "or", "that", "the", "this", "to", "was",
            "what", "when", "where", "who", "will", "with", "und", "www");

    // \p{M} keeps combining marks, so Devanagari words (letter + vowel signs) are not split in the middle.
    private static final Pattern NOT_WORD = Pattern.compile("[^\\p{L}\\p{M}\\p{N}_]+");

    /** @return the boolean-mode query, or empty if nothing usable is left (caller answers 400). */
    public Optional<String> toBooleanQuery(String raw) {
        if (raw == null) return Optional.empty();
        Set<String> tokens = new LinkedHashSet<>();                          // dedupe, keep first-seen order
        for (String t : NOT_WORD.split(raw.toLowerCase(Locale.ROOT))) {
            if (t.length() < MIN_TOKEN_LEN || t.length() > MAX_TOKEN_LEN || STOPWORDS.contains(t)) continue;
            tokens.add(t);
            if (tokens.size() == MAX_TOKENS) break;                          // bounded work per query
        }
        if (tokens.isEmpty()) return Optional.empty();
        return Optional.of(tokens.stream().map(t -> "+" + t + "*").collect(Collectors.joining(" ")));   // every word required, prefix match
    }
}