import { requireAdmin } from "@/features/session/guard";
import { NoticeForm } from "../_components/NoticeForm/NoticeForm";

export default async function WriteNotice() {
  await requireAdmin("/notices/new");
  return <NoticeForm />;
}
