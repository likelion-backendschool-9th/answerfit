import { fileRequest, validFileId } from "@/features/storage/api";
export async function GET(request: Request, { params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  if (!validFileId(id)) return new Response(null, { status: 404 });
  return fileRequest(request, `/api/v1/documents/${id}/download`);
}
