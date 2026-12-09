"use client";

import { useState } from "react";
import { Button } from "@/components/ui/Button/Button";
import type { AdminCategories } from "@/features/admin/types";
import { QuestionDrawer } from "../QuestionDrawer/QuestionDrawer";
import styles from "./RegisterQuestion.module.css";

export function RegisterQuestion({ categories }: { categories: AdminCategories }) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <Button variant="accent" className={styles.button} onClick={() => setOpen(true)}>
        질문 등록
      </Button>
      <QuestionDrawer open={open} question={null} categories={categories} onClose={() => setOpen(false)} />
    </>
  );
}
