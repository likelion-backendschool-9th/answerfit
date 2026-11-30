"use client";

import { useCallback, useEffect, useId, useRef, useState, type MouseEvent } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Chip } from "@/components/ui/Chip/Chip";
import { Icon } from "@/components/ui/Icon/Icon";
import { newestFirst, notificationHref, notificationTime } from "@/features/notification/rules";
import type { Notification, NotificationInbox } from "@/features/notification/types";
import styles from "./NotificationDropdown.module.css";

type Props = {
  initialInbox: NotificationInbox;
  loadAction: () => Promise<NotificationInbox>;
  readAction: (id: string) => Promise<{ ok: boolean; message?: string }>;
};

export function NotificationDropdown({ initialInbox, loadAction, readAction }: Props) {
  const id = useId();
  const panel = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const mounted = useRef(false);
  const reading = useRef(false);
  const revision = useRef(0);
  const [inbox, setInbox] = useState(initialInbox);
  const [open, setOpen] = useState(false);
  const [pending, setPending] = useState<string | null>(null);
  const [error, setError] = useState("");
  const router = useRouter();
  const unread = inbox.items.filter((item) => !item.readAt).length;

  const positionPanel = useCallback(() => {
    const rect = button.current?.getBoundingClientRect();
    if (!rect || !panel.current) return;
    panel.current.style.setProperty("--notification-top", `${rect.bottom}px`);
    panel.current.style.setProperty("--notification-right", `${window.innerWidth - rect.right}px`);
    panel.current.style.setProperty("--notification-height", `${Math.max(0, window.innerHeight - rect.bottom)}px`);
  }, []);

  // 최초 목록은 서버가 준 값을 쓴다. 탭·BFCache·Activity 복귀 때만 갱신한다.
  useEffect(() => {
    let active = true;
    const refresh = () => {
      if (document.visibilityState !== "visible" || reading.current) return;
      const requested = ++revision.current;
      void loadAction().then((value) => {
        if (active && requested === revision.current) setInbox(value);
      }).catch(() => {});
    };
    const visible = () => { if (document.visibilityState === "visible") refresh(); };
    const restored = (event: PageTransitionEvent) => { if (event.persisted) refresh(); };
    if (mounted.current) refresh();
    mounted.current = true;
    document.addEventListener("visibilitychange", visible);
    window.addEventListener("pageshow", restored);
    return () => {
      active = false;
      document.removeEventListener("visibilitychange", visible);
      window.removeEventListener("pageshow", restored);
    };
  }, [loadAction]);

  useEffect(() => {
    const reposition = (event: Event) => {
      if (!panel.current?.matches(":popover-open")) return;
      if (event.target instanceof Node && panel.current?.contains(event.target)) return;
      positionPanel();
    };
    window.addEventListener("resize", reposition);
    window.addEventListener("scroll", reposition, true);
    const element = panel.current;
    return () => {
      element?.hidePopover();
      window.removeEventListener("resize", reposition);
      window.removeEventListener("scroll", reposition, true);
    };
  }, [positionPanel]);

  async function visit(event: MouseEvent<HTMLAnchorElement>, item: Notification) {
    // 보조 키로 새 탭을 열 때도 읽음 처리하되 브라우저의 링크 동작은 유지한다.
    if (item.readAt) return;
    const separateTab = event.button === 1 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey;
    if (!separateTab) event.preventDefault();
    if (reading.current) return;
    reading.current = true;
    revision.current += 1;
    setPending(item.id);
    setError("");
    try {
      const result = await readAction(item.id);
      if (!result.ok) { setError(result.message ?? "읽음 처리하지 못했어요. 다시 시도해 주세요."); return; }
      setInbox((value) => ({ ...value, items: value.items.map((value) => value.id === item.id ? { ...value, readAt: new Date().toISOString() } : value) }));
      panel.current?.hidePopover();
      if (!separateTab) router.push(notificationHref(item.href));
    } catch {
      setError("읽음 처리하지 못했어요. 다시 시도해 주세요.");
    } finally {
      reading.current = false;
      setPending(null);
    }
  }

  return (
    <>
      <button ref={button} type="button" className={styles.bell} popoverTarget={id} onClick={positionPanel}
        aria-label={unread ? `알림, 읽지 않은 알림 ${unread}개` : "알림"} aria-expanded={open} aria-controls={id}>
        <Icon name="bell" size={20} />
        {unread > 0 && <span className={styles.badge} aria-hidden="true">{unread > 99 ? "99+" : unread}</span>}
      </button>
      <div ref={panel} id={id} popover="auto" className={styles.panel} role="dialog" aria-labelledby={`${id}-title`}
        onToggle={(event) => { setOpen(event.newState === "open"); if (event.newState === "open") setError(""); }}>
        <div className={styles.heading}>
          <h2 id={`${id}-title`}>알림</h2>
          {unread > 0 && <Chip>읽지 않음 {unread}</Chip>}
        </div>
        {(error || inbox.error) && <p role="status" className={styles.message}>{error || inbox.error}</p>}
        {!inbox.error && inbox.items.length === 0 && <p className={styles.message}>아직 받은 알림이 없어요.</p>}
        {!inbox.error && <ul className={styles.list} aria-label="알림 목록" aria-busy={pending !== null}>
          {newestFirst(inbox.items).map((item) => <li key={item.id}>
            <Link href={notificationHref(item.href)} prefetch={false} className={styles.item} data-unread={!item.readAt || undefined}
              onClick={(event) => void visit(event, item)} onAuxClick={(event) => { if (event.button === 1) void visit(event, item); }}
              onNavigate={() => panel.current?.hidePopover()}>
              <span className={styles.content}>{!item.readAt && <>
                <span className={styles.dot} aria-hidden="true" />
                <span className={styles.srOnly}>읽지 않음: </span>
              </>}{item.content}</span>
              <time dateTime={item.createdAt}>{notificationTime(item.createdAt)}</time>
            </Link>
          </li>)}
        </ul>}
      </div>
    </>
  );
}
