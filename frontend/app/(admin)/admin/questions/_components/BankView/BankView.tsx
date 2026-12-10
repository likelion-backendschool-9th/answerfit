import { SearchNote } from "@/components/ui/SearchNote/SearchNote";
import { bankHref, type BankQuery } from "@/features/admin/rules";
import type { AdminCategories, BankPage, QuestionCounts } from "@/features/admin/types";
import { Segments } from "../../../_components/Segments/Segments";
import { TableFooter } from "../../../_components/TableFooter/TableFooter";
import { BankFilters } from "../BankFilters/BankFilters";
import { BankTable } from "../BankTable/BankTable";
import { RegisterQuestion } from "../RegisterQuestion/RegisterQuestion";
import styles from "./BankView.module.css";

/** page는 서버가 거르고 나눈 한 쪽이다. 다시 거르거나 자르지 않는다 */
export function BankView({ page, query, counts, categories }: { page: BankPage; query: BankQuery; counts: QuestionCounts; categories: AdminCategories }) {
  const { items, interpretedKeyword, ...range } = page;
  const segments = [
    { label: "전체", count: counts.bank, href: bankHref(query, { kind: null, category: null }), current: query.kind === null },
    { label: "CS", count: counts.cs, href: bankHref(query, { kind: "cs", category: null }), current: query.kind === "cs" },
    { label: "인성", count: counts.personality, href: bankHref(query, { kind: "personality", category: null }), current: query.kind === "personality" },
  ];
  const here = bankHref(query, { page: range.page });
  return (
    <>
      <div className={styles.filters}>
        <Segments label="분류" items={segments} />
        <BankFilters key={bankHref(query)} query={query} categories={categories} />
        <RegisterQuestion categories={categories} />
      </div>
      <SearchNote term={interpretedKeyword} />
      {items.length > 0 ? <BankTable key={here} items={items} categories={categories} /> : <p className={styles.empty}>조건에 맞는 질문이 없어요.</p>}
      <TableFooter unit="개" {...range} href={(page) => bankHref(query, { page })} />
    </>
  );
}
