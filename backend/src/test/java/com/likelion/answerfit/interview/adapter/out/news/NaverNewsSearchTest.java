package com.likelion.answerfit.interview.adapter.out.news;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.likelion.answerfit.interview.application.port.out.NewsSearch;
import com.likelion.answerfit.interview.application.port.out.NewsSearch.NewsItem;

class NaverNewsSearchTest {

    private static final String REQUEST =
            "https://naverapihub.apigw.ntruss.com/search/v1/news?query=%ED%81%B4%EB%9D%BC%EC%9A%B0%EB%93%9C&display=50&sort=date";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final NaverNewsSearch search = new NaverNewsSearch(builder, "id", "secret");

    @Test
    void 키를_헤더로_보내고_태그와_엔티티를_벗긴_기사를_돌려준다() throws Exception {
        server.expect(requestTo(REQUEST)).andExpect(header("X-NCP-APIGW-API-KEY-ID", "id"))
                .andExpect(header("X-NCP-APIGW-API-KEY", "secret"))
                .andRespond(withSuccess("""
                        {"items":[
                          {"title":"<b>클라우드</b> 비용 &quot;절감&quot;","originallink":"https://www.zdnet.co.kr/view/1",
                           "link":"https://n.news.naver.com/1","description":"설명 &amp; 요약",
                           "pubDate":"Thu, 03 Dec 2026 10:00:00 +0900"},
                          {"title":"원문 없음","originallink":"","link":"https://n.news.naver.com/2","description":"요약",
                           "pubDate":"Thu, 03 Dec 2026 09:00:00 +0900"},
                          {"title":"날짜 깨짐","originallink":"https://a.com/3","link":"","description":"요약","pubDate":"어제"}
                        ]}
                        """, MediaType.APPLICATION_JSON));

        assertThat(search.search("클라우드", 50)).containsExactly(
                new NewsItem("클라우드 비용 \"절감\"", "설명 & 요약", "zdnet.co.kr", "https://www.zdnet.co.kr/view/1",
                        Instant.parse("2026-12-03T01:00:00Z")),
                new NewsItem("원문 없음", "요약", "n.news.naver.com", "https://n.news.naver.com/2",
                        Instant.parse("2026-12-03T00:00:00Z")));
        server.verify();
    }

    @Test
    void API_HUB가_JSON을_text_plain으로_보내도_읽는다() throws Exception {
        // 실제 API HUB 응답은 본문이 JSON인데 Content-Type이 text/plain;charset=UTF-8이고, items 밖의 필드도 함께 온다.
        server.expect(requestTo(REQUEST)).andRespond(withSuccess("""
                {"lastBuildDate":"Wed, 09 Dec 2026 17:45:47 +0900","total":515607,"start":1,"display":50,"items":[
                  {"title":"AI 규제","originallink":"https://www.zdnet.co.kr/view/9","link":"https://n.news.naver.com/9",
                   "description":"요약","pubDate":"Wed, 09 Dec 2026 17:00:00 +0900"}
                ]}
                """, MediaType.parseMediaType("text/plain;charset=UTF-8")));

        assertThat(search.search("클라우드", 50)).containsExactly(new NewsItem("AI 규제", "요약", "zdnet.co.kr",
                "https://www.zdnet.co.kr/view/9", Instant.parse("2026-12-09T08:00:00Z")));
    }

    @Test
    void charset이_없는_text_plain이어도_UTF_8_한글이_깨지지_않는다() throws Exception {
        // charset 없는 text/plain을 글자로 받으면 Spring이 ISO-8859-1로 읽어 한글이 깨진다.
        byte[] body = """
                {"items":[{"title":"딥페이크 규제","originallink":"https://www.zdnet.co.kr/view/7","link":"",
                  "description":"개인정보 침해 우려","pubDate":"Wed, 09 Dec 2026 17:00:00 +0900"}]}
                """.getBytes(StandardCharsets.UTF_8);
        server.expect(requestTo(REQUEST)).andRespond(withSuccess(body, MediaType.TEXT_PLAIN));

        assertThat(search.search("클라우드", 50)).extracting(NewsItem::title, NewsItem::summary)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("딥페이크 규제", "개인정보 침해 우려"));
    }

    @Test
    void UTF_8_BOM이_붙은_JSON도_읽는다() throws Exception {
        byte[] json = """
                {"items":[{"title":"AI 일자리","originallink":"https://www.zdnet.co.kr/view/8","link":"",
                  "description":"요약","pubDate":"Wed, 09 Dec 2026 17:00:00 +0900"}]}
                """.getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[json.length + 3];
        body[0] = (byte) 0xEF;
        body[1] = (byte) 0xBB;
        body[2] = (byte) 0xBF;
        System.arraycopy(json, 0, body, 3, json.length);
        server.expect(requestTo(REQUEST)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThat(search.search("클라우드", 50)).extracting(NewsItem::title).containsExactly("AI 일자리");
    }

    @Test
    void items의_null_항목은_건너뛴다() throws Exception {
        server.expect(requestTo(REQUEST)).andRespond(withSuccess("""
                {"items":[null,{"title":"망 사용료","originallink":"https://www.zdnet.co.kr/view/6","link":"",
                  "description":"요약","pubDate":"Wed, 09 Dec 2026 17:00:00 +0900"},null]}
                """, MediaType.parseMediaType("text/plain;charset=UTF-8")));

        assertThat(search.search("클라우드", 50)).extracting(NewsItem::title).containsExactly("망 사용료");
    }

    @Test
    void 응답이_JSON이_아니면_Unavailable() {
        server.expect(requestTo(REQUEST)).andRespond(withSuccess("<html>점검 중</html>", MediaType.TEXT_HTML));

        assertThatThrownBy(() -> search.search("클라우드", 50)).isInstanceOf(NewsSearch.Unavailable.class);
    }

    @Test
    void 키가_없으면_부르지_않고_Unavailable() {
        NaverNewsSearch blank = new NaverNewsSearch(RestClient.builder(), "", "");

        assertThatThrownBy(() -> blank.search("클라우드", 50)).isInstanceOf(NewsSearch.Unavailable.class);
    }

    @Test
    void 키가_거절되거나_서버가_실패하면_Unavailable() {
        server.expect(requestTo(REQUEST)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> search.search("클라우드", 50)).isInstanceOf(NewsSearch.Unavailable.class);

        server.reset();
        server.expect(requestTo(REQUEST)).andRespond(withServerError());
        assertThatThrownBy(() -> search.search("클라우드", 50)).isInstanceOf(NewsSearch.Unavailable.class);
    }
}
