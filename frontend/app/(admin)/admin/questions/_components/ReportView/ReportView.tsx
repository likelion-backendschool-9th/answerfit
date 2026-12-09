import { Icon } from "@/components/ui/Icon/Icon";
import { partialListNotice, pickReport } from "@/features/admin/rules";
import type { ReportedQuestion } from "@/features/admin/types";
import { ReportPanel } from "../ReportPanel/ReportPanel";
import { ReportTable } from "../ReportTable/ReportTable";
import styles from "./ReportView.module.css";

export function ReportView({ items: reports, total, selected }: { items: ReportedQuestion[]; total: number; selected: string | string[] | undefined }) {
  const current = pickReport(reports, selected);
  const partial = partialListNotice(reports.length, total);
  if (reports.length === 0) return <p className={styles.empty}>들어온 신고가 없어요.</p>;
  return (
    <>
      {partial && (
        <p className={styles.partial} role="status">
          <Icon name="info" size={18} /> {partial}
        </p>
      )}
      <div className={styles.view}>
        <ReportTable reports={reports} current={current?.id ?? null} />
        {current && <ReportPanel key={current.id} report={current} />}
      </div>
    </>
  );
}
