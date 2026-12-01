import type { Metadata } from "next";
import { getBankPage, getCategories, getPending, getQuestionCounts, getReports } from "@/features/admin/api";
import { readBankQuery, readTab, tabHref } from "@/features/admin/rules";
import { todayInSeoul } from "@/features/interview/setup";
import { requireAdmin } from "@/features/session/guard";
import { AdminPage } from "../_components/AdminPage/AdminPage";
import { AdminTabs } from "./_components/AdminTabs/AdminTabs";
import { BankView } from "./_components/BankView/BankView";
import { PendingList } from "./_components/PendingList/PendingList";
import { ReportView } from "./_components/ReportView/ReportView";

export const metadata: Metadata = { title: "질문 관리" };

type Props = { searchParams: Promise<Record<string, string | string[] | undefined>> };

/** 고른 탭의 데이터와 서버 집계만 불러온다. docs/frontend/question/admin-question.md */
export default async function AdminQuestionsPage({ searchParams }: Props) {
  const params = await searchParams;
  const tab = readTab(params);
  await requireAdmin(tabHref(tab));
  const [counts, categories] = await Promise.all([getQuestionCounts(), getCategories()]);
  const today = todayInSeoul(new Date());
  const selected = typeof params.report === "string" ? params.report : null;
  return (
    <AdminPage title="질문 관리" description="문제 은행 질문과 모범답안, 사용자가 올린 질문, 신고를 한곳에서 처리해요." today={today}>
      <AdminTabs current={tab} counts={{ bank: counts.bank, pending: counts.pending, reports: counts.reports }} />
      {tab === "bank" && <Bank params={params} counts={counts} categories={categories} />}
      {tab === "pending" && <PendingList questions={await getPending()} today={today} />}
      {tab === "reports" && <ReportView reports={await getReports(selected)} selected={params.report} />}
    </AdminPage>
  );
}

async function Bank({ params, ...rest }: { params: Awaited<Props["searchParams"]> } & Omit<Parameters<typeof BankView>[0], "page" | "query">) {
  const query = readBankQuery(params);
  return <BankView page={await getBankPage(query)} query={query} {...rest} />;
}
