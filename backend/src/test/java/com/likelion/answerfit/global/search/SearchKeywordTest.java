package com.likelion.answerfit.global.search;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SearchKeywordTest {

    @ParameterizedTest
    @ValueSource(strings = {"디비", "DB", "d b", "database", "데이터벵ㅣ스", "데이타베이스", "epdlxjqpdltm"})
    void 비슷한_말을_데이터베이스로_넓힌다(String typed) {
        SearchKeyword keyword = SearchKeyword.of(typed);

        assertThat(keyword.terms()).contains("데이터베이스", "db", "디비", "database");
        assertThat(keyword.interpreted()).isEqualTo("데이터베이스");
    }

    @Test
    void 대표어를_그대로_치면_해석을_따로_보이지_않는다() {
        SearchKeyword keyword = SearchKeyword.of("데이터 베이스");

        assertThat(keyword.terms().getFirst()).isEqualTo("데이터베이스");
        assertThat(keyword.interpreted()).isNull();
    }

    @Test
    void 사전에_없는_말은_친_그대로만_찾는다() {
        assertThat(SearchKeyword.of("  자기 소개 ").terms()).containsExactly("자기소개");
        assertThat(SearchKeyword.of("자기소개서 첨삭").interpreted()).isNull();
    }

    @Test
    void 짧은_말은_오타를_보정하지_않는다() {
        // test는 rest와 한 글자 차이지만 4글자라 넓히지 않는다
        assertThat(SearchKeyword.of("tesp").interpreted()).isNull();
        assertThat(SearchKeyword.of("osx").interpreted()).isNull();
    }

    @Test
    void 빈_검색어는_검색하지_않는다() {
        assertThat(SearchKeyword.of(" 　").isEmpty()).isTrue();
        assertThat(SearchKeyword.of(null).isEmpty()).isTrue();
    }

    @Test
    void 공백을_지운_글에서_어느_말이든_찾으면_맞는다() {
        SearchKeyword keyword = SearchKeyword.of("디비");

        assertThat(keyword.matches("관계형 DB 설계", null)).isTrue();
        assertThat(keyword.matches("데이터 베이스 정규화")).isTrue();
        assertThat(keyword.matches("운영체제")).isFalse();
    }

    @Test
    void LIKE_특수문자를_이스케이프한다() {
        assertThat(SearchKeyword.likePattern("50%_!")).isEqualTo("%50!%!_!!%");
    }
}
