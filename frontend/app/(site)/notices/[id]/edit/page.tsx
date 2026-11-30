import { getNotice } from "@/features/notice/api";
import { requireAdmin } from "@/features/session/guard";
import { NoticeForm } from "../../_components/NoticeForm/NoticeForm";

export default async function EditNotice({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  await requireAdmin(`/notices/${id}/edit`);
  const { notice, content } = await getNotice(id);
  return <NoticeForm id={id} title={notice.title} content={content} />;
}
