import styles from "./SearchNote.module.css";

/** word 뒤에 붙는 "로/으로". 받침이 없거나 ㄹ 받침이면 "로" */
export function roParticle(word: string) {
  const syllable = word.charCodeAt(word.length - 1) - 0xac00;
  const final = syllable >= 0 && syllable < 11172 ? syllable % 28 : 0;
  return final === 0 || final === 8 ? "로" : "으로";
}

/** 서버가 검색어를 사전의 대표어로 넓혀 찾았을 때 알린다 */
export function SearchNote({ term }: { term?: string | null }) {
  if (!term) return null;
  return (
    <p className={styles.note} role="status">
      ‘{term}’{roParticle(term)} 넓혀 찾은 결과예요.
    </p>
  );
}
