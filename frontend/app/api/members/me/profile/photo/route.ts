import { fileRequest } from "@/features/storage/api";

/** 브라우저에는 토큰을 넘기지 않고 현재 회원의 사진만 전달한다. */
export const GET = (request: Request) => fileRequest(request, "/api/v1/members/me/profile/photo");
