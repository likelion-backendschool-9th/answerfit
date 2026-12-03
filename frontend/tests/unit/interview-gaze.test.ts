import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { addMiss, addSample, EMPTY_TALLY, facesFront, GAZE, gazeScore, headAngles, type GazeSample } from "@/features/interview/gaze";
import { WASM_URL } from "@/features/interview/useGaze";

const front: GazeSample = { yaw: 5, pitch: 5, eyeLook: 0.1 };
const tally = (samples: GazeSample[]) => samples.reduce(addSample, EMPTY_TALLY);
const repeat = (sample: GazeSample, count: number) => Array.from({ length: count }, () => sample);

describe("정면 판정", () => {
  it.each([
    [front, true],
    [{ yaw: 15, pitch: 15, eyeLook: 0.49 }, true],
    [{ yaw: 15.1, pitch: 0, eyeLook: 0 }, false],
    [{ yaw: 0, pitch: 16, eyeLook: 0 }, false],
    [{ yaw: 0, pitch: 0, eyeLook: 0.5 }, false],
    [null, false],
  ])("%o → %s", (sample, expected) => expect(facesFront(sample)).toBe(expected));

  it("얼굴 변환 행렬의 정면 방향으로 좌우·상하 각도를 구한다", () => {
    const identity = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1];
    expect(headAngles(identity)).toEqual({ yaw: 0, pitch: 0 });
    // y축으로 30도 돌린 행렬(열 우선): 세 번째 열 = (sin30, 0, cos30)
    const s = Math.sin(Math.PI / 6);
    const c = Math.cos(Math.PI / 6);
    const turned = [c, 0, -s, 0, 0, 1, 0, 0, s, 0, c, 0, 0, 0, 0, 1];
    expect(headAngles(turned).yaw).toBeCloseTo(30);
    expect(headAngles(turned).pitch).toBeCloseTo(0);
  });
});

describe("시선 점수", () => {
  it("정면 횟수를 전체 횟수로 나누고, 얼굴을 못 찾은 순간은 정면이 아닌 것으로 센다", () => {
    expect(gazeScore(tally([...repeat(front, 12), ...repeat(null, 4), ...repeat({ yaw: 40, pitch: 0, eyeLook: 0 }, 4)]))).toBe(60);
  });

  it("3초(15번) 미만으로 쟀으면 측정 없음이다", () => {
    expect(gazeScore(tally(repeat(front, 14)))).toBeNull();
    expect(gazeScore(tally(repeat(front, 15)))).toBe(100);
    expect(gazeScore(EMPTY_TALLY)).toBeNull();
  });

  it("얼굴이 절반 미만으로 잡혔으면 0점이 아니라 측정 없음이다", () => {
    expect(gazeScore(tally([...repeat(front, 9), ...repeat(null, 11)]))).toBeNull();
    expect(gazeScore(tally([...repeat(front, 10), ...repeat(null, 10)]))).toBe(50);
  });
});

describe("장면을 읽지 못할 때", () => {
  const misses = (count: number, start = tally(repeat(front, 15))) => Array.from({ length: count }).reduce<typeof start>((current) => addMiss(current), start);

  it("연달아 maxMisses번 못 읽으면 앞서 잰 정면 값이 있어도 측정 없음이다", () => {
    expect(gazeScore(misses(GAZE.maxMisses - 1))).toBe(100);
    expect(gazeScore(misses(GAZE.maxMisses))).toBeNull();
  });

  it("사이에 한 장면이라도 읽으면 다시 센다", () => {
    const recovered = addSample(misses(GAZE.maxMisses - 1), front);
    expect(gazeScore(misses(GAZE.maxMisses - 1, recovered))).toBe(100);
  });

  it("한 번 멈춘 문항은 다시 읽어도 측정 없음으로 남는다", () => {
    expect(gazeScore(addSample(misses(GAZE.maxMisses), front))).toBeNull();
  });
});

describe("MediaPipe wasm 주소", () => {
  it("package.json의 @mediapipe/tasks-vision 버전과 같은 버전을 받는다", () => {
    const version = JSON.parse(readFileSync("package.json", "utf8")).dependencies["@mediapipe/tasks-vision"];
    expect(WASM_URL).toContain(`@mediapipe/tasks-vision@${version}/`);
  });
});
