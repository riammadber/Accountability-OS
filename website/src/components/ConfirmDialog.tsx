import { Modal } from './Modal';
import { useT } from '../i18n/useT';

interface ConfirmDialogProps {
  open: boolean;
  onClose: () => void;
  onConfirm: () => void | Promise<void>;
  title: string;
  message: string;
  confirmLabel?: string;
  cancelLabel?: string;
  destructive?: boolean;
  busy?: boolean;
}

export function ConfirmDialog({
  open,
  onClose,
  onConfirm,
  title,
  message,
  confirmLabel,
  cancelLabel,
  destructive = false,
  busy = false,
}: ConfirmDialogProps) {
  const { t } = useT();
  return (
    <Modal open={open} onClose={onClose} title={title} maxWidth="max-w-sm">
      <p className="text-sm text-[#5C6460] leading-relaxed">{message}</p>
      <div className="flex items-center justify-end gap-2.5 mt-5">
        <button
          type="button"
          onClick={onClose}
          disabled={busy}
          className="px-4 py-2 rounded-xl text-sm font-semibold text-[#5C6460] bg-[#E8F3EE] hover:bg-[#DCE9E3] transition-colors cursor-pointer disabled:opacity-50"
        >
          {cancelLabel ?? t('বাতিল', 'Cancel')}
        </button>
        <button
          type="button"
          onClick={onConfirm}
          disabled={busy}
          className={`px-4 py-2 rounded-xl text-sm font-semibold text-white transition-colors cursor-pointer disabled:opacity-50 ${
            destructive ? 'bg-[#B91C1C] hover:bg-[#991B1B]' : 'bg-[#0B6B53] hover:bg-[#074E3C]'
          }`}
        >
          {busy ? t('অপেক্ষা করুন...', 'Working...') : confirmLabel ?? t('নিশ্চিত', 'Confirm')}
        </button>
      </div>
    </Modal>
  );
}
