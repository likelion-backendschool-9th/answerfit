import { expect, it } from "vitest";
import { isMemberOnly } from "@/app/_lib/paths";

it.each([
  ["/interviews/new", true],
  ["/interviews/abc/result", true],
  ["/archive", true],
  ["/archive/q1", true],
  ["/experiences", true],
  ["/notices/3", true],
  ["/my", true],
  ["/my/settings", true],
  ["/", false],
  ["/guide", false],
  ["/login", false],
  ["/signup", false],
  ["/myself", false],
  ["/archives", false],
])("%s 회원 전용 여부는 %s", (pathname, expected) => {
  expect(isMemberOnly(pathname)).toBe(expected);
});
