import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { expect, it, vi } from "vitest";
import { MyQuestionCard } from "@/app/(site)/my/questions/_components/MyQuestionCard/MyQuestionCard";
import type { ArchiveQuestion } from "@/features/question/types";
vi.mock("@/features/question/components/PendingActions/PendingActions",()=>({PendingActions:({categoryId}:{categoryId?:string})=>createElement("span",{"data-category-id":categoryId},"수정 삭제")}));
const question: ArchiveQuestion = { id:"1",kind:"cs",category:"DB",categoryId:"9007199254740993",text:"저장한 질문",likes:0,liked:false,mine:true,status:"rejected",reported:false,createdOn:"2026-12-01",approvedOn:"2026-12-02",reviewedOn:"2026-12-02",answer:null };
it("반려 질문에 승인일을 표시하지 않고 검토일과 수정용 ID를 유지한다",()=>{
 const html=renderToStaticMarkup(createElement(MyQuestionCard,{question}));
 expect(html).toContain("12.02 반려");expect(html).not.toContain("12.02 승인");
 expect(html).toContain('data-category-id="9007199254740993"');
});
it("승인된 질문은 승인일과 수정 불가를 표시한다",()=>{
 const html=renderToStaticMarkup(createElement(MyQuestionCard,{question:{...question,status:"approved"}}));
 expect(html).toContain("12.02 승인");expect(html).not.toContain("12.02 반려");expect(html).toContain("수정 불가");
});
it("대기 질문은 검토 날짜를 꾸며서 표시하지 않는다",()=>{
 const html=renderToStaticMarkup(createElement(MyQuestionCard,{question:{...question,status:"pending",approvedOn:undefined,reviewedOn:null}}));
 expect(html).toContain("승인 대기");expect(html).not.toContain("12.02 승인");
});
