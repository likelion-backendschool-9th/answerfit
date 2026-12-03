import { Icon, type IconName } from "@/components/ui/Icon/Icon";
import styles from "./SignupIntro.module.css";

const FEATURES: { icon: IconName; title: string; description: string }[] = [
  { icon: "mic", title: "음성으로 답변", description: "카메라를 켜고 실제 면접처럼 소리 내어 말해요." },
  { icon: "message", title: "꼬리 질문", description: "내 답변을 듣고 AI 면접관이 이어서 물어요." },
  { icon: "chart", title: "즉시 리포트", description: "구조 · 키워드 · 전달력을 항목별로 짚어 드려요." },
];

/** PC 회원가입 화면 왼쪽의 서비스 소개. 좁은 화면에서는 폼만 보여 준다 */
export function SignupIntro() {
  return (
    <aside className={styles.intro} aria-label="ANSWERFIT 소개">
      <p className={styles.eyebrow}>AI MOCK INTERVIEW</p>
      <p className={styles.title}>
        가입하고 바로
        <br />
        <span className={styles.accent}>말로 답하는 면접</span>을 시작하세요.
      </p>
      <p className={styles.description}>녹화 영상은 분석에만 쓰이고, 본인만 볼 수 있어요.</p>
      <ul className={styles.features}>
        {FEATURES.map(({ icon, title, description }) => (
          <li key={title} className={styles.feature}>
            <span className={styles.icon}>
              <Icon name={icon} size={22} />
            </span>
            <span>
              <span className={styles.featureTitle}>{title}</span>
              <span className={styles.featureDescription}>{description}</span>
            </span>
          </li>
        ))}
      </ul>
    </aside>
  );
}
