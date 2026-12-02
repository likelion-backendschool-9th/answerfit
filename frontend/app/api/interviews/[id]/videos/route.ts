import { fileRequest } from "@/features/storage/api";
export async function DELETE(request: Request, { params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  if (!/^[a-zA-Z0-9_-]+$/.test(id)) return new Response(null, { status: 404 });
  return fileRequest(request, `/api/v1/interviews/${id}/videos`, true);
}
