import { useEffect, useId, useRef, useState } from 'react';
import NotificationsPanel from './NotificationsPanel';

export default function NotificationMenu({ notifications, onRead }) {
  const [open, setOpen] = useState(false);
  const menuRef = useRef(null);
  const buttonRef = useRef(null);
  const panelId = useId();
  const unreadCount = notifications.filter((notification) => !notification.read_at).length;

  useEffect(() => {
    if (!open) return;

    function closeOnOutsidePress(event) {
      if (!menuRef.current?.contains(event.target)) setOpen(false);
    }

    function closeOnEscape(event) {
      if (event.key !== 'Escape' || event.defaultPrevented) return;
      event.preventDefault();
      setOpen(false);
      buttonRef.current?.focus();
    }

    document.addEventListener('pointerdown', closeOnOutsidePress);
    document.addEventListener('keydown', closeOnEscape);
    return () => {
      document.removeEventListener('pointerdown', closeOnOutsidePress);
      document.removeEventListener('keydown', closeOnEscape);
    };
  }, [open]);

  return (
    <div ref={menuRef}>
      <button
        ref={buttonRef}
        type="button"
        aria-label={unreadCount ? `Bildirimler (${unreadCount} okunmamış)` : 'Bildirimler'}
        aria-expanded={open}
        aria-controls={panelId}
        onClick={() => setOpen((previous) => !previous)}
        className="relative grid size-10 place-items-center rounded-lg border border-gray-200 bg-white text-lg cursor-pointer hover:bg-indigo-50 aria-expanded:bg-indigo-50 focus-visible:outline-2 focus-visible:outline-indigo-600"
      >
        <span aria-hidden="true">🔔</span>
        {unreadCount > 0 && (
          <span aria-hidden="true" className="absolute -right-1 -top-1 min-w-5 rounded-full bg-indigo-600 px-1 text-center text-xs leading-5 font-semibold text-white">
            {unreadCount > 99 ? '99+' : unreadCount}
          </span>
        )}
      </button>

      <div
        id={panelId}
        hidden={!open}
        className="absolute top-full right-4 sm:right-6 lg:right-8 mt-2 w-[min(26rem,calc(100vw-2rem))] max-h-[calc(100dvh-5rem)] overflow-y-auto overscroll-contain rounded-xl shadow-lg"
      >
        {open && <NotificationsPanel notifications={notifications} onRead={onRead} />}
      </div>
    </div>
  );
}
