import { readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

const css = readFileSync(join(__dirname, "../../features/interview/components/CameraStage/CameraStage.module.css"), "utf8");

/** 주석을 뺀 규칙의 선택자와 선언 */
const rules = [...css.replace(/\/\*[\s\S]*?\*\//g, "").matchAll(/([^{}]+)\{([^}]*)\}/g)].map(([, selector, body]) => ({ selector: selector.trim(), body }));

describe("카메라 화면 배치", () => {
  // 면접실은 .stage를 화면 전체(position: absolute)로 덮는다. production 빌드는 CSS 파일 순서가 바뀔 수 있어서,
  // 우선순위가 같으면 카메라 화면의 기본값(position: relative)이 이겨 폭이 0이 되고 얼굴이 사라졌다
  it("바깥 상자 기본 배치는 우선순위 0이라 CSS 순서와 상관없이 쓰는 쪽 클래스가 이긴다", () => {
    const stage = rules.filter(({ selector }) => selector.includes(".stage") && !selector.includes(" "));

    expect(stage.some(({ body }) => /\bposition\s*:\s*relative/.test(body))).toBe(true);
    for (const { selector } of stage) expect(selector).toBe(":where(.stage)");
  });
});
