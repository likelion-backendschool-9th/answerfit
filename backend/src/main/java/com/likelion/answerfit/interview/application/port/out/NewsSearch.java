package com.likelion.answerfit.interview.application.port.out;

import java.time.Instant;
import java.util.List;

/** PT 면접의 기사 후보를 찾는 외부 뉴스 검색. 최신순으로 돌려준다. */
public interface NewsSearch {

    List<NewsItem> search(String query, int count) throws Unavailable;

    /** title·summary는 태그와 HTML 엔티티를 벗긴 글이다. press는 원문 주소의 도메인이다. */
    record NewsItem(String title, String summary, String press, String url, Instant publishedAt) {}

    /** 키가 없거나, 검색 서버가 거절·실패했다. */
    final class Unavailable extends Exception {
        public Unavailable(String message) {
            super(message);
        }
    }
}
