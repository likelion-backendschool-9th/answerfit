import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { expect, it } from "vitest";
import { Markdown } from "@/components/ui/Markdown/Markdown";

const render = (source: string) => renderToStaticMarkup(createElement(Markdown, null, source));

it("굵게·목록·코드·표를 서식대로 그린다", () => {
  const html = render("**인덱스**는\n\n- B+Tree\n- 정렬\n\n`O(log N)`\n\n```sql\nselect 1;\n```\n\n| 이름 | 값 |\n| --- | --- |\n| a | 1 |");
  expect(html).toContain("<strong>인덱스</strong>");
  expect(html).toContain("<li>B+Tree</li>");
  expect(html).toContain("<code>O(log N)</code>");
  expect(html).toContain("select 1;");
  expect(html).toContain("<table>");
});

it("HTML 태그는 그리지 않는다", () => {
  const html = render('앞 <script>alert(1)</script> <img src=x onerror="alert(1)"> 뒤');
  expect(html).not.toContain("<script");
  expect(html).not.toContain("<img");
  expect(html).not.toContain("onerror");
});

it("줄바꿈 하나로 나눈 기존 답안도 줄을 바꾼다", () => {
  expect(render("첫 줄\n둘째 줄")).toContain("첫 줄<br/>");
});

it("이미지는 바깥 주소를 불러오지 않고 대체 글만 남긴다", () => {
  const html = render("![구조도](https://example.com/a.png)");
  expect(html).not.toContain("<img");
  expect(html).toContain("구조도");
});

it("위험한 주소는 지우고 바깥 링크는 새 탭에서 연다", () => {
  expect(render("[열기](javascript:alert(1))")).not.toContain("javascript:");
  expect(render("[문서](https://example.com)")).toContain('href="https://example.com" target="_blank" rel="noopener noreferrer"');
});
