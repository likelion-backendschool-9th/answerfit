import { describe, expect, it } from "vitest";
import { roParticle } from "@/components/ui/SearchNote/SearchNote";

describe("roParticle", () => {
  it("받침에 맞춰 로/으로를 고른다", () => {
    expect(roParticle("데이터베이스")).toBe("로");
    expect(roParticle("운영체제")).toBe("로");
    expect(roParticle("알고리즘")).toBe("으로");
    expect(roParticle("레디스 캐시 서울")).toBe("로");
    expect(roParticle("sql")).toBe("로");
  });
});
