package com.campusconnect.search.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SearchQuerySanitizerTest {

    private final SearchQuerySanitizer s = new SearchQuerySanitizer();

    private String q(String raw) { return s.toBooleanQuery(raw).orElse("<empty>"); }

    @Test void everyWordIsRequired_andPrefixMatched() { assertThat(q("React  Spring Boot")).isEqualTo("+react* +spring* +boot*"); }

    @Test void booleanOperatorsAreStripped_notForwarded() {
        assertThat(q("\"+-<>()~*@ react")).isEqualTo("+react*");
        assertThat(q("react) OR (1=1")).isEqualTo("+react*");     // 'or' is a stopword, '1' too short
    }

    @Test void stopwordsAreDropped() { assertThat(q("how to learn react")).isEqualTo("+learn* +react*"); }

    @Test void tooShortWordsAreDropped() { assertThat(q("c r go")).isEqualTo("+go*"); }

    @Test void nothingUsableMeansEmpty() {
        assertThat(q("the of a")).isEqualTo("<empty>");
        assertThat(q("+-*()")).isEqualTo("<empty>");
        assertThat(s.toBooleanQuery(null)).isEmpty();
    }

    @Test void duplicatesCollapse_andWordsAreCapped() {
        assertThat(q("react React REACT")).isEqualTo("+react*");
        assertThat(q("aa bb cc dd ee ff gg hh ii jj kk ll").split(" ")).hasSize(SearchQuerySanitizer.MAX_TOKENS);
    }

    @Test void overlongWordsAreDropped() { assertThat(q("x".repeat(31) + " react")).isEqualTo("+react*"); }

    @Test void hyphensAndDotsSplitWords_underscoreStays() {
        assertThat(q("scikit-learn node.js")).isEqualTo("+scikit* +learn* +node* +js*");
        assertThat(q("snake_case")).isEqualTo("+snake_case*");
    }

    @Test void unicodeWordsSurvive_includingCombiningMarks() {
        assertThat(q("Zoë")).isEqualTo("+zoë*");
        assertThat(q("नमस्ते")).isEqualTo("+नमस्ते*");              // one word, not split at the vowel signs
    }
}