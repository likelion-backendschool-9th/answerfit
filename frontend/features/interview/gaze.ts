/**
 * 시선 측정 규칙(#92). 브라우저에서만 쓰고, 서버에는 문항별 점수만 보낸다.
 * 기준값은 출발값이다. 실제 기기 확인(#92-S5) 결과로 고친다.
 */
export const GAZE = {
  /** 머리가 좌우·상하로 이 각도(도) 안이면 정면이다 */
  maxAngle: 15,
  /** 눈동자 방향 값(eyeLook*, 0~1)이 모두 이보다 작으면 정면이다 */
  maxEyeLook: 0.5,
  /** 확인 간격(초당 5회) */
  sampleMs: 200,
  /** 얼굴이 잡힌 비율이 이보다 작으면 카메라 문제로 보고 재지 않은 것으로 둔다 */
  minFaceRatio: 0.5,
  /** 잰 시간이 이보다 짧으면(초) 재지 않은 것으로 둔다 */
  minSeconds: 3,
} as const;

/** 한 번 확인한 결과. 얼굴을 찾지 못했으면 null */
export type GazeSample = { yaw: number; pitch: number; eyeLook: number } | null;

export type GazeTally = { total: number; face: number; front: number };

export const EMPTY_TALLY: GazeTally = { total: 0, face: 0, front: 0 };

/**
 * 얼굴 변환 행렬(4x4, 열 우선)에서 머리의 좌우·상하 각도(도)를 구한다.
 * 얼굴 정면 방향(행렬의 세 번째 열)이 카메라 축에서 얼마나 벗어났는지만 보므로 부호는 버린다.
 */
export function headAngles(matrix: ArrayLike<number>) {
  const [x, y, z] = [matrix[8], matrix[9], Math.abs(matrix[10])];
  const degrees = (value: number) => (Math.atan2(Math.abs(value), z) * 180) / Math.PI;
  return { yaw: degrees(x), pitch: degrees(y) };
}

export const facesFront = (sample: GazeSample) =>
  sample !== null && sample.yaw <= GAZE.maxAngle && sample.pitch <= GAZE.maxAngle && sample.eyeLook < GAZE.maxEyeLook;

/** 얼굴을 못 찾은 순간은 정면이 아닌 것으로 센다. 고개를 크게 돌려 얼굴이 사라지는 경우도 깎기 위해서다 */
export function addSample(tally: GazeTally, sample: GazeSample): GazeTally {
  return {
    total: tally.total + 1,
    face: tally.face + (sample ? 1 : 0),
    front: tally.front + (facesFront(sample) ? 1 : 0),
  };
}

/** 정면 응시 비율(0~100). 너무 짧게 쟀거나 얼굴이 절반도 안 잡혔으면 null(측정 없음)이다 */
export function gazeScore({ total, face, front }: GazeTally): number | null {
  if (total * GAZE.sampleMs < GAZE.minSeconds * 1000) return null;
  if (face < total * GAZE.minFaceRatio) return null;
  return Math.round((front / total) * 100);
}
