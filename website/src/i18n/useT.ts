import { useApp } from '../state/AppContext';

export function useT() {
  const { language } = useApp();
  const isBn = language === 'bn';
  return {
    isBn,
    language,
    t: (bn: string, en: string) => (isBn ? bn : en),
  };
}
