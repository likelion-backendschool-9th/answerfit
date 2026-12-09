"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { SearchField } from "@/components/ui/SearchField/SearchField";
import { SelectField } from "@/components/ui/SelectField/SelectField";
import { bankHref, SEARCH_MAX, type BankQuery } from "@/features/admin/rules";
import type { AdminCategories } from "@/features/admin/types";
import styles from "./BankFilters.module.css";

export function BankFilters({ query, categories }: { query: BankQuery; categories: AdminCategories }) {
  const router = useRouter();
  const [keyword, setKeyword] = useState(query.keyword);
  const go = (change: Partial<BankQuery>) => router.push(bankHref({ ...query, keyword: keyword.trim() }, change), { scroll: false });
  const options = query.kind ? categories[query.kind] : [...categories.cs, ...categories.personality];
  return (
    <form
      className={styles.filters}
      role="search"
      onSubmit={(event) => {
        event.preventDefault();
        go({});
      }}
    >
      <SelectField label="카테고리" options={{ "": "카테고리 전체", ...Object.fromEntries(options.map(({ id, name }) => [id, name])) }} value={query.category ?? ""} onChange={(event) => go({ category: event.target.value || null })} />
      <SearchField label="질문 내용 · ID 검색" size="sm" className={styles.search} value={keyword} onChange={(event) => setKeyword([...event.target.value].slice(0, SEARCH_MAX).join(""))} />
    </form>
  );
}
