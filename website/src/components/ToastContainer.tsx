import { CheckCircle2, AlertCircle, Info, X } from 'lucide-react';
import { useApp } from '../state/AppContext';

export function ToastContainer() {
  const { toasts, dismissToast } = useApp();
  if (toasts.length === 0) return null;

  return (
    <div className="fixed z-[60] left-3 right-3 bottom-20 md:left-auto md:right-6 md:bottom-6 md:w-96 flex flex-col gap-2 pointer-events-none">
      {toasts.map((toast) => {
        const bg =
          toast.type === 'success'
            ? 'bg-[#074E3C] text-white border-[#0B6B53]'
            : toast.type === 'error'
            ? 'bg-[#B91C1C] text-white border-[#991B1B]'
            : 'bg-[#181C1A] text-white border-[#374151]';
        const Icon =
          toast.type === 'success' ? CheckCircle2 : toast.type === 'error' ? AlertCircle : Info;
        return (
          <div
            key={toast.id}
            className={`pointer-events-auto flex items-start gap-2.5 px-4 py-3 rounded-2xl border shadow-xl text-sm font-medium ${bg}`}
          >
            <Icon className="w-4.5 h-4.5 shrink-0 mt-0.5" />
            <span className="flex-1 leading-snug">{toast.text}</span>
            <button
              type="button"
              onClick={() => dismissToast(toast.id)}
              className="opacity-75 hover:opacity-100 cursor-pointer"
              aria-label="Dismiss"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        );
      })}
    </div>
  );
}
