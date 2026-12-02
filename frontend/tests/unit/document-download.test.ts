import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { downloadDocument } from "@/features/document/download";
const link = { href: "", download: "", click: vi.fn() };
const fetcher = vi.fn<typeof fetch>();
beforeEach(() => {
 vi.useFakeTimers(); fetcher.mockReset();link.href="";link.download="";link.click.mockReset();
 vi.stubGlobal("fetch",fetcher);vi.stubGlobal("document",{createElement:()=>link});
 vi.spyOn(URL,"createObjectURL").mockReturnValue("blob:download");vi.spyOn(URL,"revokeObjectURL").mockImplementation(()=>{});
});
afterEach(()=>{vi.runAllTimers();vi.useRealTimers();vi.restoreAllMocks();vi.unstubAllGlobals();});
it("PDF 다운로드에서 서류 제목 대신 서버의 UTF-8 원본 파일명을 유지한다",async()=>{
 fetcher.mockResolvedValue(new Response("%PDF-original",{headers:{"Content-Disposition":`attachment; filename*=UTF-8''${encodeURIComponent("원본 이력서.pdf")}`}}));
 await downloadDocument("1","지원 서류 제목","pdf");expect(link.download).toBe("원본 이력서.pdf");expect(link.click).toHaveBeenCalledOnce();
});
it.each([
 ['attachment; filename="original.pdf"','original.pdf'],
 ['attachment; filename="original; final.pdf"','original; final.pdf'],
 ["attachment; filename=backup.pdf; filename*=UTF-8''%GG",'backup.pdf'],
 ["attachment; filename=backup.pdf; filename*=UTF-8''%ED%95%9C%EA%B8%80.pdf",'한글.pdf'],
 ["attachment; filename*=UTF-8''..%2Fprivate%5Cfile%0A.pdf",'.._private_file_.pdf'],
] as const)("원본 이름 헤더 %s를 처리한다",async(header,expected)=>{
 fetcher.mockResolvedValue(new Response("original",{headers:{"Content-Disposition":header}}));
 await downloadDocument("1","fallback","pdf");expect(link.download).toBe(expected);
});
it.each([['pdf','title.PDF','title.PDF'],['text','본문','본문.txt'],['link','채용','채용.url.txt']] as const)("헤더가 없을 때 %s 형식으로 안내 이름을 사용한다",async(kind,title,expected)=>{
 fetcher.mockResolvedValue(new Response("original"));await downloadDocument("1",title,kind);expect(link.download).toBe(expected);
});
it("서버 거절은 파일로 저장하지 않고 원래 오류를 알린다",async()=>{
 fetcher.mockResolvedValue(Response.json({error:{detail:"로그인이 필요해요."}},{status:401}));
 await expect(downloadDocument("1","원본","pdf")).rejects.toThrow("로그인이 필요해요.");expect(link.click).not.toHaveBeenCalled();
});
it("다운로드에 쓴 임시 주소를 정리한다",async()=>{
 fetcher.mockResolvedValue(new Response("original"));await downloadDocument("1","원본","pdf");
 expect(URL.revokeObjectURL).not.toHaveBeenCalled();vi.runAllTimers();expect(URL.revokeObjectURL).toHaveBeenCalledWith("blob:download");
});
