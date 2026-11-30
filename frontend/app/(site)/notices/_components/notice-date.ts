const formatter = new Intl.DateTimeFormat("ko-KR", { dateStyle: "medium", timeZone: "Asia/Seoul" });

export function noticeDate(value: string) {
  return formatter.format(new Date(value));
}
