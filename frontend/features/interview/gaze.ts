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
  /** 장면을 이만큼 연달아 읽지 못하면(초당 5회라 2초) 측정이 멈춘 것으로 본다 */
  maxMisses: 10,
  /**
   * 얼굴 점이 이 비율 이상 가이드 타원 안에 있으면 얼굴이 가이드 안에 들어온 것이다.
   * 이마·턱 끝 점이 점선에 걸리기 쉬워 0.95로는 얼굴을 다 넣어도 실패하는 일이 잦았다.
   */
  minInGuide: 0.85,
  /** 판정할 때만 가이드 타원 반지름을 이 배수로 넓혀 본다. 점선 가장자리에 조금 걸친 얼굴도 통과한다 */
  guideMargin: 1.2,
} as const;

/** 한 번 확인한 결과. 얼굴을 찾지 못했으면 null */
export type GazeSample = { yaw: number; pitch: number; eyeLook: number } | null;

/** misses는 연달아 읽지 못한 횟수, broken은 측정이 멈춰 이 문항을 잴 수 없게 된 것이다 */
export type GazeTally = { total: number; face: number; front: number; misses: number; broken: boolean };

export const EMPTY_TALLY: GazeTally = { total: 0, face: 0, front: 0, misses: 0, broken: false };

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
    ...tally,
    misses: 0,
    total: tally.total + 1,
    face: tally.face + (sample ? 1 : 0),
    front: tally.front + (facesFront(sample) ? 1 : 0),
  };
}

/**
 * 장면을 읽지 못한 것을 센다. 한두 번은 넘기지만 연달아 maxMisses번이면 측정이 멈춘 것이다.
 * 그 뒤로는 앞서 잰 값이 있어도 이 문항을 측정 없음으로 둔다. 멈추기 전 값만으로 점수를 내면 실제와 다를 수 있다.
 */
export function addMiss(tally: GazeTally): GazeTally {
  const misses = tally.misses + 1;
  return { ...tally, misses, broken: tally.broken || misses >= GAZE.maxMisses };
}

/** 정면 응시 비율(0~100). 너무 짧게 쟀거나, 얼굴이 절반도 안 잡혔거나, 측정이 멈췄으면 null(측정 없음)이다 */
export function gazeScore({ total, face, front, broken }: GazeTally): number | null {
  if (broken) return null;
  if (total * GAZE.sampleMs < GAZE.minSeconds * 1000) return null;
  if (face < total * GAZE.minFaceRatio) return null;
  return Math.round((front / total) * 100);
}

type Size = { width: number; height: number };
/** 카메라 화면 위의 가이드 타원(px). 중심과 반지름이다 */
export type GuideEllipse = { cx: number; cy: number; rx: number; ry: number };

/**
 * 얼굴 점(영상 기준 0~1)이 가이드 타원 안에 들어왔는지 본다.
 * 화면의 영상은 거울처럼 좌우를 뒤집고 object-fit: cover로 잘라 보여 주므로 같은 방식으로 옮겨 잰다.
 */
export function faceInGuide(points: readonly { x: number; y: number }[], video: Size, stage: Size, guide: GuideEllipse) {
  if (points.length === 0 || video.width === 0 || video.height === 0) return false;
  const scale = Math.max(stage.width / video.width, stage.height / video.height);
  const [width, height] = [video.width * scale, video.height * scale];
  const [left, top] = [(stage.width - width) / 2, (stage.height - height) / 2];
  const [rx, ry] = [guide.rx * GAZE.guideMargin, guide.ry * GAZE.guideMargin];
  const inside = points.filter(({ x, y }) => ((left + (1 - x) * width - guide.cx) / rx) ** 2 + ((top + y * height - guide.cy) / ry) ** 2 <= 1).length;
  return inside >= points.length * GAZE.minInGuide;
}
