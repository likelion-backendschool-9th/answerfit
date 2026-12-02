import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { expect, it, vi } from "vitest";
import { GroupCard } from "@/app/(site)/my/documents/_components/GroupCard/GroupCard";
import type { DocumentGroup } from "@/features/interview/types";
vi.mock("@/features/document/actions", () => ({ analyzeGroupAction: vi.fn() }));
vi.mock("@/features/interview/actions", () => ({ removeGroupAction: vi.fn(), renameGroupAction: vi.fn() }));
const group: DocumentGroup = { id: "1", name: "서류", shortName: "서류", description: "서류", interviewDate: null, error: "서류를 분석하고 있어요.", createdOn: "2026-12-02", files: [], analyzing: true, analysisStartedAt: "2026-12-02T00:00:00Z" };
it("상한 전에는 재시도를 비활성화하고 만료 뒤에는 재시도를 허용한다", () => {
  const props = { group, records: [], open: true, onToggle: () => undefined };
  const pending = renderToStaticMarkup(createElement(GroupCard, props));
  expect(pending).toContain('disabled=""');
  const expired = renderToStaticMarkup(createElement(GroupCard, { ...props, analysisExpired: true }));
  expect(expired).toContain("분석 대기 시간이 지났어요.");
  expect(expired).toContain("서류 분석·재시도");
  expect(expired).not.toContain("disabled=");
});
