import ReactMarkdown, { type Components } from "react-markdown";
import remarkGfm from "remark-gfm";
import { cn } from "@/lib/cn";
import styles from "./Markdown.module.css";

/** 바깥 사이트로 가는 링크는 새 탭에서 열고, 열린 페이지가 이 페이지를 조작하지 못하게 한다 */
const components: Components = {
  a: ({ href, children }) => (
    <a href={href} target="_blank" rel="noopener noreferrer">
      {children}
    </a>
  ),
};

/**
 * 답변 같은 Markdown 원문을 서식대로 보여 준다. 표·취소선(GFM)을 지원한다.
 * HTML 태그는 그리지 않고(skipHtml), 위험한 주소(javascript: 등)는 라이브러리가 지운다.
 */
export function Markdown({ children, className }: { children: string; className?: string }) {
  return (
    <div className={cn(styles.markdown, className)}>
      <ReactMarkdown remarkPlugins={[remarkGfm]} skipHtml components={components}>
        {children}
      </ReactMarkdown>
    </div>
  );
}
