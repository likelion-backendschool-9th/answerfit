export type Notification = {
  id: string;
  content: string;
  href: string;
  createdAt: string;
  readAt: string | null;
};

export type NotificationInbox = { items: Notification[]; error?: string };
