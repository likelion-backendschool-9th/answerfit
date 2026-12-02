import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { analyzeGroupAction } from "@/features/document/actions";
import { analyzeGroup } from "@/features/document/api";
import { ApiNotConnectedError } from "@/lib/backend-http";
const mock=vi.hoisted(()=>({mode:vi.fn(), member:vi.fn(), token:vi.fn(), call:vi.fn(), refresh:vi.fn()}));
vi.mock("server-only",()=>({}));
vi.mock("next/cache",()=>({refresh:mock.refresh}));
vi.mock("@/demo/mode",()=>({getDataMode:mock.mode}));
vi.mock("@/features/session/guard",()=>({requireMember:mock.member}));
vi.mock("@/features/session/session",()=>({getAccessToken:mock.token}));
vi.mock("@/lib/backend-http",async importOriginal=>({...await importOriginal<typeof import("@/lib/backend-http")>(),callBackend:mock.call}));
beforeEach(()=>{vi.resetAllMocks();mock.mode.mockResolvedValue("api");mock.token.mockResolvedValue("server-token");});
afterEach(()=>vi.unstubAllGlobals());
it("문서 분석을 인증된 API에 요청하고 화면 상태를 갱신한다",async()=>{
 expect(await analyzeGroupAction("1")).toEqual({});
 expect(mock.call).toHaveBeenCalledWith("/api/v1/document-groups/1/analysis",{method:"POST",token:"server-token"});
 expect(mock.member).toHaveBeenCalledOnce(); expect(mock.refresh).toHaveBeenCalledOnce();
});
it("미연동을 분석 성공이나 목업으로 바꾸지 않는다",async()=>{
 mock.call.mockRejectedValue(new ApiNotConnectedError("analysis"));
 expect((await analyzeGroupAction("1")).error).toContain("연결되지");expect(mock.refresh).not.toHaveBeenCalled();
});
it("시연 모드에서 실제 분석을 부르지 않는다",async()=>{
 mock.mode.mockResolvedValue("mock"); expect((await analyzeGroupAction("demo")).error).toContain("실제 API");expect(mock.call).not.toHaveBeenCalled();
});
it.each(["0","../1","1/analysis","x"])("잘못된 ID %s를 요청하지 않는다",async(id)=>{
 await expect(analyzeGroup(id)).rejects.toThrow();expect(mock.call).not.toHaveBeenCalled();
});
