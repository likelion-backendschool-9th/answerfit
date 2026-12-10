package com.likelion.answerfit.global.search;

import java.util.List;

/**
 * 검색에 걸린 항목의 ID. 목록은 화면이 이미 가지고 있으므로 ID만 돌려준다.
 *
 * @param interpretedKeyword 검색어를 사전의 이 말로 넓혀 찾았다. 넓히지 않았으면 null
 */
public record SearchHits<T>(List<T> ids, String interpretedKeyword) {

    public SearchHits {
        ids = List.copyOf(ids);
    }
}
