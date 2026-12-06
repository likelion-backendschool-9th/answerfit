"use client";

import { useCallback, useEffect, useId, useRef, useState, type MouseEvent } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Chip } from "@/components/ui/Chip/Chip";
import { Button } from "@/components/ui/Button/Button";
import { Icon } from "@/components/ui/Icon/Icon";
import { newestFirst, notificationHref, notificationTime } from "@/features/notification/rules";
import type { Notification, NotificationInbox, NotificationReadResult } from "@/features/notification/types";
import styles from "./NotificationDropdown.module.css";

type Props = {
  initialInbox: NotificationInbox;
  live: boolean;
  loadAction: (cursor?: string) => Promise<NotificationInbox>;
  readAction: (id: string) => Promise<NotificationReadResult>;
};

export function NotificationDropdown({ initialInbox, live, loadAction, readAction }: Props) {
  const id = useId();
  const panel = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const mounted = useRef(false);
  const active = useRef(false);
  const reading = useRef(false);
  const revision = useRef(0);
  const refreshInbox = useRef(() => {});
  const [inbox, setInbox] = useState(initialInbox);
  const [open, setOpen] = useState(false);
  const [pending, setPending] = useState<string | null>(null);
  const [loadingMore, setLoadingMore] = useState(false);
  const [error, setError] = useState("");
  const router = useRouter();
  const unread = inbox.unreadCount ?? inbox.items.filter((item) => !item.readAt).length;

  const positionPanel = useCallback(() => {
    const rect = button.current?.getBoundingClientRect();
    if (!rect || !panel.current) return;
    panel.current.style.setProperty("--notification-top", `${rect.bottom}px`);
    panel.current.style.setProperty("--notification-right", `${window.innerWidth - rect.right}px`);
    panel.current.style.setProperty("--notification-height", `${Math.max(0, window.innerHeight - rect.bottom)}px`);
  }, []);

  useEffect(() => {
    active.current = true;
    let stopped = false;
    let fetching = false;
    let queued = false;
    const refresh = () => {
      if (stopped || document.visibilityState !== "visible") return;
      if (fetching || reading.current) { queued = true; return; }
      fetching = true;
      queued = false;
      const requested = ++revision.current;
      void loadAction().then((value) => {
        if (!stopped && requested === revision.current) {
          setInbox((current) => value.error && !current.error ? current : value);
        }
      }).catch(() => {}).finally(() => {
        fetching = false;
        if (queued) refresh();
      });
    };
    refreshInbox.current = refresh;
    const visible = () => { if (document.visibilityState === "visible") refresh(); };
    const restored = (event: PageTransitionEvent) => { if (event.persisted) refresh(); };
    const connection = live ? new EventSource("/api/notifications/stream") : null;
    connection?.addEventListener("ready", refresh);
    connection?.addEventListener("notifications.changed", refresh);
    if (mounted.current) refresh();
    mounted.current = true;
    document.addEventListener("visibilitychange", visible);
    window.addEventListener("pageshow", restored);
    return () => {
      active.current = false;
      stopped = true;
      connection?.close();
      document.removeEventListener("visibilitychange", visible);
      window.removeEventListener("pageshow", restored);
    };
  }, [live, loadAction]);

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

  async function visit(event: MouseEvent<HTMLElement>, item: Notification) {
    // 보조 키로 새 탭을 열 때도 읽음 처리하되 브라우저의 링크 동작은 유지한다.
    if (item.readAt) return;
    // 이동할 곳이 없는 알림(관리자 메시지)은 읽음만 표시하고 목록을 연 채로 둔다
    const separateTab = item.href === null
      || event.button === 1 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey;
    if (!separateTab) event.preventDefault();
    if (reading.current) return;
    reading.current = true;
    revision.current += 1;
    setPending(item.id);
    setError("");
    try {
      const result = await readAction(item.id);
      if (!active.current) return;
      if (!result.ok) { setError(result.message ?? "읽음 처리하지 못했어요. 다시 시도해 주세요."); return; }
      setInbox((value) => ({
        ...value,
        unreadCount: result.unreadCount,
        items: value.items.map((entry) => entry.id === item.id
          ? { ...entry, readAt: result.readAt ?? new Date().toISOString() } : entry),
      }));
      if (item.href === null) return;
      panel.current?.hidePopover();
      if (!separateTab) router.push(notificationHref(item.href));
    } catch {
      setError("읽음 처리하지 못했어요. 다시 시도해 주세요.");
    } finally {
      reading.current = false;
      setPending(null);
      if (live) refreshInbox.current();
    }
  }

  async function loadMore() {
    if (!inbox.nextCursor || loadingMore || reading.current) return;
    setLoadingMore(true);
    setError("");
    const requested = revision.current;
    try {
      const page = await loadAction(inbox.nextCursor);
      if (!active.current || requested !== revision.current) return;
      if (page.error) { setError(page.error); return; }
      setInbox((current) => {
        const ids = new Set(current.items.map((item) => item.id));
        return { ...page, items: [...current.items, ...page.items.filter((item) => !ids.has(item.id))] };
      });
    } catch {
      if (active.current) setError("알림을 더 불러오지 못했어요. 다시 시도해 주세요.");
    } finally {
      setLoadingMore(false);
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
        onToggle={(event) => {
          const opened = event.newState === "open";
          setOpen(opened);
          if (opened) {
            setError("");
            if (live) refreshInbox.current();
          }
        }}>
        <div className={styles.heading}>
          <h2 id={`${id}-title`}>알림</h2>
          {unread > 0 && <Chip>읽지 않음 {unread}</Chip>}
        </div>
        {(error || inbox.error) && <p role="status" className={styles.message}>{error || inbox.error}</p>}
        {!inbox.error && inbox.items.length === 0 && <p className={styles.message}>아직 받은 알림이 없어요.</p>}
        {!inbox.error && <ul className={styles.list} aria-label="알림 목록" aria-busy={pending !== null}>
          {newestFirst(inbox.items).map((item) => {
            const body = <>
              <span className={styles.content}>{!item.readAt && <>
                <span className={styles.dot} aria-hidden="true" />
                <span className={styles.srOnly}>읽지 않음: </span>
              </>}{item.content}</span>
              <time dateTime={item.createdAt}>{notificationTime(item.createdAt)}</time>
            </>;
            return <li key={item.id}>
              {item.href !== null
                ? <Link href={notificationHref(item.href)} prefetch={false} className={styles.item} data-unread={!item.readAt || undefined}
                  onClick={(event) => void visit(event, item)} onAuxClick={(event) => { if (event.button === 1) void visit(event, item); }}
                  onNavigate={() => panel.current?.hidePopover()}>{body}</Link>
                : item.readAt
                  ? <div className={styles.item}>{body}</div>
                  : <button type="button" className={styles.item} data-unread aria-label={`${item.content}, 읽음으로 표시`}
                    onClick={(event) => void visit(event, item)}>{body}</button>}
            </li>;
          })}
        </ul>}
        {!inbox.error && inbox.nextCursor && <Button variant="light" disabled={loadingMore} onClick={() => void loadMore()}>
          {loadingMore ? "불러오는 중" : "알림 더 보기"}
        </Button>}
      </div>
    </>
  );
}
