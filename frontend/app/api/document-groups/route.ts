import { fileRequest } from "@/features/storage/api";
export const POST = (request: Request) => fileRequest(request, "/api/v1/document-groups");
